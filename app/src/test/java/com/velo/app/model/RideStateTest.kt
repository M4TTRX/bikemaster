package com.velo.app.model

import com.velo.app.data.RideAccumulator
import com.velo.app.data.filterGpsDistanceDelta
import org.junit.Assert.assertEquals
import org.junit.Test

class RideStateTest {

    @Test
    fun rideStatusCoversExpectedLifecycleStates() {
        assertEquals(
            listOf(RideStatus.IDLE, RideStatus.RECORDING, RideStatus.PAUSED, RideStatus.FINISHED),
            RideStatus.entries
        )
    }

    @Test
    fun unitSystemConvertsDistanceAndSpeedThroughProductionHelpers() {
        assertEquals(10.0, metersToDisplayDistance(10_000.0, UnitSystem.METRIC), 0.001)
        assertEquals(6.21371, metersToDisplayDistance(10_000.0, UnitSystem.IMPERIAL), 0.001)
        assertEquals(36.0f, kmhToDisplaySpeed(36.0f, UnitSystem.METRIC), 0.001f)
        assertEquals(22.369356f, kmhToDisplaySpeed(36.0f, UnitSystem.IMPERIAL), 0.001f)
    }

    @Test
    fun accumulatorComputesAverageSpeedFromRealElapsedTimeAndDistance() {
        val accumulator = RideAccumulator()
        accumulator.setRideStatus(RideStatus.RECORDING)

        accumulator.onWheelSample(WheelSample(speedKmh = 36.0f, distanceDeltaM = 18_000.0))
        repeat(1800) {
            accumulator.onTimerTick()
        }

        val snap = accumulator.snapshot()
        assertEquals(18_000.0, snap.distanceMeters, 0.001)
        assertEquals(1800L, snap.elapsedTimeSeconds)
        assertEquals(36.0f, snap.avgSpeedKmh, 0.01f)
    }

    @Test
    fun gpsJitterFilterRejectsStationaryNoiseAndPoorAccuracy() {
        // Stationary GPS jitter
        assertEquals(
            0.0,
            filterGpsDistanceDelta(accuracyMeters = 5.0f, deltaDistanceMeters = 1.2, gpsSpeedKmh = 0.8f),
            0.0001
        )
        // Poor horizontal accuracy (>= 25 m) rejected even when moving
        assertEquals(
            0.0,
            filterGpsDistanceDelta(accuracyMeters = 25.0f, deltaDistanceMeters = 12.0, gpsSpeedKmh = 22.5f),
            0.0001
        )
        // Valid moving fix accepted
        assertEquals(
            9.4,
            filterGpsDistanceDelta(accuracyMeters = 4.5f, deltaDistanceMeters = 9.4, gpsSpeedKmh = 22.5f),
            0.0001
        )
        // Missing accuracy still allowed when moving above jitter floor
        assertEquals(
            9.4,
            filterGpsDistanceDelta(accuracyMeters = null, deltaDistanceMeters = 9.4, gpsSpeedKmh = 22.5f),
            0.0001
        )
    }
}
