package com.velo.app.sensors.parser

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalKotest::class)
class BleParserFuzzTest {

    private val config = PropTestConfig(seed = 20261219L, iterations = 300)

    @Test
    fun hrmParserSurvivesArbitraryBytesAndProducesBoundedResults(): Unit = runBlocking {
        checkAll(config, Arb.byteArray(Arb.int(0..32), Arb.byte())) { bytes ->
            val result = HrmMeasurementParser.parse(bytes)
            if (result != null) {
                assertTrue(result.heartRate in 0..65535)
                result.energyExpendedKj?.let { assertTrue(it in 0..65535) }
                result.rrIntervalsMs.forEach { assertTrue(it >= 0) }
            }
        }
    }

    @Test
    fun cscParserSurvivesArbitraryPacketSequencesWithoutNaNOrNegativeDeltas(): Unit = runBlocking {
        checkAll(config, Arb.list(Arb.byteArray(Arb.int(0..20), Arb.byte()), 1..12)) { packets ->
            val parser = CscMeasurementParser(wheelCircumferenceMm = 2105)
            packets.forEach { packet ->
                val result = parser.parse(packet)
                if (result != null) {
                    result.speedKmh?.let { speed ->
                        assertFalse("Speed must be finite", speed.isNaN() || speed.isInfinite())
                        assertTrue("Speed must be non-negative", speed >= 0.0f)
                    }
                    result.distanceDeltaMeters?.let { dist ->
                        assertFalse("Distance must be finite", dist.isNaN() || dist.isInfinite())
                        assertTrue("Distance delta must be non-negative", dist >= 0.0)
                    }
                    result.cadenceRpm?.let { rpm ->
                        assertTrue("Cadence must be non-negative", rpm >= 0)
                    }
                    result.wheelRevsDelta?.let { assertTrue(it >= 0L) }
                    result.wheelTimeDelta?.let { assertTrue(it >= 0) }
                    result.crankRevsDelta?.let { assertTrue(it >= 0) }
                    result.crankTimeDelta?.let { assertTrue(it >= 0) }
                }
            }
        }
    }

    @Test
    fun cyclingPowerParserSurvivesArbitraryPacketSequencesAndCapsCadence(): Unit = runBlocking {
        checkAll(config, Arb.list(Arb.byteArray(Arb.int(0..24), Arb.byte()), 1..12)) { packets ->
            val parser = CyclingPowerMeasurementParser()
            packets.forEach { packet ->
                val result = parser.parse(packet)
                if (result != null) {
                    result.cadenceRpm?.let { rpm ->
                        assertTrue("Cadence must be in [0..220]", rpm in 0..220)
                    }
                    result.crankRevsDelta?.let { assertTrue(it >= 0) }
                    result.crankTimeDelta?.let { assertTrue(it >= 0) }
                }
            }
        }
    }

    @Test
    fun cscParserHandlesUint16AndUint32RolloverBoundaries() = runBlocking<Unit> {
        checkAll(
            config,
            Arb.int(1..15),
            Arb.int(1024..4096)
        ) { revStep, timeStep ->
            val parser = CscMeasurementParser(wheelCircumferenceMm = 2105)
            val startRevs = 0xFFFFFFF0L
            val startTime = 0xFFF0
            val nextRevs = (startRevs + revStep) and 0xFFFFFFFFL
            val nextTime = (startTime + timeStep) and 0xFFFF

            parser.parse(buildCscWheelPacket(startRevs, startTime))
            val result = parser.parse(buildCscWheelPacket(nextRevs, nextTime))
            requireNotNull(result)
            assertTrue((result.wheelRevsDelta ?: -1L) == revStep.toLong())
            assertTrue((result.wheelTimeDelta ?: -1) == timeStep)
            assertTrue((result.distanceDeltaMeters ?: 0.0) > 0.0)
            assertTrue((result.speedKmh ?: 0.0f) in 0.5f..150f)
        }
    }

    @Test
    fun cscParserRejectsImplausibleSpeedSpikesAcrossRollover() {
        val parser = CscMeasurementParser(wheelCircumferenceMm = 2105)
        parser.parse(buildCscWheelPacket(0xFFFFFFF8L, 0xFFFC))
        val spike = parser.parse(buildCscWheelPacket(100L, 6))
        requireNotNull(spike)
        assertTrue(spike.wheelRevsDelta == 108L)
        assertTrue(spike.wheelTimeDelta == 10)
        assertTrue(spike.speedKmh == null && spike.distanceDeltaMeters == null)
    }

    private fun buildCscWheelPacket(revs: Long, eventTime: Int): ByteArray {
        return byteArrayOf(
            0x01,
            (revs and 0xFF).toByte(),
            ((revs shr 8) and 0xFF).toByte(),
            ((revs shr 16) and 0xFF).toByte(),
            ((revs shr 24) and 0xFF).toByte(),
            (eventTime and 0xFF).toByte(),
            ((eventTime shr 8) and 0xFF).toByte()
        )
    }
}
