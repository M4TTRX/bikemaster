package com.velo.app.data.gpx

import com.velo.app.model.gpx.ClimbSegment
import com.velo.app.model.gpx.DynamicTopRowState
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteNavigationEngineTest {

    private fun createTestRoute(): GpxRoute {
        // Track: straight north along longitude 6.0000
        // Point 0: lat 45.000, 0m
        // Point 1: lat 45.009, ~1000m
        // Point 2: lat 45.018, ~2000m
        // Climb: from 500m to 1500m (length 1000m, gain 50m, avgGrade 5.0%)
        val points = listOf(
            GpxTrackPoint(
                latitude = 45.0000,
                longitude = 6.0000,
                elevationMeters = 100.0,
                cumulativeDistanceMeters = 0.0,
                smoothedGradePercent = 0.0f
            ),
            GpxTrackPoint(
                latitude = 45.0090,
                longitude = 6.0000,
                elevationMeters = 150.0,
                cumulativeDistanceMeters = 1000.0,
                smoothedGradePercent = 5.0f
            ),
            GpxTrackPoint(
                latitude = 45.0180,
                longitude = 6.0000,
                elevationMeters = 150.0,
                cumulativeDistanceMeters = 2000.0,
                smoothedGradePercent = 0.0f
            )
        )

        val climbs = listOf(
            ClimbSegment(
                id = 1,
                startPointIndex = 0,
                endPointIndex = 2,
                startDistanceMeters = 500.0,
                endDistanceMeters = 1500.0,
                lengthMeters = 1000.0,
                elevationGainMeters = 50.0,
                avgGradePercent = 5.0f,
                maxGradePercent = 7.0f
            )
        )

        return GpxRoute(
            id = "route-test",
            name = "Test Track",
            points = points,
            totalDistanceMeters = 2000.0,
            totalElevationGainMeters = 50.0,
            estimatedDurationSeconds = 600,
            climbs = climbs,
            importedAtEpochMs = 123456789L
        )
    }

    @Test
    fun projectionAccuracyAndProgressAlongTrack() {
        val engine = RouteNavigationEngine()
        val route = createTestRoute()

        // Rider at 250m north (lat 45.00225) right on the track (lon 6.0000)
        val state1 = engine.updateNavigation(
            route = route,
            riderLatitude = 45.00225,
            riderLongitude = 6.0000,
            cumulativeRideDistanceMeters = 250.0,
            timeInHrZoneSeconds = 45L
        )

        assertFalse("Rider should be on course", state1.isOffCourse)
        assertEquals(250.0, state1.matchedDistanceMeters, 25.0)
        assertEquals(1750.0, state1.distanceRemainingMeters, 25.0)
        assertEquals(0, state1.matchedTrackIndex)
    }

    @Test
    fun offCourseHysteresisTriggerAndClearing() {
        val engine = RouteNavigationEngine()
        val route = createTestRoute()

        // 1. Rider 20m east (lon 6.00025) -> on course (perpDist ~ 20m <= 35m)
        val state1 = engine.updateNavigation(
            route = route,
            riderLatitude = 45.002,
            riderLongitude = 6.00025,
            cumulativeRideDistanceMeters = 200.0,
            timeInHrZoneSeconds = 30L
        )
        assertFalse("At 20m offset, should not be off-course", state1.isOffCourse)

        // 2. Rider drifts 45m east (lon 6.00057) -> triggers off course (> 35m)
        val state2 = engine.updateNavigation(
            route = route,
            riderLatitude = 45.003,
            riderLongitude = 6.00057,
            cumulativeRideDistanceMeters = 300.0,
            timeInHrZoneSeconds = 40L
        )
        assertTrue("At 45m offset, should trigger off-course", state2.isOffCourse)
        assertTrue(state2.offCourseDistanceMeters > 35.0)

        // 3. Rider moves to 30m east (lon 6.00038) -> remains off course (hysteresis: needs <= 25m to clear)
        val state3 = engine.updateNavigation(
            route = route,
            riderLatitude = 45.004,
            riderLongitude = 6.00038,
            cumulativeRideDistanceMeters = 400.0,
            timeInHrZoneSeconds = 50L
        )
        assertTrue("At 30m offset, should remain off-course due to hysteresis", state3.isOffCourse)

        // 4. Rider rejoins to 15m east (lon 6.00019) -> clears off course (<= 25m)
        val state4 = engine.updateNavigation(
            route = route,
            riderLatitude = 45.005,
            riderLongitude = 6.00019,
            cumulativeRideDistanceMeters = 500.0,
            timeInHrZoneSeconds = 60L
        )
        assertFalse("At 15m offset, off-course banner should clear", state4.isOffCourse)
    }

    @Test
    fun dynamicTopRowStateTransitionsApproachInClimbNoHillsAhead() {
        val engine = RouteNavigationEngine()
        val route = createTestRoute()

        // Phase 1: At 200m (before climb start at 500m) -> ApproachHill
        val stateApproach = engine.updateNavigation(
            route = route,
            riderLatitude = 45.0018,
            riderLongitude = 6.0000,
            cumulativeRideDistanceMeters = 200.0,
            timeInHrZoneSeconds = 25L
        )
        val approach = stateApproach.topRowState as DynamicTopRowState.ApproachHill
        assertEquals(200.0, approach.distanceDoneMeters, 1.0)
        assertEquals(300.0, approach.nextHillDistanceAwayMeters, 30.0)
        assertEquals(50.0, approach.nextHillGainMeters, 0.1)

        // Phase 2: At 1000m (middle of climb 500m-1500m) -> InClimb
        val stateInClimb = engine.updateNavigation(
            route = route,
            riderLatitude = 45.0090,
            riderLongitude = 6.0000,
            cumulativeRideDistanceMeters = 1000.0,
            timeInHrZoneSeconds = 90L
        )
        val inClimb = stateInClimb.topRowState as DynamicTopRowState.InClimb
        assertEquals(1, inClimb.climbIndex)
        assertEquals(1, inClimb.totalClimbs)
        assertEquals(1000.0, inClimb.hillLengthMeters, 1.0)
        assertEquals(500.0, inClimb.hillDistanceDoneMeters, 30.0)
        assertEquals(0.5f, inClimb.distanceProgressFraction, 0.05f)
        assertEquals(0.5f, inClimb.heightProgressFraction, 0.05f)
        assertEquals(25.0, inClimb.hillHeightDoneMeters, 3.0)

        // Phase 3: At 1800m (past climb end at 1500m) -> NoHillsAhead
        val statePostHills = engine.updateNavigation(
            route = route,
            riderLatitude = 45.0162,
            riderLongitude = 6.0000,
            cumulativeRideDistanceMeters = 1800.0,
            timeInHrZoneSeconds = 145L
        )
        val noHills = statePostHills.topRowState as DynamicTopRowState.NoHillsAhead
        assertEquals(1800.0, noHills.distanceDoneMeters, 1.0)
        assertEquals(145L, noHills.timeInHrZoneSeconds)
    }

    @Test
    fun computeBearingCalculatesCardinalDirectionsAccurately() {
        val engine = RouteNavigationEngine()

        // Directly North
        val north = RouteNavigationEngine.computeBearing(45.0, 6.0, 46.0, 6.0)
        assertEquals(0.0f, north, 1.0f)

        // Directly East
        val east = RouteNavigationEngine.computeBearing(45.0, 6.0, 45.0, 7.0)
        assertEquals(90.0f, east, 1.0f)

        // Directly South
        val south = RouteNavigationEngine.computeBearing(46.0, 6.0, 45.0, 6.0)
        assertEquals(180.0f, south, 1.0f)

        // Directly West
        val west = RouteNavigationEngine.computeBearing(45.0, 7.0, 45.0, 6.0)
        assertEquals(270.0f, west, 1.0f)
    }
}
