package com.velo.app.sensors.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CyclingPowerMeasurementParserTest {

    private lateinit var parser: CyclingPowerMeasurementParser

    @Before
    fun setUp() {
        parser = CyclingPowerMeasurementParser()
    }

    // Helper to construct Cycling Power Measurement packets
    private fun buildPowerPacket(
        powerWatts: Int,
        hasPedalBalance: Boolean = false,
        pedalBalanceByte: Int = 100, // 50%
        hasAccumulatedTorque: Boolean = false,
        torqueUnits: Int = 320, // 10.0 Nm
        hasWheelData: Boolean = false,
        wheelRevs: Long = 1000L,
        wheelTime: Int = 1024,
        hasCrankData: Boolean = false,
        crankRevs: Int = 0,
        crankTime: Int = 0
    ): ByteArray {
        var flags = 0
        if (hasPedalBalance) flags = flags or 0x0001
        if (hasAccumulatedTorque) flags = flags or 0x0004
        if (hasWheelData) flags = flags or 0x0010
        if (hasCrankData) flags = flags or 0x0020

        val bytes = mutableListOf<Byte>()
        // 2 octets flags (uint16 little-endian)
        bytes.add((flags and 0xFF).toByte())
        bytes.add(((flags shr 8) and 0xFF).toByte())

        // 2 octets instantaneous power (sint16 little-endian)
        bytes.add((powerWatts and 0xFF).toByte())
        bytes.add(((powerWatts shr 8) and 0xFF).toByte())

        if (hasPedalBalance) {
            bytes.add((pedalBalanceByte and 0xFF).toByte())
        }

        if (hasAccumulatedTorque) {
            bytes.add((torqueUnits and 0xFF).toByte())
            bytes.add(((torqueUnits shr 8) and 0xFF).toByte())
        }

        if (hasWheelData) {
            bytes.add((wheelRevs and 0xFF).toByte())
            bytes.add(((wheelRevs shr 8) and 0xFF).toByte())
            bytes.add(((wheelRevs shr 16) and 0xFF).toByte())
            bytes.add(((wheelRevs shr 24) and 0xFF).toByte())
            bytes.add((wheelTime and 0xFF).toByte())
            bytes.add(((wheelTime shr 8) and 0xFF).toByte())
        }

        if (hasCrankData) {
            bytes.add((crankRevs and 0xFF).toByte())
            bytes.add(((crankRevs shr 8) and 0xFF).toByte())
            bytes.add((crankTime and 0xFF).toByte())
            bytes.add(((crankTime shr 8) and 0xFF).toByte())
        }

        return bytes.toByteArray()
    }

    // --- Basic Power Parsing Tests ---

    @Test
    fun testParseNullOrTooShortReturnsNull() {
        assertNull(parser.parse(null))
        assertNull(parser.parse(byteArrayOf()))
        assertNull(parser.parse(byteArrayOf(0x00, 0x00, 0x00))) // only 3 bytes, requires >= 4
        assertNull(CyclingPowerMeasurementParser.parseRaw(null))
        assertNull(CyclingPowerMeasurementParser.parseRaw(byteArrayOf(0x00, 0x00)))
    }

    @Test
    fun testInstantaneousPowerUnpacking() {
        // 0 W
        val zero = buildPowerPacket(powerWatts = 0)
        val resZero = parser.parse(zero)
        assertNotNull(resZero)
        assertEquals(0, resZero!!.instantaneousPowerWatts)

        // 250 W (0x00FA)
        val p250 = buildPowerPacket(powerWatts = 250)
        val res250 = parser.parse(p250)
        assertEquals(250, res250?.instantaneousPowerWatts)

        // 1200 W (0x04B0)
        val p1200 = buildPowerPacket(powerWatts = 1200)
        val res1200 = parser.parse(p1200)
        assertEquals(1200, res1200?.instantaneousPowerWatts)
    }

    @Test
    fun testNegativePowerCoercedToZero() {
        // Negative sint16 power: -25W (0xFFE7)
        val packet = byteArrayOf(0x00, 0x00, 0xE7.toByte(), 0xFF.toByte())
        val result = parser.parse(packet)
        assertNotNull(result)
        assertEquals(0, result!!.instantaneousPowerWatts)
    }

    // --- Crank Revolution Parsing at Variable Offsets (Acceptance Criterion) ---

    @Test
    fun testCrankParsingWithBit5OnlyOffset4() {
        // Flags = 0x0020, offset = 4
        val packet = buildPowerPacket(
            powerWatts = 200,
            hasCrankData = true,
            crankRevs = 120,
            crankTime = 1024
        )
        val raw = CyclingPowerMeasurementParser.parseRaw(packet)
        assertNotNull(raw)
        assertTrue(raw!!.hasCrankRevolutionData)
        assertNotNull(raw.crank)
        assertEquals(120, raw.crank!!.cumulativeRevolutions)
        assertEquals(1024, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testCrankParsingWithPedalBalanceAndCrankOffset5() {
        // Flags = 0x0021, offset = 4 + 1 = 5
        val packet = buildPowerPacket(
            powerWatts = 220,
            hasPedalBalance = true,
            pedalBalanceByte = 90, // 45.0%
            hasCrankData = true,
            crankRevs = 345,
            crankTime = 2048
        )
        val raw = CyclingPowerMeasurementParser.parseRaw(packet)
        assertNotNull(raw)
        assertTrue(raw!!.hasPedalPowerBalance)
        assertEquals(45.0f, raw.pedalPowerBalancePercent!!, 0.01f)
        assertTrue(raw.hasCrankRevolutionData)
        assertNotNull(raw.crank)
        assertEquals(345, raw.crank!!.cumulativeRevolutions)
        assertEquals(2048, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testCrankParsingWithAccumulatedTorqueAndCrankOffset6() {
        // Flags = 0x0024, offset = 4 + 2 = 6
        val packet = buildPowerPacket(
            powerWatts = 280,
            hasAccumulatedTorque = true,
            torqueUnits = 320, // 320 / 32 = 10 Nm
            hasCrankData = true,
            crankRevs = 500,
            crankTime = 4096
        )
        val raw = CyclingPowerMeasurementParser.parseRaw(packet)
        assertNotNull(raw)
        assertTrue(raw!!.hasAccumulatedTorque)
        assertEquals(10.0f, raw.accumulatedTorqueNm!!, 0.01f)
        assertTrue(raw.hasCrankRevolutionData)
        assertNotNull(raw.crank)
        assertEquals(500, raw.crank!!.cumulativeRevolutions)
        assertEquals(4096, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testCrankParsingWithWheelDataAndCrankOffset10() {
        // Flags = 0x0030, offset = 4 + 6 = 10
        val packet = buildPowerPacket(
            powerWatts = 310,
            hasWheelData = true,
            wheelRevs = 50000L,
            wheelTime = 3000,
            hasCrankData = true,
            crankRevs = 750,
            crankTime = 6000
        )
        val raw = CyclingPowerMeasurementParser.parseRaw(packet)
        assertNotNull(raw)
        assertTrue(raw!!.hasWheelRevolutionData)
        assertTrue(raw.hasCrankRevolutionData)
        assertNotNull(raw.crank)
        assertEquals(750, raw.crank!!.cumulativeRevolutions)
        assertEquals(6000, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testCrankParsingWithPedalBalanceTorqueAndCrankOffset7() {
        // Flags = 0x0025, offset = 4 + 1 + 2 = 7
        val packet = buildPowerPacket(
            powerWatts = 250,
            hasPedalBalance = true,
            hasAccumulatedTorque = true,
            hasCrankData = true,
            crankRevs = 999,
            crankTime = 8000
        )
        val raw = CyclingPowerMeasurementParser.parseRaw(packet)
        assertNotNull(raw)
        assertTrue(raw!!.hasPedalPowerBalance)
        assertTrue(raw.hasAccumulatedTorque)
        assertTrue(raw.hasCrankRevolutionData)
        assertNotNull(raw.crank)
        assertEquals(999, raw.crank!!.cumulativeRevolutions)
        assertEquals(8000, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testCrankParsingWithAllFieldsOffset13() {
        // Flags = 0x0035, offset = 4 + 1 + 2 + 6 = 13
        val packet = buildPowerPacket(
            powerWatts = 350,
            hasPedalBalance = true,
            hasAccumulatedTorque = true,
            hasWheelData = true,
            hasCrankData = true,
            crankRevs = 1234,
            crankTime = 9999
        )
        val raw = CyclingPowerMeasurementParser.parseRaw(packet)
        assertNotNull(raw)
        assertTrue(raw!!.hasPedalPowerBalance)
        assertTrue(raw.hasAccumulatedTorque)
        assertTrue(raw.hasWheelRevolutionData)
        assertTrue(raw.hasCrankRevolutionData)
        assertNotNull(raw.crank)
        assertEquals(1234, raw.crank!!.cumulativeRevolutions)
        assertEquals(9999, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testTruncatedCrankDataHandledGracefully() {
        // Bit 5 set (0x0020), but packet only has 6 bytes total instead of 4 + 4 = 8
        val truncated = byteArrayOf(0x20, 0x00, 0xC8.toByte(), 0x00, 0x0A, 0x00)
        val raw = CyclingPowerMeasurementParser.parseRaw(truncated)
        assertNotNull(raw)
        assertEquals(200, raw!!.instantaneousPowerWatts)
        assertTrue(raw.hasCrankRevolutionData)
        assertNull("Crank should be null if packet is truncated", raw.crank)

        val result = parser.parse(truncated)
        assertNotNull(result)
        assertEquals(200, result!!.instantaneousPowerWatts)
        assertNull(result.cadenceRpm)
    }

    // --- Cadence & Rollover Arithmetic Tests ---

    @Test
    fun testCadenceCalculationFromPowerCrankData() {
        // Baseline sample: crank revs = 100, crank time = 1024
        parser.parse(buildPowerPacket(powerWatts = 200, hasCrankData = true, crankRevs = 100, crankTime = 1024))

        // Second sample 1.0s later (delta time = 1024 ticks): 1.5 revs -> 90 RPM
        // 3 revs in 2.0s = 2048 ticks -> (3 / 2.0) * 60 = 90 RPM
        val result = parser.parse(buildPowerPacket(
            powerWatts = 200,
            hasCrankData = true,
            crankRevs = 103,
            crankTime = 1024 + 2048
        ))

        assertNotNull(result)
        assertEquals(3, result!!.crankRevsDelta)
        assertEquals(2048, result.crankTimeDelta)
        assertEquals(90, result.cadenceRpm)
    }

    @Test
    fun testCrankRolloverAcross16BitBoundaryInPowerPacket() {
        // Arithmetic check: 0xFFFF -> 0x000A = 11 revs
        val deltaRevs = CyclingPowerMeasurementParser.calculateCrankRevsDelta(0x000A, 0xFFFF)
        assertEquals(11, deltaRevs)

        // Baseline near 16-bit max: 65532 (0xFFFC)
        parser.parse(buildPowerPacket(powerWatts = 240, hasCrankData = true, crankRevs = 0xFFFC, crankTime = 1000))

        // 5 crank revs later: 0xFFFC + 5 = 0x0001
        // Time elapsed: 3.0s = 3072 ticks -> (5 revs / 3.0s) * 60 = 100 RPM
        val result = parser.parse(buildPowerPacket(
            powerWatts = 250,
            hasCrankData = true,
            crankRevs = 0x0001,
            crankTime = 1000 + 3072
        ))

        assertNotNull(result)
        assertEquals(5, result!!.crankRevsDelta)
        assertEquals(3072, result.crankTimeDelta)
        assertEquals(100, result.cadenceRpm)
        assertEquals(250, result.instantaneousPowerWatts)
    }

    @Test
    fun test1024HzTimeRolloverInPowerPacket() {
        // Pure time delta check: 65000 -> 500 = 1036 ticks (~1.0117s)
        val deltaTime = CyclingPowerMeasurementParser.calculateTimeDelta(500, 65000)
        assertEquals(1036, deltaTime)

        // Baseline near timer overflow
        parser.parse(buildPowerPacket(powerWatts = 200, hasCrankData = true, crankRevs = 1000, crankTime = 65000))

        // 2 revs in 1036 ticks (~1.0117s) -> (2 / 1.0117) * 60 = 118 RPM
        val result = parser.parse(buildPowerPacket(
            powerWatts = 220,
            hasCrankData = true,
            crankRevs = 1002,
            crankTime = 500
        ))

        assertNotNull(result)
        assertEquals(2, result!!.crankRevsDelta)
        assertEquals(1036, result.crankTimeDelta)
        val expectedCadence = ((2.0 / (1036.0 / 1024.0)) * 60.0).toInt()
        assertEquals(expectedCadence, result.cadenceRpm)
        assertEquals(220, result.instantaneousPowerWatts)
    }

    @Test
    fun testZeroCrankDeltaDoesNotProduceCadence() {
        parser.parse(buildPowerPacket(powerWatts = 180, hasCrankData = true, crankRevs = 50, crankTime = 1000))

        // Crank has not moved (coasting or stationary)
        val result = parser.parse(buildPowerPacket(powerWatts = 0, hasCrankData = true, crankRevs = 50, crankTime = 2048))

        assertNotNull(result)
        assertEquals(0, result!!.instantaneousPowerWatts)
        assertEquals(0, result.crankRevsDelta)
        assertNull("Cadence should be null when crank revs delta is zero", result.cadenceRpm)
    }

    @Test
    fun testZeroTimeDeltaDoesNotProduceCadence() {
        parser.parse(buildPowerPacket(powerWatts = 180, hasCrankData = true, crankRevs = 50, crankTime = 1000))

        // Repeated timestamp
        val result = parser.parse(buildPowerPacket(powerWatts = 180, hasCrankData = true, crankRevs = 51, crankTime = 1000))

        assertNotNull(result)
        assertNull(result!!.cadenceRpm)
    }

    @Test
    fun testResetClearsInternalState() {
        parser.parse(buildPowerPacket(powerWatts = 200, hasCrankData = true, crankRevs = 50, crankTime = 1000))
        parser.reset()

        assertNull(parser.lastCrankRevs)
        assertNull(parser.lastCrankTime)

        // After reset, next packet acts as initial baseline
        val result = parser.parse(buildPowerPacket(powerWatts = 210, hasCrankData = true, crankRevs = 52, crankTime = 2048))
        assertNotNull(result)
        assertNull(result!!.cadenceRpm)
    }
}
