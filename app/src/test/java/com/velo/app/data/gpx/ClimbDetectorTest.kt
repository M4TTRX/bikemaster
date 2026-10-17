package com.velo.app.data.gpx

import com.velo.app.model.gpx.GpxTrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClimbDetectorTest {

    @Test
    fun flatRouteReturnsNoClimbs() {
        val points = (0..50).map { i ->
            GpxTrackPoint(
                latitude = 45.0 + (i * 0.001),
                longitude = 6.0,
                elevationMeters = 100.0 + (i * 0.1), // 5m gain over 5km -> 0.1% grade
                cumulativeDistanceMeters = i * 100.0,
                smoothedGradePercent = 0.1f
            )
        }

        val climbs = ClimbDetector.detectClimbs(points)
        assertTrue("Flat route should have no climbs", climbs.isEmpty())
    }

    @Test
    fun standardClimbDetectedWithAccurateMetrics() {
        // 1.2 km at 5.0% grade = 60m gain (400m flat before, 400m flat after)
        val points = mutableListOf<GpxTrackPoint>()

        // 400m flat
        for (i in 0..4) {
            points.add(
                GpxTrackPoint(
                    latitude = 45.0,
                    longitude = 6.0 + (i * 0.001),
                    elevationMeters = 200.0,
                    cumulativeDistanceMeters = i * 100.0,
                    smoothedGradePercent = 0.0f
                )
            )
        }

        // 1200m climbing at 5.0%
        val climbStartDist = 400.0
        val climbStartIndex = points.size - 1
        for (i in 1..12) {
            val dist = climbStartDist + (i * 100.0)
            val ele = 200.0 + (i * 5.0)
            points.add(
                GpxTrackPoint(
                    latitude = 45.0,
                    longitude = 6.0 + (dist * 0.00001),
                    elevationMeters = ele,
                    cumulativeDistanceMeters = dist,
                    smoothedGradePercent = 5.0f
                )
            )
        }

        // 400m flat after
        val peakDist = points.last().cumulativeDistanceMeters
        val peakEle = points.last().elevationMeters!!
        for (i in 1..4) {
            val dist = peakDist + (i * 100.0)
            points.add(
                GpxTrackPoint(
                    latitude = 45.0,
                    longitude = 6.0 + (dist * 0.00001),
                    elevationMeters = peakEle,
                    cumulativeDistanceMeters = dist,
                    smoothedGradePercent = 0.0f
                )
            )
        }

        val climbs = ClimbDetector.detectClimbs(points)
        assertEquals(1, climbs.size)

        val climb = climbs.first()
        assertEquals(climbStartIndex, climb.startPointIndex)
        assertEquals(400.0, climb.startDistanceMeters, 0.1)
        assertEquals(1600.0, climb.endDistanceMeters, 0.1)
        assertEquals(1200.0, climb.lengthMeters, 0.1)
        assertEquals(60.0, climb.elevationGainMeters, 0.1)
        assertEquals(5.0f, climb.avgGradePercent, 0.1f)
    }

    @Test
    fun shortSteepWallDetectedViaSteepInclineRule() {
        // 180m at 8.0% grade = 14.4m gain (length * grade = 1440 >= 1200)
        val points = mutableListOf<GpxTrackPoint>()
        for (i in 0..6) {
            val dist = i * 30.0
            val ele = 100.0 + (dist * 0.08)
            points.add(
                GpxTrackPoint(
                    latitude = 45.0,
                    longitude = 6.0 + (dist * 0.00001),
                    elevationMeters = ele,
                    cumulativeDistanceMeters = dist,
                    smoothedGradePercent = 8.0f
                )
            )
        }

        val climbs = ClimbDetector.detectClimbs(points)
        assertEquals(1, climbs.size)
        val climb = climbs.first()
        assertEquals(180.0, climb.lengthMeters, 0.1)
        assertEquals(14.4, climb.elevationGainMeters, 0.1)
        assertEquals(8.0f, climb.avgGradePercent, 0.1f)
    }

    @Test
    fun climbWithMidClimbFlatDipIsMergedIntoSingleClimb() {
        // 500m climbing at 6% -> 100m flat (0% grade, 0m drop) -> 500m climbing at 6%
        val points = mutableListOf<GpxTrackPoint>()

        // First pitch: 0 to 500m at 6% (+30m)
        for (i in 0..5) {
            val dist = i * 100.0
            points.add(
                GpxTrackPoint(
                    latitude = 45.0,
                    longitude = 6.0 + (dist * 0.00001),
                    elevationMeters = 100.0 + (dist * 0.06),
                    cumulativeDistanceMeters = dist,
                    smoothedGradePercent = 6.0f
                )
            )
        }

        // Flat dip bridge: 100m at 130m elevation
        points.add(
            GpxTrackPoint(
                latitude = 45.0,
                longitude = 6.0 + (600.0 * 0.00001),
                elevationMeters = 130.0,
                cumulativeDistanceMeters = 600.0,
                smoothedGradePercent = 0.0f
            )
        )

        // Second pitch: 600 to 1100m at 6% (+30m, to 160m)
        for (i in 1..5) {
            val dist = 600.0 + (i * 100.0)
            points.add(
                GpxTrackPoint(
                    latitude = 45.0,
                    longitude = 6.0 + (dist * 0.00001),
                    elevationMeters = 130.0 + (i * 6.0),
                    cumulativeDistanceMeters = dist,
                    smoothedGradePercent = 6.0f
                )
            )
        }

        val climbs = ClimbDetector.detectClimbs(points)
        assertEquals("Should merge bridged climb into 1 segment", 1, climbs.size)
        val climb = climbs.first()
        assertEquals(1100.0, climb.lengthMeters, 0.1)
        assertEquals(60.0, climb.elevationGainMeters, 0.1)
    }

    @Test
    fun missingElevationReturnsEmptyClimbs() {
        val points = (0..10).map { i ->
            GpxTrackPoint(
                latitude = 45.0 + (i * 0.001),
                longitude = 6.0,
                elevationMeters = null,
                cumulativeDistanceMeters = i * 100.0
            )
        }

        val climbs = ClimbDetector.detectClimbs(points)
        assertTrue(climbs.isEmpty())
    }
}
