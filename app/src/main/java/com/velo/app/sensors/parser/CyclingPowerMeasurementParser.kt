package com.velo.app.sensors.parser

/**
 * Parser for Bluetooth SIG Cycling Power Measurement characteristic (0x2A63).
 *
 * Specification: Bluetooth SIG Cycling Power Service (CPS) v1.0.
 * Characteristic UUID: 00002A63-0000-1000-8000-00805f9b34fb
 *
 * ## Thread-Safety Model & Owning Context
 * State mutation functions ([parse], [reset]) are `@Synchronized` on this instance monitor,
 * protecting [lastCrankRevs] and [lastCrankTime] from concurrent access between BLE notification callbacks,
 * timeout handlers, and lifecycle resets. State properties are marked `@Volatile` for safe cross-thread reads.
 *
 * Packet structure:
 * - Flags: 2 octets (uint16, little-endian)
 *   - Bit 0 (0x0001): Pedal Power Balance Present (1 octet uint8)
 *   - Bit 1 (0x0002): Pedal Power Balance Reference (0 = unknown, 1 = left)
 *   - Bit 2 (0x0004): Accumulated Torque Present (2 octets uint16)
 *   - Bit 3 (0x0008): Accumulated Torque Source (0 = wheel, 1 = crank)
 *   - Bit 4 (0x0010): Wheel Revolution Data Present (6 octets: uint32 revs + uint16 event time)
 *   - Bit 5 (0x0020): Crank Revolution Data Present (4 octets: uint16 revs + uint16 event time)
 *   - Bit 6..12: Other optional fields
 * - Instantaneous Power: 2 octets (sint16, little-endian) at bytes 2..3
 * - Optional fields at variable offsets:
 *   - Pedal Power Balance (if Bit 0): +1 octet
 *   - Accumulated Torque (if Bit 2): +2 octets
 *   - Wheel Revolution Data (if Bit 4): +6 octets
 *   - Crank Revolution Data (if Bit 5): 4 octets (uint16 cumulative crank revs + uint16 last crank event time in 1/1024 s)
 */
class CyclingPowerMeasurementParser {

    data class CrankData(
        val cumulativeRevolutions: Int, // uint16 (0..65535)
        val lastCrankEventTime: Int     // uint16 (0..65535, 1/1024 s)
    )

    data class RawMeasurement(
        val instantaneousPowerWatts: Int,
        val hasPedalPowerBalance: Boolean,
        val pedalPowerBalancePercent: Float? = null,
        val hasAccumulatedTorque: Boolean,
        val accumulatedTorqueNm: Float? = null,
        val hasWheelRevolutionData: Boolean,
        val hasCrankRevolutionData: Boolean,
        val crank: CrankData? = null
    )

    data class Result(
        val instantaneousPowerWatts: Int,
        val cadenceRpm: Int? = null,
        val crankRevsDelta: Int? = null,
        val crankTimeDelta: Int? = null
    )

    /** Cumulative crank revolutions from previous sample. Guarded by parser monitor (`@Synchronized(this)`). */
    @Volatile
    var lastCrankRevs: Int? = null
        private set

    /** Crank event timestamp in 1/1024s from previous sample. Guarded by parser monitor (`@Synchronized(this)`). */
    @Volatile
    var lastCrankTime: Int? = null
        private set

    @Synchronized
    fun reset() {
        lastCrankRevs = null
        lastCrankTime = null
    }

    private data class CrankComputation(
        val cadenceRpm: Int? = null,
        val crankRevsDelta: Int? = null,
        val crankTimeDelta: Int? = null
    )

    private fun processCrank(crank: CrankData?): CrankComputation {
        if (crank == null) return CrankComputation()
        val prevRevs = lastCrankRevs
        val prevTime = lastCrankTime
        val currRevs = crank.cumulativeRevolutions
        val currTime = crank.lastCrankEventTime
        var cadenceRpm: Int? = null
        var crankRevsDelta: Int? = null
        var crankTimeDelta: Int? = null

        if (prevRevs != null && prevTime != null) {
            val dRevs = calculateCrankRevsDelta(currRevs, prevRevs)
            val dTime = calculateTimeDelta(currTime, prevTime)
            crankRevsDelta = dRevs
            crankTimeDelta = dTime

            if (dTime > 0 && dRevs > 0) {
                val rpm = calculateCadenceRpm(dRevs, dTime)
                if (rpm != null) {
                    cadenceRpm = rpm.coerceIn(0, 220)
                }
            }
        }
        lastCrankRevs = currRevs
        lastCrankTime = currTime
        return CrankComputation(cadenceRpm, crankRevsDelta, crankTimeDelta)
    }

    /**
     * Parses a raw Cycling Power measurement byte packet and updates internal crank state.
     * Computes instantaneous power and cadence handling 16-bit crank and time rollovers.
     */
    @Synchronized
    fun parse(rawBytes: ByteArray?): Result? {
        val raw = parseRaw(rawBytes) ?: return null
        val (cadenceRpm, crankRevsDelta, crankTimeDelta) = processCrank(raw.crank)

        return Result(
            instantaneousPowerWatts = raw.instantaneousPowerWatts,
            cadenceRpm = cadenceRpm,
            crankRevsDelta = crankRevsDelta,
            crankTimeDelta = crankTimeDelta
        )
    }

    companion object {
        /**
         * Unpacks raw packet bytes into [RawMeasurement] according to Bluetooth SIG CPS spec.
         */
        fun parseRaw(rawBytes: ByteArray?): RawMeasurement? {
            if (rawBytes == null || rawBytes.size < 4) return null

            val flags = (rawBytes[0].toInt() and 0xFF) or ((rawBytes[1].toInt() and 0xFF) shl 8)
            val rawPower = (rawBytes[2].toInt() and 0xFF) or (rawBytes[3].toInt() shl 8)
            val watts = rawPower.coerceAtLeast(0)

            val hasBalance = (flags and 0x0001) != 0
            val hasTorque = (flags and 0x0004) != 0
            val hasWheel = (flags and 0x0010) != 0
            val hasCrank = (flags and 0x0020) != 0

            var offset = 4

            var pedalBalancePercent: Float? = null
            if (hasBalance) {
                if (rawBytes.size >= offset + 1) {
                    pedalBalancePercent = (rawBytes[offset].toInt() and 0xFF) * 0.5f
                }
                offset += 1
            }

            var accumulatedTorqueNm: Float? = null
            if (hasTorque) {
                if (rawBytes.size >= offset + 2) {
                    val rawTorque = (rawBytes[offset].toInt() and 0xFF) or
                            ((rawBytes[offset + 1].toInt() and 0xFF) shl 8)
                    accumulatedTorqueNm = rawTorque.toFloat() / 32.0f
                }
                offset += 2
            }

            if (hasWheel) {
                offset += 6
            }

            val crank = if (hasCrank && rawBytes.size >= offset + 4) {
                val crankRevs = (rawBytes[offset].toInt() and 0xFF) or
                        ((rawBytes[offset + 1].toInt() and 0xFF) shl 8)
                val crankTime = (rawBytes[offset + 2].toInt() and 0xFF) or
                        ((rawBytes[offset + 3].toInt() and 0xFF) shl 8)
                CrankData(cumulativeRevolutions = crankRevs, lastCrankEventTime = crankTime)
            } else {
                null
            }

            return RawMeasurement(
                instantaneousPowerWatts = watts,
                hasPedalPowerBalance = hasBalance,
                pedalPowerBalancePercent = pedalBalancePercent,
                hasAccumulatedTorque = hasTorque,
                accumulatedTorqueNm = accumulatedTorqueNm,
                hasWheelRevolutionData = hasWheel,
                hasCrankRevolutionData = hasCrank,
                crank = crank
            )
        }

        /**
         * Computes delta crank revolutions handling 16-bit counter rollover (0xFFFF -> 0x0000).
         */
        fun calculateCrankRevsDelta(current: Int, previous: Int): Int {
            return (current - previous) and 0xFFFF
        }

        /**
         * Computes delta event time (1024Hz fractional units) handling 16-bit timer rollover (0xFFFF -> 0x0000).
         */
        fun calculateTimeDelta(current: Int, previous: Int): Int {
            return (current - previous) and 0xFFFF
        }

        /**
         * Calculates cadence in RPM from delta crank revs and delta time (1/1024s).
         */
        fun calculateCadenceRpm(deltaRevs: Int, deltaTime: Int): Int? {
            if (deltaTime <= 0 || deltaRevs <= 0) return null
            val timeSec = deltaTime.toDouble() / 1024.0
            return ((deltaRevs.toDouble() / timeSec) * 60.0).toInt()
        }
    }
}
