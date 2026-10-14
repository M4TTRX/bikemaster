package com.velo.app.sensors.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HrmMeasurementParserTest {

    @Test
    fun testParseNullOrEmptyReturnsNull() {
        assertNull(HrmMeasurementParser.parse(null))
        assertNull(HrmMeasurementParser.parse(byteArrayOf()))
        assertNull(HrmMeasurementParser.parseHeartRate(null))
        assertNull(HrmMeasurementParser.parseHeartRate(byteArrayOf()))
    }

    @Test
    fun testParseSingleByteReturnsNull() {
        // Only flags, no HR payload
        assertNull(HrmMeasurementParser.parse(byteArrayOf(0x00)))
        assertNull(HrmMeasurementParser.parseHeartRate(byteArrayOf(0x00)))
    }

    // --- 8-bit Format Tests (flag bit 0 = 0) ---

    @Test
    fun test8BitHeartRateFormatTypicalValues() {
        // Flag 0x00: 8-bit format, no contact, no energy, no RR
        val packet60 = byteArrayOf(0x00, 60.toByte())
        val result60 = HrmMeasurementParser.parse(packet60)
        assertNotNull(result60)
        assertEquals(60, result60!!.heartRate)
        assertFalse(result60.is16Bit)
        assertEquals(60, HrmMeasurementParser.parseHeartRate(packet60))

        val packet145 = byteArrayOf(0x00, 145.toByte())
        val result145 = HrmMeasurementParser.parse(packet145)
        assertEquals(145, result145?.heartRate)

        val packet200 = byteArrayOf(0x00, 200.toByte())
        val result200 = HrmMeasurementParser.parse(packet200)
        assertEquals(200, result200?.heartRate)
    }

    @Test
    fun test8BitHeartRateFormatMaxUnsignedByte255() {
        // 255 bpm (0xFF)
        val packet = byteArrayOf(0x00, 0xFF.toByte())
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertEquals(255, result!!.heartRate)
        assertFalse(result.is16Bit)
    }

    // --- 16-bit Format Tests (flag bit 0 = 1) ---

    @Test
    fun test16BitHeartRateFormatTypicalValues() {
        // Flag 0x01: 16-bit format (little-endian uint16)
        // 150 bpm = 0x0096 -> byte 1 = 0x96, byte 2 = 0x00
        val packet150 = byteArrayOf(0x01, 0x96.toByte(), 0x00)
        val result150 = HrmMeasurementParser.parse(packet150)
        assertNotNull(result150)
        assertEquals(150, result150!!.heartRate)
        assertTrue(result150.is16Bit)
        assertEquals(150, HrmMeasurementParser.parseHeartRate(packet150))

        // High heart rate: 300 bpm = 0x012C -> byte 1 = 0x2C (44), byte 2 = 0x01
        val packet300 = byteArrayOf(0x01, 0x2C.toByte(), 0x01)
        val result300 = HrmMeasurementParser.parse(packet300)
        assertNotNull(result300)
        assertEquals(300, result300!!.heartRate)
        assertTrue(result300.is16Bit)
    }

    @Test
    fun test16BitFormatTruncatedReturnsNull() {
        // Flag says 16-bit (bit 0 = 1), but only 2 bytes provided (missing high byte of HR)
        val truncated = byteArrayOf(0x01, 0x50)
        assertNull(HrmMeasurementParser.parse(truncated))
        assertNull(HrmMeasurementParser.parseHeartRate(truncated))
    }

    // --- Sensor Contact Status Tests ---

    @Test
    fun testSensorContactNotSupported() {
        // Bit 2 = 0: not supported
        val packet = byteArrayOf(0x00, 75.toByte())
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertFalse(result!!.sensorContactSupported)
        assertFalse(result.sensorContactDetected)
    }

    @Test
    fun testSensorContactSupportedAndDetected() {
        // Bit 2 = 1 (supported: 0x04), Bit 1 = 1 (detected: 0x02) -> Flags = 0x06
        val packet = byteArrayOf(0x06, 80.toByte())
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertTrue(result!!.sensorContactSupported)
        assertTrue(result.sensorContactDetected)
    }

    @Test
    fun testSensorContactSupportedButNotDetected() {
        // Bit 2 = 1 (supported: 0x04), Bit 1 = 0 (not detected) -> Flags = 0x04
        val packet = byteArrayOf(0x04, 80.toByte())
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertTrue(result!!.sensorContactSupported)
        assertFalse(result.sensorContactDetected)
    }

    // --- Energy Expended Tests (flag bit 3 = 1) ---

    @Test
    fun testEnergyExpendedIn8BitFormat() {
        // Flags: Bit 3 = 1 (0x08), 8-bit HR = 130 bpm, Energy = 500 kJ (0x01F4)
        val packet = byteArrayOf(0x08, 130.toByte(), 0xF4.toByte(), 0x01)
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertEquals(130, result!!.heartRate)
        assertEquals(500, result.energyExpendedKj)
    }

    @Test
    fun testEnergyExpendedIn16BitFormat() {
        // Flags: Bit 0 = 1 (16-bit HR), Bit 3 = 1 (Energy: 0x08) -> Flags = 0x09
        // HR = 160 (0x00A0), Energy = 1200 kJ (0x04B0)
        val packet = byteArrayOf(0x09, 0xA0.toByte(), 0x00, 0xB0.toByte(), 0x04)
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertEquals(160, result!!.heartRate)
        assertEquals(1200, result.energyExpendedKj)
    }

    // --- RR-Intervals Tests (flag bit 4 = 1) ---

    @Test
    fun testRrIntervalsParsedCorrectly() {
        // Flags: Bit 4 = 1 (0x10), 8-bit HR = 60 bpm
        // RR interval 1 = 1024 ticks (1000 ms = 1.0s) -> 0x0400
        val packet = byteArrayOf(0x10, 60.toByte(), 0x00, 0x04)
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertEquals(60, result!!.heartRate)
        assertEquals(1, result.rrIntervalsMs.size)
        assertEquals(1000, result.rrIntervalsMs[0])
    }

    @Test
    fun testMultipleRrIntervalsWithEnergyExpendedAnd16BitHr() {
        // Flags: 16-bit HR (0x01) + Contact (0x06) + Energy (0x08) + RR (0x10) = 0x1F
        // HR: 70 bpm (0x0046) -> 2 bytes
        // Energy: 250 kJ (0x00FA) -> 2 bytes
        // RR1: 1024 (1000ms) -> 2 bytes (0x00, 0x04)
        // RR2: 922 (900ms) -> 2 bytes (0x9A, 0x03)
        val packet = byteArrayOf(
            0x1F,
            0x46, 0x00, // HR: 70
            0xFA.toByte(), 0x00, // Energy: 250 kJ
            0x00, 0x04, // RR1: 1024 / 1024 * 1000 = 1000ms
            0x9A.toByte(), 0x03  // RR2: 922 / 1024 * 1000 = 900ms
        )
        val result = HrmMeasurementParser.parse(packet)
        assertNotNull(result)
        assertEquals(70, result!!.heartRate)
        assertTrue(result.is16Bit)
        assertTrue(result.sensorContactSupported)
        assertTrue(result.sensorContactDetected)
        assertEquals(250, result.energyExpendedKj)
        assertEquals(2, result.rrIntervalsMs.size)
        assertEquals(1000, result.rrIntervalsMs[0])
        assertEquals(900, result.rrIntervalsMs[1])
    }
}
