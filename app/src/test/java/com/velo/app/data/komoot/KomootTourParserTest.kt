package com.velo.app.data.komoot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KomootTourParserTest {

    @Test
    fun parseJsonValidV007PayloadProducesRouteWithSmoothedElevationAndClimbs() {
        // Construct coordinates that ascend from 1400m to 1480m over ~800m
        // 45.000 to 45.007 is ~778 meters north
        val jsonPayload = """
        {
          "id": 3353470157,
          "name": "Col du Lautaret Ascent",
          "distance": 850.0,
          "duration": 420.0,
          "elevation_up": 80.0,
          "elevation_down": 0.0,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0000, "lng": 6.4000, "alt": 1400.0, "t": 1600000000 },
                { "lat": 45.0010, "lng": 6.4000, "alt": 1410.0, "t": 1600000030 },
                { "lat": 45.0020, "lng": 6.4000, "alt": 1420.0, "t": 1600000060 },
                { "lat": 45.0030, "lng": 6.4000, "alt": 1430.0, "t": 1600000090 },
                { "lat": 45.0040, "lng": 6.4000, "alt": 1440.0, "t": 1600000120 },
                { "lat": 45.0050, "lng": 6.4000, "alt": 1450.0, "t": 1600000150 },
                { "lat": 45.0060, "lng": 6.4000, "alt": 1465.0, "t": 1600000180 },
                { "lat": 45.0070, "lng": 6.4000, "alt": 1480.0, "t": 1600000210 }
              ]
            }
          }
        }
        """.trimIndent()

        val route = KomootTourParser.parseJson(jsonPayload, "3353470157")

        assertNotNull(route)
        assertEquals("Col du Lautaret Ascent", route.name)
        assertEquals("KOMOOT", route.sourceType)
        assertEquals(8, route.points.size)

        // Cumulative distance checks
        assertEquals(0.0, route.points.first().cumulativeDistanceMeters, 0.001)
        assertTrue("Distance should increase", route.totalDistanceMeters > 700.0)

        for (i in 1 until route.points.size) {
            assertTrue(
                "Distance must be monotonically increasing at point $i",
                route.points[i].cumulativeDistanceMeters > route.points[i - 1].cumulativeDistanceMeters
            )
        }

        // Elevation and climb checks
        assertTrue("Total elevation gain should be positive", route.totalElevationGainMeters >= 70.0)
        assertTrue("Estimated duration should be positive", route.estimatedDurationSeconds > 0)

        // Climb detection: length > 400m, gain >= 20m, grade >= 3%
        assertEquals(1, route.climbs.size)
        val climb = route.climbs.first()
        assertTrue("Climb length should exceed 400m", climb.lengthMeters >= 400.0)
        assertTrue("Climb gain should exceed 20m", climb.elevationGainMeters >= 20.0)
        assertTrue("Climb average grade should be >= 3%", climb.avgGradePercent >= 3.0f)
    }

    @Test
    fun parseJsonUsesFallbackNameWhenNameIsMissing() {
        val jsonPayload = """
        {
          "id": 99999,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": 6.0, "alt": 100.0 },
                { "lat": 45.01, "lng": 6.01, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        val route = KomootTourParser.parseJson(jsonPayload, "99999")
        assertEquals("Komoot Tour #99999", route.name)
        assertEquals("KOMOOT", route.sourceType)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseJsonThrowsOnEmptyCoordinates() {
        val jsonPayload = """
        {
          "id": 123,
          "name": "Empty Route",
          "_embedded": {
            "coordinates": {
              "items": []
            }
          }
        }
        """.trimIndent()

        KomootTourParser.parseJson(jsonPayload, "123")
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseJsonThrowsOnSingleCoordinate() {
        val jsonPayload = """
        {
          "id": 123,
          "name": "One Point Route",
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": 6.0, "alt": 100.0 }
              ]
            }
          }
        }
        """.trimIndent()

        KomootTourParser.parseJson(jsonPayload, "123")
    }

    @Test
    fun parseJsonSetsDeterministicRouteId() {
        val jsonPayload = """
        {
          "id": 3353470157,
          "name": "Deterministic Route",
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": 6.0, "alt": 100.0 },
                { "lat": 45.01, "lng": 6.01, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        val route = KomootTourParser.parseJson(jsonPayload, "3353470157")
        assertEquals("komoot-3353470157", route.id)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseJsonThrowsOnOutOfBoundsLatitude() {
        val jsonPayload = """
        {
          "id": 123,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 95.0, "lng": 6.0, "alt": 100.0 },
                { "lat": 45.0, "lng": 6.0, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        KomootTourParser.parseJson(jsonPayload, "123")
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseJsonThrowsOnOutOfBoundsLongitude() {
        val jsonPayload = """
        {
          "id": 123,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": -195.0, "alt": 100.0 },
                { "lat": 45.0, "lng": 6.0, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        KomootTourParser.parseJson(jsonPayload, "123")
    }

    @Test
    fun parseJsonNonFiniteElevationDoesNotPoisonRoute() {
        // Kotlin serialization parses JSON string with numbers or null; test null/NaN behavior
        val jsonPayload = """
        {
          "id": 123,
          "name": "Altitude Edge Route",
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": 6.0, "alt": null },
                { "lat": 45.01, "lng": 6.01, "alt": 500.0 }
              ]
            }
          }
        }
        """.trimIndent()

        val route = KomootTourParser.parseJson(jsonPayload, "123")
        assertNotNull(route)
        assertEquals(2, route.points.size)
        assertTrue(route.points.last().elevationMeters != null)
    }

    @Test
    fun parseJsonTrimsWhitespaceInTourId() {
        val jsonPayload = """
        {
          "id": 777,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": 6.0, "alt": 100.0 },
                { "lat": 45.01, "lng": 6.01, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        val route = KomootTourParser.parseJson(jsonPayload, "   777   ")
        assertEquals("komoot-777", route.id)
        assertEquals("Komoot Tour #777", route.name)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseJsonThrowsOnNullCoordinateLat() {
        val jsonPayload = """
        {
          "id": 123,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": null, "lng": 6.0, "alt": 100.0 },
                { "lat": 45.0, "lng": 6.0, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        KomootTourParser.parseJson(jsonPayload, "123")
    }

    @Test
    fun parseJsonSanitizesPrefixesInTourId() {
        val jsonPayload = """
        {
          "id": 888,
          "_embedded": {
            "coordinates": {
              "items": [
                { "lat": 45.0, "lng": 6.0, "alt": 100.0 },
                { "lat": 45.01, "lng": 6.01, "alt": 110.0 }
              ]
            }
          }
        }
        """.trimIndent()

        val routeHash = KomootTourParser.parseJson(jsonPayload, "#888")
        assertEquals("komoot-888", routeHash.id)
        assertEquals("Komoot Tour #888", routeHash.name)

        val routeTour = KomootTourParser.parseJson(jsonPayload, "tour/888")
        assertEquals("komoot-888", routeTour.id)
        assertEquals("Komoot Tour #888", routeTour.name)
    }
}

