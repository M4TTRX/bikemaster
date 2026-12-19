package com.velo.shared

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class WearProtocolTest {

    @Test
    fun pathConstantsMatchDocumentedContract() {
        assertEquals("velo_wear_app", WearProtocol.CAPABILITY_WEAR_APP)
        assertEquals("/velo/heart_rate", WearProtocol.PATH_HEART_RATE)
        assertEquals("/velo/status", WearProtocol.PATH_RIDE_STATUS)
        assertEquals("/velo/status_request", WearProtocol.PATH_STATUS_REQUEST)
        assertEquals("/velo/open_companion", WearProtocol.PATH_OPEN_COMPANION)
        assertEquals("/velo/telemetry", WearProtocol.PATH_TELEMETRY)
    }

    @Test
    fun telemetryRoundTripsMetricAndImperial() {
        val metric = WearTelemetry(
            speedKmh = 32.4f,
            distanceMeters = 24_800.5,
            elapsedTimeSeconds = 4_365L,
            heartRateBpm = 148,
            isImperial = false
        )
        val encodedMetric = WearProtocol.encodeTelemetry(metric)
        assertEquals(WearProtocol.TELEMETRY_BYTE_SIZE, encodedMetric.size)
        assertEquals(metric, WearProtocol.decodeTelemetry(encodedMetric))

        val imperial = metric.copy(isImperial = true, heartRateBpm = 0)
        val encodedImperial = WearProtocol.encodeTelemetry(imperial)
        assertEquals(WearProtocol.TELEMETRY_BYTE_SIZE, encodedImperial.size)
        assertEquals(imperial, WearProtocol.decodeTelemetry(encodedImperial))
    }

    private fun rawTelemetry(
        version: Byte = WearProtocol.TELEMETRY_FORMAT_VERSION,
        speedKmh: Float = 10.0f,
        distanceMeters: Double = 5.0,
        elapsedTimeSeconds: Long = 10L,
        heartRateBpm: Int = 120
    ): ByteArray = ByteBuffer.allocate(WearProtocol.TELEMETRY_BYTE_SIZE)
        .put(version)
        .putFloat(speedKmh)
        .putDouble(distanceMeters)
        .putLong(elapsedTimeSeconds)
        .putInt(heartRateBpm)
        .put(0)
        .array()

    @Test
    fun telemetryRejectsMalformedVersionAndInvalidValues() {
        assertNull(WearProtocol.decodeTelemetry(null))
        assertNull(WearProtocol.decodeTelemetry(byteArrayOf()))
        assertNull(WearProtocol.decodeTelemetry(ByteArray(WearProtocol.TELEMETRY_BYTE_SIZE - 1)))
        assertNull(WearProtocol.decodeTelemetry(ByteArray(WearProtocol.TELEMETRY_BYTE_SIZE + 1)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(version = 99)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(speedKmh = Float.NaN)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(speedKmh = -1.0f)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(distanceMeters = Double.POSITIVE_INFINITY)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(distanceMeters = -5.0)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(elapsedTimeSeconds = -1L)))
        assertNull(WearProtocol.decodeTelemetry(rawTelemetry(heartRateBpm = -1)))
    }

    @Test
    fun heartRateZoneBoundariesMatchSpecification() {
        assertNull(WearHeartRateZone.fromBpm(0))
        assertNull(WearHeartRateZone.fromBpm(-10))
        assertEquals(WearHeartRateZone.WARMUP, WearHeartRateZone.fromBpm(114))
        assertEquals(WearHeartRateZone.AEROBIC, WearHeartRateZone.fromBpm(115))
        assertEquals(WearHeartRateZone.AEROBIC, WearHeartRateZone.fromBpm(139))
        assertEquals(WearHeartRateZone.CARDIO, WearHeartRateZone.fromBpm(140))
        assertEquals(WearHeartRateZone.CARDIO, WearHeartRateZone.fromBpm(164))
        assertEquals(WearHeartRateZone.PEAK, WearHeartRateZone.fromBpm(165))
    }

    @Test
    fun heartRateRoundTripAcrossValidBounds() {
        for (bpm in listOf(WearProtocol.MIN_HEART_RATE_BPM, 142, WearProtocol.MAX_HEART_RATE_BPM)) {
            val encoded = WearProtocol.encodeHeartRate(bpm)
            assertEquals(WearProtocol.HEART_RATE_BYTE_SIZE, encoded.size)
            assertEquals(bpm, WearProtocol.decodeHeartRate(encoded))
        }
    }

    @Test
    fun heartRateRejectsInvalidLengthsAndOutOfRangeValues() {
        assertNull(WearProtocol.decodeHeartRate(null))
        assertNull(WearProtocol.decodeHeartRate(byteArrayOf()))
        assertNull(WearProtocol.decodeHeartRate(byteArrayOf(1, 2, 3)))
        assertNull(WearProtocol.decodeHeartRate(byteArrayOf(1, 2, 3, 4, 5)))
        assertNull(
            WearProtocol.decodeHeartRate(
                ByteBuffer.allocate(WearProtocol.HEART_RATE_BYTE_SIZE)
                    .putInt(WearProtocol.MIN_HEART_RATE_BPM - 1)
                    .array()
            )
        )
        assertNull(
            WearProtocol.decodeHeartRate(
                ByteBuffer.allocate(WearProtocol.HEART_RATE_BYTE_SIZE)
                    .putInt(WearProtocol.MAX_HEART_RATE_BPM + 1)
                    .array()
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun encodeHeartRateThrowsWhenBelowMinimum() {
        WearProtocol.encodeHeartRate(WearProtocol.MIN_HEART_RATE_BPM - 1)
    }

    @Test
    fun rideStatusRoundTripsForAllEntries() {
        RideStatus.entries.forEach { status ->
            val encoded = WearProtocol.encodeRideStatus(status)
            assertArrayEquals(status.name.toByteArray(Charsets.UTF_8), encoded)
            assertEquals(status, WearProtocol.decodeRideStatus(encoded))
        }
    }

    @Test
    fun parseWearStatusSignalHandlesBlankAndCaseInsensitiveValues() {
        assertEquals(WearStatusSignal.NOT_CONNECTED, WearProtocol.parseWearStatusSignal(null))
        assertEquals(WearStatusSignal.NOT_CONNECTED, WearProtocol.parseWearStatusSignal("  "))
        assertEquals(WearStatusSignal.RECORDING, WearProtocol.parseWearStatusSignal("recording"))
        assertEquals(WearStatusSignal.PAUSED, WearProtocol.parseWearStatusSignal(" PAUSED "))
        assertEquals(WearStatusSignal.DISCONNECTED, WearProtocol.parseWearStatusSignal("disconnected"))
        assertNull(WearProtocol.parseWearStatusSignal("UNKNOWN_SIGNAL"))
    }
}
