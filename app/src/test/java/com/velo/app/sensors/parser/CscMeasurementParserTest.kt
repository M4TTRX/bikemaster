package com.velo.app.sensors.parser

import com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CscMeasurementParserTest {

    private lateinit var parser: CscMeasurementParser

    @Before
    fun setUp() {
        parser = CscMeasurementParser(wheelCircumferenceMm = DEFAULT_WHEEL_CIRCUMFERENCE_MM)
    }

    // Helper to build CSC packet bytes
    private fun buildCscPacket(
        wheelRevs: Long? = null,
        wheelTime: Int? = null,
        crankRevs: Int? = null,
        crankTime: Int? = null
    ): ByteArray {
        var flags = 0
        if (wheelRevs != null && wheelTime != null) flags = flags or 0x01
        if (crankRevs != null && crankTime != null) flags = flags or 0x02

        val bytes = mutableListOf<Byte>()
        bytes.add(flags.toByte())

        if (wheelRevs != null && wheelTime != null) {
            bytes.add((wheelRevs and 0xFF).toByte())
            bytes.add(((wheelRevs shr 8) and 0xFF).toByte())
            bytes.add(((wheelRevs shr 16) and 0xFF).toByte())
            bytes.add(((wheelRevs shr 24) and 0xFF).toByte())
            bytes.add((wheelTime and 0xFF).toByte())
            bytes.add(((wheelTime shr 8) and 0xFF).toByte())
        }

        if (crankRevs != null && crankTime != null) {
            bytes.add((crankRevs and 0xFF).toByte())
            bytes.add(((crankRevs shr 8) and 0xFF).toByte())
            bytes.add((crankTime and 0xFF).toByte())
            bytes.add(((crankTime shr 8) and 0xFF).toByte())
        }

        return bytes.toByteArray()
    }

    // --- Raw Unpacking Tests ---

    @Test
    fun testParseRawNullOrEmptyReturnsNull() {
        assertNull(CscMeasurementParser.parseRaw(null))
        assertNull(CscMeasurementParser.parseRaw(byteArrayOf()))
    }

    @Test
    fun testParseRawWheelOnly() {
        val packet = buildCscPacket(wheelRevs = 12345L, wheelTime = 2048)
        val raw = CscMeasurementParser.parseRaw(packet)

        assertNotNull(raw)
        assertTrue(raw!!.hasWheel)
        assertFalse(raw.hasCrank)
        assertNotNull(raw.wheel)
        assertNull(raw.crank)
        assertEquals(12345L, raw.wheel!!.cumulativeRevolutions)
        assertEquals(2048, raw.wheel!!.lastWheelEventTime)
    }

    @Test
    fun testParseRawCrankOnly() {
        val packet = buildCscPacket(crankRevs = 5432, crankTime = 4096)
        val raw = CscMeasurementParser.parseRaw(packet)

        assertNotNull(raw)
        assertFalse(raw!!.hasWheel)
        assertTrue(raw.hasCrank)
        assertNull(raw.wheel)
        assertNotNull(raw.crank)
        assertEquals(5432, raw.crank!!.cumulativeRevolutions)
        assertEquals(4096, raw.crank!!.lastCrankEventTime)
    }

    @Test
    fun testParseRawBothWheelAndCrank() {
        val packet = buildCscPacket(
            wheelRevs = 999999L,
            wheelTime = 1000,
            crankRevs = 888,
            crankTime = 2000
        )
        val raw = CscMeasurementParser.parseRaw(packet)

        assertNotNull(raw)
        assertTrue(raw!!.hasWheel)
        assertTrue(raw.hasCrank)
        assertEquals(999999L, raw.wheel?.cumulativeRevolutions)
        assertEquals(1000, raw.wheel?.lastWheelEventTime)
        assertEquals(888, raw.crank?.cumulativeRevolutions)
        assertEquals(2000, raw.crank?.lastCrankEventTime)
    }

    @Test
    fun testParseRawTruncatedWheelData() {
        // Flag claims wheel data present (0x01), but only 4 bytes provided instead of 7
        val truncated = byteArrayOf(0x01, 0x10, 0x20, 0x30)
        val raw = CscMeasurementParser.parseRaw(truncated)

        assertNotNull(raw)
        assertTrue(raw!!.hasWheel)
        assertNull(raw.wheel)
    }

    @Test
    fun testParseRawTruncatedCrankData() {
        // Flag claims crank data present (0x02), but only 3 bytes provided instead of 5
        val truncated = byteArrayOf(0x02, 0x10, 0x20)
        val raw = CscMeasurementParser.parseRaw(truncated)

        assertNotNull(raw)
        assertTrue(raw!!.hasCrank)
        assertNull(raw.crank)
    }

    @Test
    fun testParseRawBothFlagsSetButCrankTruncated() {
        // Wheel complete (7 bytes total), crank missing
        val wheelOnly = buildCscPacket(wheelRevs = 100L, wheelTime = 500)
        wheelOnly[0] = 0x03 // set both flags
        val raw = CscMeasurementParser.parseRaw(wheelOnly)

        assertNotNull(raw)
        assertTrue(raw!!.hasWheel)
        assertTrue(raw.hasCrank)
        assertNotNull(raw.wheel)
        assertNull(raw.crank)
    }

    // --- Stateful Parsing & Delta Calculation ---

    @Test
    fun testFirstSampleEstablishesBaselineWithoutDeltas() {
        val packet = buildCscPacket(
            wheelRevs = 1000L,
            wheelTime = 1024,
            crankRevs = 50,
            crankTime = 1024
        )
        val result = parser.parse(packet)

        assertNotNull(result)
        assertTrue(result!!.hasWheel)
        assertTrue(result.hasCrank)
        assertNull(result.speedKmh)
        assertNull(result.distanceDeltaMeters)
        assertNull(result.cadenceRpm)
        assertEquals(1000L, parser.lastWheelRevs)
        assertEquals(1024, parser.lastWheelTime)
        assertEquals(50, parser.lastCrankRevs)
        assertEquals(1024, parser.lastCrankTime)
    }

    @Test
    fun testSecondSampleComputesSpeedDistanceAndCadence() {
        // Sample 1 at t = 1.0s (1024 ticks)
        parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 1024, crankRevs = 50, crankTime = 1024))

        // Sample 2 at t = 2.0s (2048 ticks: dTime = 1024 ticks = 1.0s)
        // 4 wheel revs in 1.0s: dist = 4 * 2.105m = 8.42m -> speed = 8.42 m/s * 3.6 = 30.312 km/h
        // 1.5 crank revs in 1.0s: 90 RPM
        val result = parser.parse(buildCscPacket(wheelRevs = 104L, wheelTime = 2048, crankRevs = 51, crankTime = 1706))

        assertNotNull(result)
        assertEquals(4L, result!!.wheelRevsDelta)
        assertEquals(1024, result.wheelTimeDelta)
        assertEquals(8.42, result.distanceDeltaMeters!!, 0.001)
        assertEquals(30.312f, result.speedKmh!!, 0.05f)

        // Crank: 1 rev in (1706 - 1024 = 682 ticks = 0.666s) -> 1 / 0.666 * 60 = 90 RPM
        assertEquals(1, result.crankRevsDelta)
        assertEquals(682, result.crankTimeDelta)
        assertEquals(90, result.cadenceRpm)
    }

    // --- Rollover Arithmetic Acceptance Criteria ---

    @Test
    fun testWheelRevolutionRolloverAcross32BitBoundary() {
        // Test pure rollover arithmetic: 0xFFFFFFFFL -> 0x00000005L = 6 revolutions
        val deltaRevs = CscMeasurementParser.calculateWheelRevsDelta(0x00000005L, 0xFFFFFFFFL)
        assertEquals(6L, deltaRevs)

        // Stateful test across 32-bit rollover
        // Baseline just before 32-bit uint32 rollover
        parser.parse(buildCscPacket(wheelRevs = 0xFFFFFFFFL, wheelTime = 1000))

        // 6 wheel revs later at t = 1000 + 1024 ticks (1.0s later)
        val result = parser.parse(buildCscPacket(wheelRevs = 0x00000005L, wheelTime = 2024))

        assertNotNull(result)
        assertEquals(6L, result!!.wheelRevsDelta)
        assertEquals(1024, result.wheelTimeDelta)
        val expectedDistM = 6 * 2.105 // 12.63 m
        assertEquals(expectedDistM, result.distanceDeltaMeters!!, 0.001)
        val expectedSpeedKmh = (12.63 / 1.0) * 3.6 // 45.468 km/h
        assertEquals(expectedSpeedKmh.toFloat(), result.speedKmh!!, 0.05f)
    }

    @Test
    fun testCrankRevolutionRolloverAcross16BitBoundary() {
        // Test pure rollover arithmetic: 0xFFFF -> 0x000A = 11 revolutions
        val deltaRevs = CscMeasurementParser.calculateCrankRevsDelta(0x000A, 0xFFFF)
        assertEquals(11, deltaRevs)

        // Stateful test across 16-bit rollover
        // Baseline just before 16-bit uint16 rollover: 65535 (0xFFFF)
        parser.parse(buildCscPacket(crankRevs = 0xFFFF, crankTime = 2000))

        // 2 crank revs later, delta time = 1536 ticks (1.5s): (2 / 1.5) * 60 = 80 RPM
        // 0xFFFF + 2 = 0x0001
        val result = parser.parse(buildCscPacket(crankRevs = 0x0001, crankTime = 3536))

        assertNotNull(result)
        assertEquals(2, result!!.crankRevsDelta)
        assertEquals(1536, result.crankTimeDelta)
        assertEquals(80, result.cadenceRpm)
    }

    @Test
    fun test1024HzFractionalTimeRolloverForWheel() {
        // Test pure time rollover arithmetic: 65000 -> 500 across 16-bit boundary
        val deltaTime = CscMeasurementParser.calculateTimeDelta(500, 65000)
        assertEquals(1036, deltaTime) // 1036 ticks = 1.0117 seconds

        // Baseline near end of 16-bit timer (65000 / 1024 = 63.47 seconds)
        parser.parse(buildCscPacket(wheelRevs = 5000L, wheelTime = 65000))

        // Time wraps around 65535 to 500 (1036 ticks elapsed, ~1.0117s)
        // 3 wheel revs: 3 * 2.105 = 6.315 m -> 6.315 / 1.0117 * 3.6 = 22.47 km/h
        val result = parser.parse(buildCscPacket(wheelRevs = 5003L, wheelTime = 500))

        assertNotNull(result)
        assertEquals(3L, result!!.wheelRevsDelta)
        assertEquals(1036, result.wheelTimeDelta)
        assertEquals(6.315, result.distanceDeltaMeters!!, 0.001)
        val expectedSpeed = ((6.315 / (1036.0 / 1024.0)) * 3.6).toFloat()
        assertEquals(expectedSpeed, result.speedKmh!!, 0.05f)
    }

    @Test
    fun test1024HzFractionalTimeRolloverForCrank() {
        parser.parse(buildCscPacket(crankRevs = 200, crankTime = 65200))

        // Time rolls over from 65200 to 700: delta = (700 - 65200) and 0xFFFF = 1036 ticks
        // 2 crank revs in 1036 ticks (~1.0117s): (2 / 1.0117) * 60 = 118 RPM
        val result = parser.parse(buildCscPacket(crankRevs = 202, crankTime = 700))

        assertNotNull(result)
        assertEquals(2, result!!.crankRevsDelta)
        assertEquals(1036, result.crankTimeDelta)
        val expectedCadence = ((2.0 / (1036.0 / 1024.0)) * 60.0).toInt()
        assertEquals(expectedCadence, result.cadenceRpm)
    }

    // --- Edge Cases & Robustness ---

    @Test
    fun testStationaryBikeZeroRevsDoesNotUpdateSpeed() {
        parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 1000))

        // Time advances, but wheel has not moved (dRevs = 0)
        val result = parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 2024))

        assertNotNull(result)
        assertEquals(0L, result!!.wheelRevsDelta)
        assertEquals(1024, result.wheelTimeDelta)
        assertNull("Speed should be null when wheel revs delta is zero", result.speedKmh)
        assertNull("Distance delta should be null when wheel revs delta is zero", result.distanceDeltaMeters)
    }

    @Test
    fun testZeroTimeDeltaDoesNotCauseDivisionByZero() {
        parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 1000, crankRevs = 50, crankTime = 1000))

        // Same timestamp received (dTime = 0)
        val result = parser.parse(buildCscPacket(wheelRevs = 102L, wheelTime = 1000, crankRevs = 52, crankTime = 1000))

        assertNotNull(result)
        assertNull(result!!.speedKmh)
        assertNull(result.distanceDeltaMeters)
        assertNull(result.cadenceRpm)
    }

    @Test
    fun testSpeedOutOfBoundsIsFiltered() {
        parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 1000))

        // Very slow speed (< 0.5 km/h): 1 rev in 20 seconds (20480 ticks) -> 2.105m / 20s * 3.6 = 0.378 km/h
        val slowResult = parser.parse(buildCscPacket(wheelRevs = 101L, wheelTime = 1000 + 20480))
        assertNull("Speeds under 0.5 km/h should be rejected", slowResult?.speedKmh)

        // Very high speed (> 150 km/h): 100 revs in 1 second -> 210.5m / 1s * 3.6 = 757 km/h
        parser.reset()
        parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 1000))
        val fastResult = parser.parse(buildCscPacket(wheelRevs = 200L, wheelTime = 2024))
        assertNull("Speeds above 150 km/h should be rejected", fastResult?.speedKmh)
    }

    @Test
    fun testCadenceCoercedTo220Max() {
        parser.parse(buildCscPacket(crankRevs = 10, crankTime = 1000))

        // Impossibly fast crank: 10 revs in 1 second = 600 RPM -> clamped to 220
        val result = parser.parse(buildCscPacket(crankRevs = 20, crankTime = 2024))
        assertEquals(220, result?.cadenceRpm)
    }

    @Test
    fun testResetClearsState() {
        parser.parse(buildCscPacket(wheelRevs = 500L, wheelTime = 1000, crankRevs = 50, crankTime = 1000))
        parser.reset()

        assertNull(parser.lastWheelRevs)
        assertNull(parser.lastWheelTime)
        assertNull(parser.lastCrankRevs)
        assertNull(parser.lastCrankTime)

        // Next sample behaves as initial baseline sample
        val result = parser.parse(buildCscPacket(wheelRevs = 505L, wheelTime = 2024, crankRevs = 52, crankTime = 2024))
        assertNull(result?.speedKmh)
        assertNull(result?.cadenceRpm)
    }

    @Test
    fun testWheelCircumferenceAdjustment() {
        parser.wheelCircumferenceMm = 2000 // 2.0m instead of 2.105m
        parser.parse(buildCscPacket(wheelRevs = 100L, wheelTime = 1000))

        // 5 revs in 1.0s: 5 * 2.0m = 10.0m -> speed = 10.0 * 3.6 = 36.0 km/h
        val result = parser.parse(buildCscPacket(wheelRevs = 105L, wheelTime = 2024))
        assertEquals(10.0, result!!.distanceDeltaMeters!!, 0.001)
        assertEquals(36.0f, result.speedKmh!!, 0.01f)
    }
}
