package com.velo.app.data.export

import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.TimedSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class RecordedGpxRideParserTest {

    @Test
    fun testRoundTripSerializeAndParseRestoresMetricsAndZones() {
        val baseTime = 1700000000000L
        val original = buildRoundTripRide(baseTime)

        val gpx = GpxSerializer.serializeToGpx(original)
        val parsed = RecordedGpxRideParser.parse(ByteArrayInputStream(gpx.toByteArray()), original.id)

        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals("ride-roundtrip-1", parsed.id)
        assertEquals("Morning <Alps> Climb", parsed.title)
        assertEquals(baseTime, parsed.startTimeEpochMs)
        assertEquals(baseTime + 3000L, parsed.endTimeEpochMs)
        assertEquals(3L, parsed.durationSeconds)
        assertEquals(4, parsed.locationPoints.size)
        assertTrue("Distance should be > 30m", parsed.distanceMeters > 30.0)
        assertEquals(5.5f, parsed.elevationGainMeters, 0.1f)
        assertEquals(85, parsed.avgCadenceRpm)
        assertEquals(90, parsed.maxCadenceRpm)
        assertEquals(240, parsed.avgPowerWatts)
        assertEquals(280, parsed.maxPowerWatts)
        assertEquals(141, parsed.avgHeartRateBpm)
        assertEquals(170, parsed.maxHeartRateBpm)
        assertEquals(43.2f, parsed.maxSpeedKmh, 0.05f)
        assertEquals(1L, parsed.heartRateZoneDurationsSeconds[HeartRateZone.WARMUP])
        assertEquals(1L, parsed.heartRateZoneDurationsSeconds[HeartRateZone.AEROBIC])
        assertEquals(1L, parsed.heartRateZoneDurationsSeconds[HeartRateZone.CARDIO])
        assertEquals(1L, parsed.heartRateZoneDurationsSeconds[HeartRateZone.PEAK])
    }

    private fun buildRoundTripRide(baseTime: Long): CompletedRide = CompletedRide(
        id = "ride-roundtrip-1",
        title = "Morning <Alps> Climb",
        startTimeEpochMs = baseTime,
        endTimeEpochMs = baseTime + 3000L,
        durationSeconds = 3L,
        distanceMeters = 30.0,
        avgSpeedKmh = 36.0f,
        maxSpeedKmh = 43.2f,
        avgCadenceRpm = 85,
        maxCadenceRpm = 90,
        avgPowerWatts = 240,
        maxPowerWatts = 280,
        elevationGainMeters = 5.5f,
        avgHeartRateBpm = 145,
        maxHeartRateBpm = 170,
        locationPoints = listOf(
            RecordedLocationPoint(baseTime, 45.5000, -73.5000, altitudeMeters = 100.0, speedMps = 8.0f),
            RecordedLocationPoint(baseTime + 1000L, 45.5001, -73.5000, altitudeMeters = 102.5, speedMps = 10.0f),
            RecordedLocationPoint(baseTime + 2000L, 45.5002, -73.5000, altitudeMeters = 101.5, speedMps = 11.0f),
            RecordedLocationPoint(baseTime + 3000L, 45.5003, -73.5000, altitudeMeters = 104.5, speedMps = 12.0f)
        ),
        speedSamples = listOf(
            TimedSample(baseTime, 28.8f),
            TimedSample(baseTime + 1000L, 36.0f),
            TimedSample(baseTime + 2000L, 39.6f),
            TimedSample(baseTime + 3000L, 43.2f)
        ),
        cadenceSamples = listOf(
            TimedSample(baseTime, 80),
            TimedSample(baseTime + 1000L, 84),
            TimedSample(baseTime + 2000L, 86),
            TimedSample(baseTime + 3000L, 90)
        ),
        powerSamples = listOf(
            TimedSample(baseTime, 200),
            TimedSample(baseTime + 1000L, 230),
            TimedSample(baseTime + 2000L, 250),
            TimedSample(baseTime + 3000L, 280)
        ),
        heartRateSamples = listOf(
            TimedSample(baseTime, 110),
            TimedSample(baseTime + 1000L, 130),
            TimedSample(baseTime + 2000L, 155),
            TimedSample(baseTime + 3000L, 170)
        )
    )

    @Test
    fun testParsesMillisTimestampFormatAndHandlesMalformedXml() {
        val gpxWithMillis = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
              <metadata><name>Millis Ride</name></metadata>
              <trk><trkseg>
                <trkpt lat="45.0" lon="-73.0">
                  <ele>50.0</ele>
                  <time>2023-11-14T22:13:20.250Z</time>
                </trkpt>
                <trkpt lat="45.001" lon="-73.0">
                  <ele>55.0</ele>
                  <time>2023-11-14T22:13:25.250Z</time>
                </trkpt>
              </trkseg></trk>
            </gpx>
        """.trimIndent()

        val parsed = RecordedGpxRideParser.parse(ByteArrayInputStream(gpxWithMillis.toByteArray()), "millis-1")
        assertNotNull(parsed)
        assertEquals("Millis Ride", parsed?.title)
        assertEquals(5L, parsed?.durationSeconds)
        assertEquals(5.0f, parsed?.elevationGainMeters ?: 0f, 0.01f)

        val brokenXml = "<gpx><trk><trkseg><trkpt lat=\"45.0\">"
        val malformedResult = RecordedGpxRideParser.parse(ByteArrayInputStream(brokenXml.toByteArray()), "bad")
        assertNull(malformedResult)
    }
}
