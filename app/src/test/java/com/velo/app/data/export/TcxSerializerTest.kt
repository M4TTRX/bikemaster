package com.velo.app.data.export

import com.velo.app.model.CompletedRide
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.TimedSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TcxSerializerTest {

    @Test
    fun testSerializeOutdoorRideContainsPositionAndExtensions() {
        val ride = CompletedRide(
            id = "outdoor-tcx",
            title = "Lunch & Climb",
            startTimeEpochMs = 1700000000000L,
            endTimeEpochMs = 1700000002000L,
            durationSeconds = 2L,
            distanceMeters = 14.2,
            avgSpeedKmh = 25.5f,
            maxSpeedKmh = 36.0f,
            avgCadenceRpm = 88,
            maxCadenceRpm = 92,
            avgPowerWatts = 240,
            maxPowerWatts = 300,
            elevationGainMeters = 4.0f,
            avgHeartRateBpm = 152,
            maxHeartRateBpm = 160,
            locationPoints = listOf(
                RecordedLocationPoint(1700000000000L, 37.7749, -122.4194, altitudeMeters = 15.5, speedMps = 7.0f),
                RecordedLocationPoint(1700000001000L, 37.7750, -122.4193, altitudeMeters = 19.5, speedMps = 10.0f)
            ),
            speedSamples = listOf(
                TimedSample(1700000000000L, 25.2f),
                TimedSample(1700000001000L, 36.0f)
            ),
            cadenceSamples = listOf(
                TimedSample(1700000000000L, 86),
                TimedSample(1700000001000L, 90)
            ),
            powerSamples = listOf(
                TimedSample(1700000000000L, 220),
                TimedSample(1700000001000L, 260)
            ),
            heartRateSamples = listOf(
                TimedSample(1700000000000L, 148),
                TimedSample(1700000001000L, 156)
            )
        )

        val tcx = TcxSerializer.serializeToTcx(ride)

        assertTrue(tcx.contains("<TrainingCenterDatabase"))
        assertTrue(tcx.contains("<Activity Sport=\"Biking\">"))
        assertTrue(tcx.contains("<TotalTimeSeconds>2.0</TotalTimeSeconds>"))
        assertTrue(tcx.contains("<DistanceMeters>14.2</DistanceMeters>"))
        assertTrue(tcx.contains("<MaximumSpeed>10.00</MaximumSpeed>"))
        assertTrue(tcx.contains("<AverageHeartRateBpm><Value>152</Value></AverageHeartRateBpm>"))
        assertTrue(tcx.contains("<MaximumHeartRateBpm><Value>160</Value></MaximumHeartRateBpm>"))
        assertTrue(tcx.contains("<Cadence>88</Cadence>"))
        assertTrue(tcx.contains("<LatitudeDegrees>37.7749</LatitudeDegrees>"))
        assertTrue(tcx.contains("<LongitudeDegrees>-122.4194</LongitudeDegrees>"))
        assertTrue(tcx.contains("<AltitudeMeters>15.5</AltitudeMeters>"))
        assertTrue(tcx.contains("<ns3:Speed>7.00</ns3:Speed>"))
        assertTrue(tcx.contains("<ns3:Watts>220</ns3:Watts>"))
        assertTrue(tcx.contains("<Notes>Lunch &amp; Climb</Notes>"))
    }

    @Test
    fun testSerializeIndoorRideWithZeroLocationPointsUsesSampleTimestamps() {
        val ride = CompletedRide(
            id = "indoor-tcx",
            title = "Evening Trainer",
            startTimeEpochMs = 1700000000000L,
            endTimeEpochMs = 1700000003000L,
            durationSeconds = 3L,
            distanceMeters = 21.0,
            avgSpeedKmh = 25.2f,
            maxSpeedKmh = 28.8f,
            avgCadenceRpm = 90,
            avgPowerWatts = 210,
            avgHeartRateBpm = 140,
            maxHeartRateBpm = 144,
            locationPoints = emptyList(),
            speedSamples = listOf(
                TimedSample(1700000000000L, 25.2f),
                TimedSample(1700000002000L, 28.8f)
            ),
            cadenceSamples = listOf(
                TimedSample(1700000000000L, 90),
                TimedSample(1700000002000L, 92)
            ),
            powerSamples = listOf(
                TimedSample(1700000000000L, 205),
                TimedSample(1700000002000L, 215)
            ),
            heartRateSamples = listOf(
                TimedSample(1700000000000L, 138),
                TimedSample(1700000002000L, 142)
            )
        )

        val tcx = TcxSerializer.serializeToTcx(ride)

        assertTrue(tcx.contains("<Activity Sport=\"Biking\">"))
        assertTrue(tcx.contains("<Track>"))
        assertTrue(tcx.contains("<Trackpoint>"))
        assertFalse("Indoor ride must not emit GPS Position tags", tcx.contains("<Position>"))
        assertFalse("Indoor ride must not emit AltitudeMeters tags", tcx.contains("<AltitudeMeters>"))
        assertTrue(tcx.contains("<HeartRateBpm><Value>138</Value></HeartRateBpm>"))
        assertTrue(tcx.contains("<ns3:Watts>205</ns3:Watts>"))
        assertTrue(tcx.contains("<ns3:Speed>8.00</ns3:Speed>"))
        assertTrue(tcx.contains("<Cadence>92</Cadence>"))
    }
}
