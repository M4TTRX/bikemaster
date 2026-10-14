package com.velo.app.sensors.parser

/**
 * Parser for Bluetooth SIG Heart Rate Measurement characteristic (0x2A37).
 *
 * Specification: Bluetooth SIG Heart Rate Service (HRS) v1.0.
 * Characteristic UUID: 00002A37-0000-1000-8000-00805f9b34fb
 *
 * Packet structure:
 * - Flags: 1 octet (uint8)
 *   - Bit 0: Heart Rate Value Format (0 = UINT8, 1 = UINT16)
 *   - Bit 1: Sensor Contact Status
 *   - Bit 2: Sensor Contact Support
 *   - Bit 3: Energy Expended Status (1 = UINT16 present)
 *   - Bit 4: RR-Interval (1 = one or more UINT16 values present)
 * - Heart Rate Value:
 *   - 1 octet if Bit 0 == 0 (UINT8)
 *   - 2 octets if Bit 0 == 1 (UINT16, little-endian)
 * - Energy Expended (optional): 2 octets (uint16, little-endian, kJ)
 * - RR-Intervals (optional): 2 octets each (uint16, little-endian, 1/1024 s)
 */
object HrmMeasurementParser {

    data class Result(
        val heartRate: Int,
        val is16Bit: Boolean,
        val sensorContactSupported: Boolean = false,
        val sensorContactDetected: Boolean = false,
        val energyExpendedKj: Int? = null,
        val rrIntervalsMs: List<Int> = emptyList()
    )

    fun parseHeartRate(rawBytes: ByteArray?): Int? {
        return parse(rawBytes)?.heartRate
    }

    fun parse(rawBytes: ByteArray?): Result? {
        if (rawBytes == null || rawBytes.size < 2) return null

        val flags = rawBytes[0].toInt() and 0xFF
        val is16Bit = (flags and 0x01) != 0

        val hrValue: Int
        var offset: Int

        if (is16Bit) {
            if (rawBytes.size < 3) return null
            hrValue = (rawBytes[1].toInt() and 0xFF) or ((rawBytes[2].toInt() and 0xFF) shl 8)
            offset = 3
        } else {
            hrValue = rawBytes[1].toInt() and 0xFF
            offset = 2
        }

        // Sensor contact status
        val contactSupported = (flags and 0x04) != 0
        val contactDetected = contactSupported && ((flags and 0x02) != 0)

        // Energy Expended (Bit 3)
        var energyExpended: Int? = null
        if ((flags and 0x08) != 0) {
            if (rawBytes.size >= offset + 2) {
                energyExpended = (rawBytes[offset].toInt() and 0xFF) or
                        ((rawBytes[offset + 1].toInt() and 0xFF) shl 8)
                offset += 2
            }
        }

        // RR-Intervals (Bit 4)
        val rrIntervals = mutableListOf<Int>()
        if ((flags and 0x10) != 0) {
            while (rawBytes.size >= offset + 2) {
                val rawRr = (rawBytes[offset].toInt() and 0xFF) or
                        ((rawBytes[offset + 1].toInt() and 0xFF) shl 8)
                // RR interval is in 1/1024 seconds; convert to milliseconds
                val rrMs = ((rawRr.toDouble() / 1024.0) * 1000.0).toInt()
                rrIntervals.add(rrMs)
                offset += 2
            }
        }

        return Result(
            heartRate = hrValue,
            is16Bit = is16Bit,
            sensorContactSupported = contactSupported,
            sensorContactDetected = contactDetected,
            energyExpendedKj = energyExpended,
            rrIntervalsMs = rrIntervals
        )
    }
}
