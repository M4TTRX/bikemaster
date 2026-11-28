package com.velo.app.data.export

import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.TimedSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxSerializerTest {

    @Test
    @Suppress("LongMethod")
    fun testSerializeToGpxContainsStandardElements() {
        val ride = CompletedRide(
            id = "test-ride-123",
            title = "Morning Ride <Special>",
            startTimeEpochMs = 1700000000000L,
            endTimeEpochMs = 1700003600000L,
            durationSeconds = 3600L,
            distanceMeters = 25000.0,
            avgSpeedKmh = 25.0f,
            maxSpeedKmh = 42.0f,
            avgCadenceRpm = 85,
            avgPowerWatts = 200,
            elevationGainMeters = 150.0f,
            avgHeartRateBpm = 145,
            heartRateZoneDurationsSeconds = mapOf(
                HeartRateZone.WARMUP to 300L,
                HeartRateZone.AEROBIC to 1800L,
                HeartRateZone.CARDIO to 1200L,
                HeartRateZone.PEAK to 300L
            ),
            locationPoints = listOf(
                RecordedLocationPoint(
                    timestampEpochMs = 1700000000000L,
                    latitude = 37.7749,
                    longitude = -122.4194,
                    altitudeMeters = 15.5,
                    speedMps = 7.0f
                ),
                RecordedLocationPoint(
                    timestampEpochMs = 1700000001000L,
                    latitude = 37.7750,
                    longitude = -122.4193,
                    altitudeMeters = 16.0,
                    speedMps = 7.2f
                )
            ),
            speedSamples = listOf(
                TimedSample(1700000000000L, 25.2f),
                TimedSample(1700000001000L, 25.9f)
            ),
            cadenceSamples = listOf(
                TimedSample(1700000000000L, 88),
                TimedSample(1700000001000L, 90)
            ),
            powerSamples = listOf(
                TimedSample(1700000000000L, 215),
                TimedSample(1700000001000L, 0)
            ),
            heartRateSamples = listOf(
                TimedSample(1700000000000L, 142),
                TimedSample(1700000001000L, 145)
            )
        )

        val gpx = GpxSerializer.serializeToGpx(ride)

        assertTrue("Contains XML declaration", gpx.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"))
        assertTrue("Contains gpx root with namespaces", gpx.contains("<gpx version=\"1.1\""))
        assertTrue(
            "Contains Garmin TrackPointExtension namespace",
            gpx.contains("xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\"")
        )
        assertTrue("Escapes XML special characters in title", gpx.contains("<name>Morning Ride &lt;Special&gt;</name>"))
        assertTrue("Contains trkpt lat and lon", gpx.contains("<trkpt lat=\"37.7749\" lon=\"-122.4194\">"))
        assertTrue("Contains elevation", gpx.contains("<ele>15.5</ele>"))
        assertTrue("Contains ISO timestamp", gpx.contains("<time>"))
        assertTrue("Contains HR extension", gpx.contains("<gpxtpx:hr>142</gpxtpx:hr>"))
        assertTrue("Contains Cadence extension", gpx.contains("<gpxtpx:cad>88</gpxtpx:cad>"))
        assertTrue("Contains Speed extension", gpx.contains("<gpxtpx:speed>7.00</gpxtpx:speed>"))
        assertTrue("Contains positive power extension", gpx.contains("<power>215</power>"))
        assertFalse("Omits zero power extension", gpx.contains("<power>0</power>"))

        val tpxEndIdx = gpx.indexOf("</gpxtpx:TrackPointExtension>")
        val powerIdx = gpx.indexOf("<power>215</power>")
        assertTrue(
            "Power element appears inside <extensions> after </gpxtpx:TrackPointExtension>",
            tpxEndIdx in 0 until powerIdx
        )
    }

    @Test
    fun testSerializeToGpxPowerOnlyTrackpoint() {
        val ride = CompletedRide(
            id = "power-only",
            title = "Power Only",
            startTimeEpochMs = 1700000000000L,
            endTimeEpochMs = 1700000001000L,
            durationSeconds = 1L,
            distanceMeters = 10.0,
            avgSpeedKmh = 20.0f,
            maxSpeedKmh = 20.0f,
            locationPoints = listOf(
                RecordedLocationPoint(1700000000000L, 45.5, -73.5)
            ),
            powerSamples = listOf(
                TimedSample(1700000000000L, 250)
            )
        )

        val gpx = GpxSerializer.serializeToGpx(ride)

        assertTrue("Emits extensions wrapper for power-only point", gpx.contains("<extensions>"))
        assertTrue("Emits power element", gpx.contains("<power>250</power>"))
        assertFalse(
            "Omits empty TrackPointExtension when no speed/hr/cad",
            gpx.contains("<gpxtpx:TrackPointExtension>")
        )
    }
}
