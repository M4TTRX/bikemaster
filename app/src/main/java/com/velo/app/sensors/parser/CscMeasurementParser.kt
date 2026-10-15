package com.velo.app.sensors.parser

import com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM

/**
 * Parser for Bluetooth SIG Cycling Speed and Cadence (CSC) Measurement characteristic (0x2A5B).
 *
 * Specification: Bluetooth SIG CSC Profile (CSCP) v1.0 / CSC Service (CSCS) v1.0.
 * Characteristic UUID: 00002A5B-0000-1000-8000-00805f9b34fb
 *
 * ## Thread-Safety Model & Owning Context
 * State mutation functions ([parse], [reset], [clearWheelState], [clearCrankState]) are `@Synchronized`
 * on this instance monitor, protecting [lastWheelRevs], [lastWheelTime], [lastCrankRevs], and [lastCrankTime]
 * from concurrent access between BLE callback threads, timeout handlers, and lifecycle resets.
 * [wheelCircumferenceMm] and state properties are `@Volatile` for immediate cross-thread visibility.
 *
 * Packet structure:
 * - Flags: 1 octet (uint8)
 *   - Bit 0: Wheel Revolution Data Present (1 = true, 0 = false)
 *   - Bit 1: Crank Revolution Data Present (1 = true, 0 = false)
 * - If Wheel Revolution Data Present:
 *   - Cumulative Wheel Revolutions: 4 octets (uint32, little-endian)
 *   - Last Wheel Event Time: 2 octets (uint16, little-endian, unit: 1/1024 s)
 * - If Crank Revolution Data Present:
 *   - Cumulative Crank Revolutions: 2 octets (uint16, little-endian)
 *   - Last Crank Event Time: 2 octets (uint16, little-endian, unit: 1/1024 s)
 */
class CscMeasurementParser(
    @Volatile var wheelCircumferenceMm: Int = DEFAULT_WHEEL_CIRCUMFERENCE_MM
) {
    data class WheelData(
        val cumulativeRevolutions: Long, // uint32 (0..4294967295)
        val lastWheelEventTime: Int     // uint16 (0..65535, 1/1024 s)
    )

    data class CrankData(
        val cumulativeRevolutions: Int, // uint16 (0..65535)
        val lastCrankEventTime: Int     // uint16 (0..65535, 1/1024 s)
    )

    data class RawMeasurement(
        val hasWheel: Boolean,
        val hasCrank: Boolean,
        val wheel: WheelData?,
        val crank: CrankData?
    )

    data class Result(
        val hasWheel: Boolean,
        val hasCrank: Boolean,
        val speedKmh: Float? = null,
        val distanceDeltaMeters: Double? = null,
        val cadenceRpm: Int? = null,
        val wheelRevsDelta: Long? = null,
        val wheelTimeDelta: Int? = null,
        val crankRevsDelta: Int? = null,
        val crankTimeDelta: Int? = null
    )

    /** Cumulative wheel revolutions from previous sample. Guarded by parser monitor (`@Synchronized(this)`). */
    @Volatile
    var lastWheelRevs: Long? = null
        private set

    /** Wheel event timestamp in 1/1024s from previous sample. Guarded by parser monitor (`@Synchronized(this)`). */
    @Volatile
    var lastWheelTime: Int? = null
        private set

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
        lastWheelRevs = null
        lastWheelTime = null
        lastCrankRevs = null
        lastCrankTime = null
    }

    @Synchronized
    fun clearWheelState() {
        lastWheelRevs = null
        lastWheelTime = null
    }

    @Synchronized
    fun clearCrankState() {
        lastCrankRevs = null
        lastCrankTime = null
    }

    private data class WheelComputation(
        val speedKmh: Float? = null,
        val distanceDeltaMeters: Double? = null,
        val wheelRevsDelta: Long? = null,
        val wheelTimeDelta: Int? = null
    )

    private data class CrankComputation(
        val cadenceRpm: Int? = null,
        val crankRevsDelta: Int? = null,
        val crankTimeDelta: Int? = null
    )

    private fun processWheel(wheel: WheelData?): WheelComputation {
        if (wheel == null) return WheelComputation()
        val prevRevs = lastWheelRevs
        val prevTime = lastWheelTime
        val currRevs = wheel.cumulativeRevolutions
        val currTime = wheel.lastWheelEventTime
        var speedKmh: Float? = null
        var distanceDeltaM: Double? = null
        var wheelRevsDelta: Long? = null
        var wheelTimeDelta: Int? = null

        if (prevRevs != null && prevTime != null) {
            val dRevs = calculateWheelRevsDelta(currRevs, prevRevs)
            val dTime = calculateTimeDelta(currTime, prevTime)
            wheelRevsDelta = dRevs
            wheelTimeDelta = dTime

            if (dTime > 0 && dRevs > 0) {
                val dist = calculateDistanceMeters(dRevs, wheelCircumferenceMm)
                val speed = calculateSpeedKmh(dRevs, dTime, wheelCircumferenceMm)
                if (speed in 0.5f..150f) {
                    speedKmh = speed
                    distanceDeltaM = dist
                }
            }
        }
        lastWheelRevs = currRevs
        lastWheelTime = currTime
        return WheelComputation(speedKmh, distanceDeltaM, wheelRevsDelta, wheelTimeDelta)
    }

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
     * Parses a raw CSC measurement byte packet and updates internal tracking state.
     * Computes speed, distance delta, and cadence handling 32-bit wheel and 16-bit crank/time rollovers.
     */
    @Synchronized
    fun parse(rawBytes: ByteArray?): Result? {
        val raw = parseRaw(rawBytes) ?: return null
        val wheel = processWheel(raw.wheel)
        val crank = processCrank(raw.crank)

        return Result(
            hasWheel = raw.hasWheel,
            hasCrank = raw.hasCrank,
            speedKmh = wheel.speedKmh,
            distanceDeltaMeters = wheel.distanceDeltaMeters,
            cadenceRpm = crank.cadenceRpm,
            wheelRevsDelta = wheel.wheelRevsDelta,
            wheelTimeDelta = wheel.wheelTimeDelta,
            crankRevsDelta = crank.crankRevsDelta,
            crankTimeDelta = crank.crankTimeDelta
        )
    }

    companion object {
        /**
         * Unpacks raw packet bytes into [RawMeasurement] according to Bluetooth SIG CSC spec.
         */
        fun parseRaw(rawBytes: ByteArray?): RawMeasurement? {
            if (rawBytes == null || rawBytes.isEmpty()) return null

            val flags = rawBytes[0].toInt() and 0xFF
            val hasWheel = (flags and 0x01) != 0
            val hasCrank = (flags and 0x02) != 0

            var offset = 1

            val wheel = if (hasWheel && rawBytes.size >= offset + 6) {
                val wheelRevs = (rawBytes[offset].toLong() and 0xFF) or
                        ((rawBytes[offset + 1].toLong() and 0xFF) shl 8) or
                        ((rawBytes[offset + 2].toLong() and 0xFF) shl 16) or
                        ((rawBytes[offset + 3].toLong() and 0xFF) shl 24)
                val wheelTime = (rawBytes[offset + 4].toInt() and 0xFF) or
                        ((rawBytes[offset + 5].toInt() and 0xFF) shl 8)
                offset += 6
                WheelData(cumulativeRevolutions = wheelRevs, lastWheelEventTime = wheelTime)
            } else {
                if (hasWheel) offset += 6
                null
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
                hasWheel = hasWheel,
                hasCrank = hasCrank,
                wheel = wheel,
                crank = crank
            )
        }

        /**
         * Computes delta wheel revolutions handling 32-bit counter rollover (0xFFFFFFFF -> 0x00000000).
         */
        fun calculateWheelRevsDelta(current: Long, previous: Long): Long {
            return (current - previous) and 0xFFFFFFFFL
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
         * Calculates distance traveled in meters based on wheel revolution count and circumference in mm.
         */
        fun calculateDistanceMeters(deltaRevs: Long, wheelCircumferenceMm: Int): Double {
            return deltaRevs.toDouble() * (wheelCircumferenceMm.toDouble() / 1000.0)
        }

        /**
         * Calculates speed in km/h from delta wheel revs, delta time (1/1024s), and wheel circumference in mm.
         */
        fun calculateSpeedKmh(deltaRevs: Long, deltaTime: Int, wheelCircumferenceMm: Int): Float {
            if (deltaTime <= 0 || deltaRevs <= 0) return 0.0f
            val timeSec = deltaTime.toDouble() / 1024.0
            val distMeters = calculateDistanceMeters(deltaRevs, wheelCircumferenceMm)
            val speedMps = distMeters / timeSec
            return (speedMps * 3.6).toFloat()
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
