package com.velo.app.data

import com.velo.app.data.gpx.RouteNavigationEngine
import com.velo.app.model.RideStatus
import com.velo.app.model.WheelSample
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.float
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalKotest::class)
class RideEnginePropertyTest {

    private val config = PropTestConfig(seed = 20261221L, iterations = 250)

    private sealed interface AccumulatorEvent {
        data class StatusChange(val status: RideStatus) : AccumulatorEvent
        data class Wheel(val speedKmh: Float, val distanceDeltaM: Double) : AccumulatorEvent
        data class Gps(val distanceDeltaM: Double, val speedKmh: Float) : AccumulatorEvent
        data class Power(val watts: Int) : AccumulatorEvent
        data class Altitude(val meters: Double) : AccumulatorEvent
        data object Tick : AccumulatorEvent
    }

    private val eventArb: Arb<AccumulatorEvent> = Arb.choice(
        Arb.int(0..3).map { AccumulatorEvent.StatusChange(RideStatus.entries[it]) },
        Arb.float(-5.0f..90.0f).map { spd ->
            AccumulatorEvent.Wheel(speedKmh = spd, distanceDeltaM = (spd / 3.6).coerceAtLeast(0.0))
        },
        Arb.double(-5.0..50.0).map { dist ->
            AccumulatorEvent.Gps(distanceDeltaM = dist, speedKmh = (dist.toFloat() * 3.6f).coerceAtLeast(0.0f))
        },
        Arb.int(-50..1200).map { AccumulatorEvent.Power(it) },
        Arb.double(0.0..3000.0).map { AccumulatorEvent.Altitude(it) },
        Arb.int(0..0).map { AccumulatorEvent.Tick }
    )

    @Test
    fun rideAccumulatorMaintainsMonotonicDistanceTimeAndFiniteMetricsAcrossArbitraryEvents(): Unit = runBlocking {
        checkAll(config, Arb.list(eventArb, 1..40)) { events ->
            val accumulator = RideAccumulator()
            var prevDistance = 0.0
            var prevElapsed = 0L

            events.forEach { event ->
                when (event) {
                    is AccumulatorEvent.StatusChange -> accumulator.setRideStatus(event.status)
                    is AccumulatorEvent.Wheel -> accumulator.onWheelSample(
                        WheelSample(speedKmh = event.speedKmh, distanceDeltaM = event.distanceDeltaM)
                    )
                    is AccumulatorEvent.Gps -> accumulator.onGpsUpdate(
                        distanceDeltaM = event.distanceDeltaM,
                        speedKmh = event.speedKmh
                    )
                    is AccumulatorEvent.Power -> accumulator.onPowerSample(event.watts)
                    is AccumulatorEvent.Altitude -> accumulator.onAltitudeSample(event.meters)
                    AccumulatorEvent.Tick -> accumulator.onTimerTick()
                }

                val snap = accumulator.snapshot()
                assertTrue("Distance must stay monotonic", snap.distanceMeters >= prevDistance)
                assertTrue("Elapsed time must stay monotonic", snap.elapsedTimeSeconds >= prevElapsed)
                assertTrue("Current speed must stay non-negative", snap.currentSpeedKmh >= 0.0f)
                assertTrue("Max speed must stay >= current speed", snap.maxSpeedKmh >= snap.currentSpeedKmh)
                assertFalse("Avg speed must stay finite", snap.avgSpeedKmh.isNaN() || snap.avgSpeedKmh.isInfinite())
                assertTrue("Elevation gain must stay non-negative", snap.elevationGainMeters >= 0.0f)
                assertTrue("Energy must stay non-negative", snap.energyJoules >= 0L)

                prevDistance = snap.distanceMeters
                prevElapsed = snap.elapsedTimeSeconds
            }
        }
    }

    @Test
    fun routeNavigationEngineHysteresisAndRemainingDistanceHoldForArbitraryRiderOffsets(): Unit = runBlocking {
        val route = GpxRoute(
            id = "prop-route",
            name = "Property Test Route",
            sourceType = "TEST",
            points = listOf(
                GpxTrackPoint(latitude = 45.0000, longitude = 6.0000, cumulativeDistanceMeters = 0.0),
                GpxTrackPoint(latitude = 45.0010, longitude = 6.0000, cumulativeDistanceMeters = 111.19),
                GpxTrackPoint(latitude = 45.0020, longitude = 6.0000, cumulativeDistanceMeters = 222.39)
            ),
            climbs = emptyList(),
            totalDistanceMeters = 222.39,
            totalElevationGainMeters = 0.0,
            estimatedDurationSeconds = 40L
        )

        checkAll(config, Arb.list(Arb.double(-0.001..0.001), 1..25)) { lonOffsets ->
            val engine = RouteNavigationEngine()
            var wasOffCourse = false

            lonOffsets.forEachIndexed { idx, lonOffset ->
                val lat = 45.0 + (idx.toDouble() / lonOffsets.size) * 0.002
                val state = engine.updateNavigation(
                    route = route,
                    riderLatitude = lat,
                    riderLongitude = 6.0 + lonOffset,
                    cumulativeRideDistanceMeters = idx * 10.0,
                    timeInHrZoneSeconds = idx.toLong()
                )

                assertTrue(state.distanceRemainingMeters in 0.0..route.totalDistanceMeters)
                assertTrue(state.offCourseDistanceMeters.isFinite() && state.offCourseDistanceMeters >= 0.0)
                assertTrue(state.rejoinBearingDegrees in 0.0f..360.0f)

                when {
                    state.offCourseDistanceMeters > RouteNavigationEngine.OFF_COURSE_TRIGGER_METERS ->
                        assertTrue("Must enter off-course above trigger threshold", state.isOffCourse)
                    state.offCourseDistanceMeters <= RouteNavigationEngine.OFF_COURSE_REJOIN_METERS ->
                        assertFalse("Must rejoin below rejoin threshold", state.isOffCourse)
                    else ->
                        assertEquals(
                            "Inside hysteresis band, off-course state must retain prior value",
                            wasOffCourse,
                            state.isOffCourse
                        )
                }
                wasOffCourse = state.isOffCourse
            }
        }
    }
}
