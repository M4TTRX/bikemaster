package com.velo.shared

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalKotest::class)
class WearProtocolPropertyTest {

    private val config = PropTestConfig(seed = 20261218L, iterations = 300)

    @Test
    fun allValidHeartRatesRoundTripThroughCodec(): Unit = runBlocking {
        checkAll(config, Arb.int(WearProtocol.MIN_HEART_RATE_BPM..WearProtocol.MAX_HEART_RATE_BPM)) { bpm ->
            val encoded = WearProtocol.encodeHeartRate(bpm)
            assertEquals(WearProtocol.HEART_RATE_BYTE_SIZE, encoded.size)
            assertEquals(bpm, WearProtocol.decodeHeartRate(encoded))
        }
    }

    @Test
    fun outOfRangeHeartRatesNeverDecode(): Unit = runBlocking {
        checkAll(config, Arb.int()) { bpm ->
            if (bpm !in WearProtocol.MIN_HEART_RATE_BPM..WearProtocol.MAX_HEART_RATE_BPM) {
                val raw = java.nio.ByteBuffer.allocate(WearProtocol.HEART_RATE_BYTE_SIZE).putInt(bpm).array()
                assertNull(WearProtocol.decodeHeartRate(raw))
            }
        }
    }

    @Test
    fun arbitraryBytePayloadsNeverCrashHeartRateOrStatusDecoders(): Unit = runBlocking {
        checkAll(config, Arb.byteArray(Arb.int(0..32), Arb.byte())) { bytes ->
            val hr = WearProtocol.decodeHeartRate(bytes)
            if (hr != null) {
                assertTrue(hr in WearProtocol.MIN_HEART_RATE_BPM..WearProtocol.MAX_HEART_RATE_BPM)
            }
            val status = WearProtocol.decodeRideStatus(bytes)
            if (status != null) {
                assertTrue(status in RideStatus.entries)
            }
        }
    }

    @Test
    fun arbitraryStringsNeverCrashWearStatusParser(): Unit = runBlocking {
        checkAll(config, Arb.string(0..64)) { raw ->
            val parsed = WearProtocol.parseWearStatusSignal(raw)
            if (raw.isBlank()) {
                assertEquals(WearStatusSignal.NOT_CONNECTED, parsed)
            } else if (parsed != null) {
                assertTrue(parsed in WearStatusSignal.entries)
            }
        }
    }
}
