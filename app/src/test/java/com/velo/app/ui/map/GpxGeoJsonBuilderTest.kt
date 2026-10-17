package com.velo.app.ui.map

import com.velo.app.data.gpx.SampleGpxRoutes
import com.velo.app.model.gpx.ClimbSegment
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxGeoJsonBuilderTest {

    @Test
    fun testRiddenTrackGeoJson() {
        val points = listOf(
            GpxTrackPoint(45.0, 6.0, 1000.0, 0.0),
            GpxTrackPoint(45.1, 6.1, 1050.0, 1000.0),
            GpxTrackPoint(45.2, 6.2, 1100.0, 2000.0)
        )

        // At index 0 (start of ride): ridden track should be empty
        val emptyRidden = GpxGeoJsonBuilder.buildRiddenTrackGeoJson(points, 0)
        assertEquals(GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION, emptyRidden)

        // At index 1: contains points 0 and 1
        val ridden = GpxGeoJsonBuilder.buildRiddenTrackGeoJson(points, 1)
        assertTrue(ridden.contains(GpxGeoJsonBuilder.COLOR_RIDDEN))
        assertTrue(ridden.contains("[6.0,45.0],[6.1,45.1]"))
        assertFalse(ridden.contains("6.2"))
    }

    @Test
    fun testUpcomingTrackColoringWithClimbSegments() {
        val points = listOf(
            GpxTrackPoint(45.0, 6.0, 1000.0, 0.0),
            GpxTrackPoint(45.1, 6.1, 1050.0, 1000.0), // Climb starts here
            GpxTrackPoint(45.2, 6.2, 1200.0, 2000.0), // Climb ends here
            GpxTrackPoint(45.3, 6.3, 1200.0, 3000.0)  // Flat
        )
        val climb = ClimbSegment(
            id = 1,
            startPointIndex = 1,
            endPointIndex = 2,
            startDistanceMeters = 1000.0,
            endDistanceMeters = 2000.0,
            lengthMeters = 1000.0,
            elevationGainMeters = 150.0,
            avgGradePercent = 15.0f,
            maxGradePercent = 15.0f
        )
        val route = GpxRoute(
            id = "test_route",
            name = "Test Route",
            points = points,
            totalDistanceMeters = 3000.0,
            totalElevationGainMeters = 200.0,
            estimatedDurationSeconds = 600L,
            climbs = listOf(climb)
        )

        // From start: upcoming track should include flat segment, climb segment, and trailing flat
        val upcoming = GpxGeoJsonBuilder.buildUpcomingTrackGeoJson(route, 0)
        assertTrue("Must include flat color", upcoming.contains(GpxGeoJsonBuilder.COLOR_UPCOMING_FLAT))
        assertTrue("Must include climb color", upcoming.contains(GpxGeoJsonBuilder.COLOR_UPCOMING_CLIMB))
    }

    @Test
    fun testOffCourseTetherCoordinates() {
        val tether = GpxGeoJsonBuilder.buildOffCourseTetherGeoJson(
            riderLat = 45.123,
            riderLon = 6.456,
            targetLat = 45.125,
            targetLon = 6.458
        )
        assertTrue("Tether must be colored crimson", tether.contains(GpxGeoJsonBuilder.COLOR_OFF_COURSE_TETHER))
        assertTrue("Tether must contain rider coordinates", tether.contains("[6.456,45.123]"))
        assertTrue("Tether must contain target coordinates", tether.contains("[6.458,45.125]"))
    }

    @Test
    fun testRiderPuckGeoJson() {
        val puck = GpxGeoJsonBuilder.buildRiderPuckGeoJson(
            riderLat = 45.123,
            riderLon = 6.456,
            bearingDegrees = 142.5f
        )
        assertTrue(puck.contains("Point"))
        assertTrue(puck.contains("[6.456,45.123]"))
        assertTrue(puck.contains("\"bearing\":142.5"))
    }

    @Test
    fun testSampleGalibierRouteGeoJsonGeneration() {
        val route = SampleGpxRoutes.galibierLoop()
        val upcoming = GpxGeoJsonBuilder.buildUpcomingTrackGeoJson(route, 0)
        assertTrue("Sample route upcoming track has climbs", upcoming.contains(GpxGeoJsonBuilder.COLOR_UPCOMING_CLIMB))
        assertTrue("Sample route upcoming track has flats", upcoming.contains(GpxGeoJsonBuilder.COLOR_UPCOMING_FLAT))
    }

    @Test
    fun testMapStyleOledJsonIsValidAndContainsRequiredLayers() {
        val styleFile = java.io.File("src/main/assets/map_style_oled.json")
        val content = if (styleFile.exists()) {
            styleFile.readText()
        } else {
            java.io.File("app/src/main/assets/map_style_oled.json").readText()
        }

        assertTrue("Style must specify pure black #000000 background", content.contains("#000000"))
        assertTrue("Style must specify deep botanical green park #081B12", content.contains("#081B12"))
        assertTrue("Style must specify minor roads #181C23", content.contains("#181C23"))
        assertTrue("Style must specify major roads #2A303C", content.contains("#2A303C"))
        assertTrue("Style must specify dashed teal cycleways #14B8A6", content.contains("#14B8A6"))
        assertTrue("Style must specify deep navy water #050D14", content.contains("#050D14"))
    }
}
