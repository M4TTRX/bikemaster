package com.velo.app.data.gpx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class GpxParserTest {

    @Test
    fun parseStandardTrackWithElevationCalculatesDistanceGainAndEta() {
        val gpxXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" creator="Velo">
                <metadata>
                    <name>Alpe d'Huez Loop</name>
                </metadata>
                <trk>
                    <name>Track Name</name>
                    <trkseg>
                        <trkpt lat="45.0500" lon="6.0600">
                            <ele>1000.0</ele>
                        </trkpt>
                        <trkpt lat="45.0550" lon="6.0650">
                            <ele>1050.0</ele>
                        </trkpt>
                        <trkpt lat="45.0600" lon="6.0700">
                            <ele>1120.0</ele>
                        </trkpt>
                    </trkseg>
                </trk>
            </gpx>
        """.trimIndent()

        val route = GpxParser.parse(ByteArrayInputStream(gpxXml.toByteArray()))

        assertEquals("Alpe d'Huez Loop", route.name)
        assertEquals(3, route.points.size)
        assertTrue("Total distance should be > 1000m", route.totalDistanceMeters > 1000.0)
        assertTrue("Elevation gain should be > 50m", route.totalElevationGainMeters > 50.0)
        assertTrue("Estimated duration should factor in distance and elevation", route.estimatedDurationSeconds > 0)
        assertEquals(0.0, route.points[0].cumulativeDistanceMeters, 0.001)
        assertEquals(route.totalDistanceMeters, route.points.last().cumulativeDistanceMeters, 0.001)
    }

    @Test
    fun parseRouteOnlyWithoutElevationHasZeroElevationGain() {
        val gpxXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
                <rte>
                    <name>Flat Polder Route</name>
                    <rtept lat="52.3676" lon="4.9041"/>
                    <rtept lat="52.3700" lon="4.9100"/>
                    <rtept lat="52.3750" lon="4.9150"/>
                </rte>
            </gpx>
        """.trimIndent()

        val route = GpxParser.parse(ByteArrayInputStream(gpxXml.toByteArray()))

        assertEquals("Flat Polder Route", route.name)
        assertEquals(3, route.points.size)
        assertEquals(0.0, route.totalElevationGainMeters, 0.001)
        assertTrue("Total distance should be positive", route.totalDistanceMeters > 0)
        val expectedFlatEta = Math.round(route.totalDistanceMeters / 6.9444)
        assertEquals(expectedFlatEta, route.estimatedDurationSeconds)
    }

    @Test
    fun parseFailsWhenLessThanTwoPoints() {
        val singlePointGpx = """
            <gpx version="1.1">
                <trk><trkseg>
                    <trkpt lat="45.0" lon="6.0"/>
                </trkseg></trk>
            </gpx>
        """.trimIndent()

        val ex = assertThrows(GpxParseException::class.java) {
            GpxParser.parse(ByteArrayInputStream(singlePointGpx.toByteArray()))
        }
        assertTrue(ex.message!!.contains("at least 2 points"))
    }

    @Test
    fun parseFailsOnMalformedXml() {
        val malformedXml = "<gpx><trk><trkseg><trkpt lat='45.0' lon='6.0'>"

        assertThrows(GpxParseException::class.java) {
            GpxParser.parse(ByteArrayInputStream(malformedXml.toByteArray()))
        }
    }

    @Test
    fun parseFailsOnOutOfBoundsCoordinates() {
        val invalidLatGpx = """
            <gpx version="1.1">
                <trk><trkseg>
                    <trkpt lat="95.0" lon="6.0"/>
                    <trkpt lat="45.0" lon="6.0"/>
                </trkseg></trk>
            </gpx>
        """.trimIndent()

        val ex = assertThrows(GpxParseException::class.java) {
            GpxParser.parse(ByteArrayInputStream(invalidLatGpx.toByteArray()))
        }
        assertTrue(
            "Expected 'out of bounds' in message, but got: '${ex.message}'",
            ex.message!!.contains("out of bounds")
        )
    }

    @Test
    fun parseFallbackNameWhenXmlHasNoName() {
        val noNameGpx = """
            <gpx version="1.1">
                <trk><trkseg>
                    <trkpt lat="45.0" lon="6.0"/>
                    <trkpt lat="45.01" lon="6.01"/>
                </trkseg></trk>
            </gpx>
        """.trimIndent()

        val route = GpxParser.parse(
            inputStream = ByteArrayInputStream(noNameGpx.toByteArray()),
            fallbackName = "Sunday Morning Ride"
        )
        assertEquals("Sunday Morning Ride", route.name)
        assertNotNull(route.id)
    }

    @Test
    fun buildRouteFromPointsDenseTrackSmoothsElevationsInLinearTime() {
        // Create 5,000 points spaced ~10m apart
        val points = (0 until 5000).map { i ->
            GpxParser.RawGpxPoint(
                latitude = 45.0 + (i * 0.0001),
                longitude = 6.0,
                elevationMeters = 1000.0 + (i % 50)
            )
        }

        val startTime = System.currentTimeMillis()
        val route = GpxParser.buildRouteFromPoints(
            rawPoints = points,
            name = "Dense Route"
        )
        val elapsed = System.currentTimeMillis() - startTime

        assertEquals(5000, route.points.size)
        assertTrue(
            "Sliding window elevation smoothing should complete quickly (took ${elapsed}ms)",
            elapsed < 2000
        )
        assertTrue(route.totalDistanceMeters > 0)
    }
}
