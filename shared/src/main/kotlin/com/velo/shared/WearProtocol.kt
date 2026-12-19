package com.velo.shared

import java.nio.ByteBuffer

/**
 * Canonical ride lifecycle state shared between handheld (:app) and smartwatch (:wear).
 */
enum class RideStatus {
    IDLE,
    RECORDING,
    PAUSED,
    FINISHED
}

/**
 * Wire-level status values accepted by the Wear OS companion, including connection-only states.
 */
enum class WearStatusSignal {
    IDLE,
    RECORDING,
    PAUSED,
    FINISHED,
    CONNECTED,
    NOT_CONNECTED,
    DISCONNECTED;

    companion object {
        fun fromRideStatus(status: RideStatus): WearStatusSignal = when (status) {
            RideStatus.IDLE -> IDLE
            RideStatus.RECORDING -> RECORDING
            RideStatus.PAUSED -> PAUSED
            RideStatus.FINISHED -> FINISHED
        }
    }
}

/**
 * Heart rate training zones shared between handheld (:app) and smartwatch (:wear).
 */
enum class WearHeartRateZone {
    WARMUP,
    AEROBIC,
    CARDIO,
    PEAK;

    companion object {
        const val WARMUP_MAX_BPM = 114
        const val AEROBIC_MAX_BPM = 139
        const val CARDIO_MAX_BPM = 164

        fun fromBpm(bpm: Int): WearHeartRateZone? = when {
            bpm <= 0 -> null
            bpm <= WARMUP_MAX_BPM -> WARMUP
            bpm <= AEROBIC_MAX_BPM -> AEROBIC
            bpm <= CARDIO_MAX_BPM -> CARDIO
            else -> PEAK
        }
    }
}

/**
 * Compact ride telemetry snapshot streamed from handheld (:app) to smartwatch (:wear).
 */
data class WearTelemetry(
    val speedKmh: Float = 0f,
    val distanceMeters: Double = 0.0,
    val elapsedTimeSeconds: Long = 0L,
    val heartRateBpm: Int = 0,
    val isImperial: Boolean = false
)

/**
 * Single source of truth for Google Play Services Wearable Data Layer paths, capability names,
 * and payload codecs shared across :app and :wear.
 */
object WearProtocol {
    const val CAPABILITY_WEAR_APP = "velo_wear_app"
    const val PATH_HEART_RATE = "/velo/heart_rate"
    const val PATH_RIDE_STATUS = "/velo/status"
    const val PATH_STATUS_REQUEST = "/velo/status_request"
    const val PATH_OPEN_COMPANION = "/velo/open_companion"
    const val PATH_TELEMETRY = "/velo/telemetry"

    const val HEART_RATE_BYTE_SIZE = 4
    const val MIN_HEART_RATE_BPM = 25
    const val MAX_HEART_RATE_BPM = 250
    const val COMMAND_FLAG_BYTE: Byte = 1

    const val TELEMETRY_FORMAT_VERSION: Byte = 1
    const val TELEMETRY_BYTE_SIZE = 26
    private const val FLAG_IMPERIAL: Byte = 1

    fun encodeHeartRate(bpm: Int): ByteArray {
        require(bpm in MIN_HEART_RATE_BPM..MAX_HEART_RATE_BPM) {
            "Heart rate $bpm bpm out of valid range [$MIN_HEART_RATE_BPM..$MAX_HEART_RATE_BPM]"
        }
        return ByteBuffer.allocate(HEART_RATE_BYTE_SIZE).putInt(bpm).array()
    }

    fun decodeHeartRate(data: ByteArray?): Int? {
        if (data == null || data.size != HEART_RATE_BYTE_SIZE) return null
        val bpm = ByteBuffer.wrap(data).int
        return bpm.takeIf { it in MIN_HEART_RATE_BPM..MAX_HEART_RATE_BPM }
    }

    fun encodeTelemetry(telemetry: WearTelemetry): ByteArray {
        val speed = if (telemetry.speedKmh.isFinite() && telemetry.speedKmh >= 0f) telemetry.speedKmh else 0f
        val distance = if (telemetry.distanceMeters.isFinite() && telemetry.distanceMeters >= 0.0) {
            telemetry.distanceMeters
        } else {
            0.0
        }
        val elapsed = telemetry.elapsedTimeSeconds.coerceAtLeast(0L)
        val heartRate = telemetry.heartRateBpm.coerceAtLeast(0)
        val flags: Byte = if (telemetry.isImperial) FLAG_IMPERIAL else 0
        return ByteBuffer.allocate(TELEMETRY_BYTE_SIZE)
            .put(TELEMETRY_FORMAT_VERSION)
            .putFloat(speed)
            .putDouble(distance)
            .putLong(elapsed)
            .putInt(heartRate)
            .put(flags)
            .array()
    }

    fun decodeTelemetry(data: ByteArray?): WearTelemetry? =
        data?.takeIf { it.size == TELEMETRY_BYTE_SIZE }?.let { bytes ->
            val buffer = ByteBuffer.wrap(bytes)
            val version = buffer.get()
            val speedKmh = buffer.float
            val distanceMeters = buffer.double
            val elapsedTimeSeconds = buffer.long
            val heartRateBpm = buffer.int
            val flags = buffer.get()
            val isValid = version == TELEMETRY_FORMAT_VERSION &&
                speedKmh.isFinite() && speedKmh >= 0f &&
                distanceMeters.isFinite() && distanceMeters >= 0.0 &&
                elapsedTimeSeconds >= 0L && heartRateBpm >= 0
            if (isValid) {
                WearTelemetry(
                    speedKmh = speedKmh,
                    distanceMeters = distanceMeters,
                    elapsedTimeSeconds = elapsedTimeSeconds,
                    heartRateBpm = heartRateBpm,
                    isImperial = (flags.toInt() and FLAG_IMPERIAL.toInt()) != 0
                )
            } else {
                null
            }
        }

    fun encodeRideStatus(status: RideStatus): ByteArray =
        status.name.toByteArray(Charsets.UTF_8)

    fun decodeRideStatus(data: ByteArray?): RideStatus? {
        if (data == null || data.isEmpty()) return null
        val trimmed = String(data, Charsets.UTF_8).trim()
        return RideStatus.entries.find { it.name.equals(trimmed, ignoreCase = true) }
    }

    fun parseWearStatusSignal(raw: String?): WearStatusSignal? {
        if (raw.isNullOrBlank()) return WearStatusSignal.NOT_CONNECTED
        val trimmed = raw.trim()
        return WearStatusSignal.entries.find { it.name.equals(trimmed, ignoreCase = true) }
    }
}
