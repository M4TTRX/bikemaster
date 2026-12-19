package com.velo.app.data.gpx

import com.velo.app.data.komoot.KomootTourParser
import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

@OptIn(ExperimentalKotest::class)
class GpxAndKomootFuzzTest {

    private val config = PropTestConfig(seed = 20261220L, iterations = 200)

    @Test
    fun arbitraryXmlLikeStringsEitherParseCleanlyOrThrowGpxParseException(): Unit = runBlocking {
        checkAll(config, Arb.string(0..256)) { payload ->
            try {
                val route = GpxParser.parse(ByteArrayInputStream(payload.toByteArray()))
                assertTrue(route.points.size >= 2)
                assertTrue(route.totalDistanceMeters.isFinite() && route.totalDistanceMeters >= 0.0)
            } catch (_: GpxParseException) {
                // Expected typed failure for malformed GPX input
            } catch (_: IOException) {
                // Expected typed failure for stream error
            }
        }
    }

    @Test
    fun generatedValidGpxRoutesProduceFiniteDistancesAndMonotonicCumulativeMeters(): Unit = runBlocking {
        checkAll(
            config,
            Arb.int(2..15),
            Arb.double(-89.0..89.0),
            Arb.double(-179.0..179.0)
        ) { count, startLat, startLon ->
            val points = (0 until count).joinToString("\n") { idx ->
                val lat = (startLat + idx * 0.001).coerceIn(-90.0, 90.0)
                val lon = (startLon + idx * 0.001).coerceIn(-180.0, 180.0)
                val ele = 100.0 + idx * 5.0
                """<trkpt lat="$lat" lon="$lon"><ele>$ele</ele></trkpt>"""
            }
            val xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                "<gpx version=\"1.1\"><trk><trkseg>$points</trkseg></trk></gpx>"
            val route = GpxParser.parse(ByteArrayInputStream(xml.toByteArray()), fallbackName = "Fuzz Route")

            assertTrue(route.totalDistanceMeters.isFinite() && route.totalDistanceMeters >= 0.0)
            assertTrue(route.totalElevationGainMeters.isFinite() && route.totalElevationGainMeters >= 0.0)
            var prevCumulative = -1.0
            route.points.forEach { pt ->
                assertFalse(pt.latitude.isNaN() || pt.longitude.isNaN())
                assertTrue(pt.cumulativeDistanceMeters >= prevCumulative)
                prevCumulative = pt.cumulativeDistanceMeters
            }
        }
    }

    @Test
    fun arbitraryKomootJsonPayloadsThrowOnlyTypedErrors(): Unit = runBlocking {
        checkAll(config, Arb.string(0..256), Arb.string(0..32)) { json, tourId ->
            try {
                val route = KomootTourParser.parseJson(json, tourId)
                assertTrue(route.points.size >= 2)
                assertTrue(route.totalDistanceMeters.isFinite())
            } catch (_: SerializationException) {
                // Expected typed failure for malformed JSON
            } catch (_: IllegalArgumentException) {
                // Expected typed failure for invalid coordinates or missing track points
            }
        }
    }

    @Test
    fun komootOutOfBoundsOrNonFiniteCoordinatesAlwaysThrowIllegalArgumentException(): Unit = runBlocking {
        checkAll(
            config,
            Arb.double(90.01..1000.0),
            Arb.double(-1000.0..-180.01)
        ) { badLat, badLon ->
            val json = """
                {
                  "name": "Bad Tour",
                  "_embedded": {
                    "coordinates": {
                      "items": [
                        {"lat": 45.0, "lng": 6.0, "alt": 200.0},
                        {"lat": $badLat, "lng": $badLon, "alt": 210.0}
                      ]
                    }
                  }
                }
            """.trimIndent()

            var threw = false
            try {
                KomootTourParser.parseJson(json, "999")
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Out-of-bounds coordinates must throw IllegalArgumentException", threw)
        }
    }
}
