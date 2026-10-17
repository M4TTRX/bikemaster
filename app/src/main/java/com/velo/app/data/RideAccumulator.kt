package com.velo.app.data

import com.velo.app.model.RideStatus
import com.velo.app.model.WheelSample
import kotlin.math.max

/**
 * Pure, unit-testable accumulator that consumes sensor and GPS telemetry events
 * and maintains ride distance, current speed, max speed, average speed, elevation gain, and elapsed time.
 *
 * ## Thread-Safety Model & Owning Context
 * Every mutable metric field in this class is owned and protected by the instance monitor (`@Synchronized(this)`).
 * All mutation functions ([setRideStatus], [onWheelSample], [onSpeedUpdate], [onGpsUpdate], [onPowerSample],
 * [onTimerTick], [onAltitudeSample], [reset]) are `@Synchronized`, guaranteeing atomic updates, full memory
 * visibility across threads, and serialized accumulation without lost updates or race conditions.
 *
 * Individual metric properties are marked `@Volatile` for safe single-field concurrent reads.
 * For atomic, multi-field, self-consistent reads across metrics without torn state, callers should
 * obtain a point-in-time [Snapshot] via [snapshot].
 */
class RideAccumulator {

    /**
     * Point-in-time, immutable snapshot of all accumulator metrics captured atomically
     * under the accumulator's synchronization lock.
     */
    data class Snapshot(
        val rideStatus: RideStatus,
        val distanceMeters: Double,
        val currentSpeedKmh: Float,
        val maxSpeedKmh: Float,
        val avgSpeedKmh: Float,
        val currentPowerWatts: Int,
        val maxPowerWatts: Int,
        val avgPowerWatts: Int,
        val elevationGainMeters: Float,
        val smoothedAltitudeMeters: Double?,
        val energyJoules: Long,
        val elapsedTimeSeconds: Long,
        val latitude: Double? = null,
        val longitude: Double? = null,
        val bearingDegrees: Float = 0.0f,
        val hrZoneSeconds: Map<com.velo.app.model.HeartRateZone, Long> = emptyMap(),
        val activeHrZoneSeconds: Long = 0L
    )

    data class GpsLocation(
        val latitude: Double,
        val longitude: Double,
        val bearingDegrees: Float = 0.0f
    )

    /** Current ride state. Guarded by accumulator monitor (`@Synchronized(this)`), `@Volatile` for reads. */
    @Volatile
    var rideStatus: RideStatus = RideStatus.IDLE
        private set

    /** Total accumulated ride distance in meters. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var distanceMeters: Double = 0.0
        private set

    /** Current instantaneous speed in km/h. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var currentSpeedKmh: Float = 0.0f
        private set

    /** Maximum recorded speed in km/h during RECORDING. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var maxSpeedKmh: Float = 0.0f
        private set

    /**
     * Average speed in km/h computed over non-paused elapsed time.
     * Guarded by accumulator monitor (`@Synchronized(this)`).
     */
    @Volatile
    var avgSpeedKmh: Float = 0.0f
        private set

    /** Instantaneous power in watts. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var currentPowerWatts: Int = 0
        private set

    /** Peak power in watts during RECORDING. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var maxPowerWatts: Int = 0
        private set

    /**
     * Average power in watts integrated over non-paused elapsed time.
     * Guarded by accumulator monitor (`@Synchronized(this)`).
     */
    @Volatile
    var avgPowerWatts: Int = 0
        private set

    /** Total cumulative elevation gain in meters. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var elevationGainMeters: Float = 0.0f
        private set

    /** Exponential moving average of altitude in meters. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var smoothedAltitudeMeters: Double? = null
        private set

    /** Cumulative energy in Joules (watt-seconds). Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var energyJoules: Long = 0L
        private set

    /** Elapsed active recording time in seconds. Guarded by accumulator monitor (`@Synchronized(this)`). */
    @Volatile
    var elapsedTimeSeconds: Long = 0L
        private set

    /** Lowest altitude in current elevation cycle. Guarded by accumulator monitor (`@Synchronized(this)`). */
    private var altitudeValleyMeters: Double? = null

    /** Highest altitude in current elevation cycle. Guarded by accumulator monitor (`@Synchronized(this)`). */
    private var altitudePeakMeters: Double? = null

    /** Whether an active elevation climb is recognized. Guarded by accumulator monitor (`@Synchronized(this)`). */
    private var isClimbing: Boolean = false

    /** Warm-up sample buffer for initial altitude averaging. Guarded by accumulator monitor (`@Synchronized(this)`). */
    private val altitudeInitBuffer = mutableListOf<Double>()

    @Volatile
    var currentHeartRateBpm: Int = 0
        private set

    @Volatile
    var latitude: Double? = null
        private set

    @Volatile
    var longitude: Double? = null
        private set

    @Volatile
    var bearingDegrees: Float = 0.0f
        private set

    private val hrZoneSecondsMap = mutableMapOf<com.velo.app.model.HeartRateZone, Long>()

    val hrZoneSeconds: Map<com.velo.app.model.HeartRateZone, Long>
        @Synchronized get() = hrZoneSecondsMap.toMap()

    val activeHrZoneSeconds: Long
        @Synchronized get() {
            val zone = com.velo.app.model.HeartRateZone.fromBpm(currentHeartRateBpm) ?: return 0L
            return hrZoneSecondsMap.getOrDefault(zone, 0L)
        }

    companion object {
        const val ALTITUDE_SMOOTHING_ALPHA = 0.04
        const val ELEVATION_HYSTERESIS_METERS = 4.5
        const val MAX_VERTICAL_ACCURACY_METERS = 25.0f
        const val ALTITUDE_INIT_SAMPLE_COUNT = 5
    }

    /**
     * Captures an atomic, self-consistent snapshot of all accumulator metrics
     * under the accumulator monitor lock.
     */
    @Synchronized
    fun snapshot(): Snapshot = Snapshot(
        rideStatus = rideStatus,
        distanceMeters = distanceMeters,
        currentSpeedKmh = currentSpeedKmh,
        maxSpeedKmh = maxSpeedKmh,
        avgSpeedKmh = avgSpeedKmh,
        currentPowerWatts = currentPowerWatts,
        maxPowerWatts = maxPowerWatts,
        avgPowerWatts = avgPowerWatts,
        elevationGainMeters = elevationGainMeters,
        smoothedAltitudeMeters = smoothedAltitudeMeters,
        energyJoules = energyJoules,
        elapsedTimeSeconds = elapsedTimeSeconds,
        latitude = latitude,
        longitude = longitude,
        bearingDegrees = bearingDegrees,
        hrZoneSeconds = hrZoneSecondsMap.toMap(),
        activeHrZoneSeconds = activeHrZoneSeconds
    )

    @Synchronized
    fun onHeartRateSample(bpm: Int) {
        currentHeartRateBpm = max(0, bpm)
    }

    @Synchronized
    fun setRideStatus(status: RideStatus) {
        this.rideStatus = status
    }

    /**
     * Consumes a wheel sensor event sample.
     * Distance and max speed only accumulate when [isRecording] is true.
     * Only positive distance deltas add to [distanceMeters].
     * A speed-only change (distanceDeltaM <= 0.0) updates speed without altering distance.
     */
    @Synchronized
    fun onWheelSample(sample: WheelSample, isRecording: Boolean = (rideStatus == RideStatus.RECORDING)) {
        if (!isRecording) return

        if (sample.distanceDeltaM > 0.0) {
            distanceMeters += sample.distanceDeltaM
        }
        val safeSpeed = max(0.0f, sample.speedKmh)
        currentSpeedKmh = safeSpeed
        if (safeSpeed > maxSpeedKmh) {
            maxSpeedKmh = safeSpeed
        }
        avgSpeedKmh = calculateAverageSpeed(distanceMeters, elapsedTimeSeconds)
    }

    /**
     * Updates current and max speed without altering distance (e.g. speed timeout or idle display).
     */
    @Synchronized
    fun onSpeedUpdate(speedKmh: Float, isRecording: Boolean = (rideStatus == RideStatus.RECORDING)) {
        if (!isRecording) return

        val safeSpeed = max(0.0f, speedKmh)
        currentSpeedKmh = safeSpeed
        if (safeSpeed > maxSpeedKmh) {
            maxSpeedKmh = safeSpeed
        }
    }

    /**
     * Consumes GPS distance delta and speed when speed sensor is not used.
     */
    @Synchronized
    fun onGpsUpdate(
        distanceDeltaM: Double = 0.0,
        speedKmh: Float = 0.0f,
        isRecording: Boolean = (rideStatus == RideStatus.RECORDING),
        location: GpsLocation? = null
    ) {
        if (location != null) {
            this.latitude = location.latitude
            this.longitude = location.longitude
            this.bearingDegrees = location.bearingDegrees
        }

        if (!isRecording) return

        if (distanceDeltaM > 0.0) {
            distanceMeters += distanceDeltaM
        }
        val safeSpeed = max(0.0f, speedKmh)
        currentSpeedKmh = safeSpeed
        if (safeSpeed > maxSpeedKmh) {
            maxSpeedKmh = safeSpeed
        }
        avgSpeedKmh = calculateAverageSpeed(distanceMeters, elapsedTimeSeconds)
    }

    /**
     * Consumes an instantaneous power sample (in watts).
     * Current power is always updated.
     * Max power only updates when [isRecording] is true.
     * Energy and average power are integrated over time in [onTimerTick] rather than
     * on every sample emission, preventing notification rate skew.
     */
    @Synchronized
    fun onPowerSample(watts: Int, isRecording: Boolean = (rideStatus == RideStatus.RECORDING)) {
        val safeWatts = max(0, watts)
        currentPowerWatts = safeWatts
        if (isRecording && safeWatts > maxPowerWatts) {
            maxPowerWatts = safeWatts
        }
    }

    /**
     * Advances the recording clock by 1 second and recalculates average speed and average power.
     * Integrates power (currentPowerWatts × 1s = joules) into [energyJoules].
     * Zeroes (coasting) are included in the average power calculation following cycling industry standards.
     * Only increments when [isRecording] is true.
     */
    @Synchronized
    fun onTimerTick(isRecording: Boolean = (rideStatus == RideStatus.RECORDING)) {
        if (!isRecording) return

        elapsedTimeSeconds++
        energyJoules += currentPowerWatts
        if (currentPowerWatts > maxPowerWatts) {
            maxPowerWatts = currentPowerWatts
        }
        avgSpeedKmh = calculateAverageSpeed(distanceMeters, elapsedTimeSeconds)
        avgPowerWatts = if (elapsedTimeSeconds > 0) {
            (energyJoules / elapsedTimeSeconds).toInt()
        } else {
            0
        }

        val zone = com.velo.app.model.HeartRateZone.fromBpm(currentHeartRateBpm)
        if (zone != null) {
            val current = hrZoneSecondsMap.getOrDefault(zone, 0L)
            hrZoneSecondsMap[zone] = current + 1L
        }
    }

    /**
     * Consumes an altitude sample in meters (from GPS or barometer) with optional vertical accuracy.
     * Poor fixes (vertical accuracy > [MAX_VERTICAL_ACCURACY_METERS], NaN, or negative) are discarded.
     * Non-finite altitudes (NaN, Infinite) are discarded.
     * Samples are smoothed using an exponential moving average (EMA) to attenuate high-frequency GPS altitude jitter.
     * Elevation gain is accumulated using hysteresis: only when smoothed altitude rises >= [ELEVATION_HYSTERESIS_METERS]
     * above the last low point (valley) is a climb recognized. Subsequent gains in the climb are accumulated.
     * If smoothed altitude drops by [ELEVATION_HYSTERESIS_METERS] below the peak, the climb ends and a new valley is tracked.
     */
    @Synchronized
    fun onAltitudeSample(
        altitudeMeters: Double,
        verticalAccuracyMeters: Float? = null,
        isRecording: Boolean = (rideStatus == RideStatus.RECORDING)
    ) {
        if (!isRecording) return
        if (altitudeMeters.isNaN() || altitudeMeters.isInfinite()) return

        if (verticalAccuracyMeters != null) {
            if (verticalAccuracyMeters.isNaN() || verticalAccuracyMeters < 0.0f || verticalAccuracyMeters > MAX_VERTICAL_ACCURACY_METERS) {
                return
            }
        }

        if (altitudeInitBuffer.size < ALTITUDE_INIT_SAMPLE_COUNT) {
            altitudeInitBuffer.add(altitudeMeters)
            val currentAvg = altitudeInitBuffer.average()
            smoothedAltitudeMeters = currentAvg
            if (altitudeInitBuffer.size == ALTITUDE_INIT_SAMPLE_COUNT) {
                altitudeValleyMeters = currentAvg
                altitudePeakMeters = currentAvg
            }
            return
        }

        val currentSmoothed = smoothedAltitudeMeters ?: altitudeMeters
        val newSmoothed = ALTITUDE_SMOOTHING_ALPHA * altitudeMeters + (1.0 - ALTITUDE_SMOOTHING_ALPHA) * currentSmoothed
        smoothedAltitudeMeters = newSmoothed

        val valley = altitudeValleyMeters ?: newSmoothed
        val peak = altitudePeakMeters ?: newSmoothed

        if (!isClimbing) {
            if (newSmoothed < valley) {
                altitudeValleyMeters = newSmoothed
            } else if (newSmoothed >= valley + ELEVATION_HYSTERESIS_METERS) {
                isClimbing = true
                val climbDelta = (newSmoothed - valley).toFloat()
                elevationGainMeters += climbDelta
                altitudePeakMeters = newSmoothed
            }
        } else {
            if (newSmoothed > peak) {
                val climbDelta = (newSmoothed - peak).toFloat()
                elevationGainMeters += climbDelta
                altitudePeakMeters = newSmoothed
            } else if (newSmoothed <= peak - ELEVATION_HYSTERESIS_METERS) {
                isClimbing = false
                altitudeValleyMeters = newSmoothed
            }
        }
    }

    @Synchronized
    fun reset() {
        distanceMeters = 0.0
        currentSpeedKmh = 0.0f
        maxSpeedKmh = 0.0f
        avgSpeedKmh = 0.0f
        currentPowerWatts = 0
        maxPowerWatts = 0
        avgPowerWatts = 0
        energyJoules = 0L
        elapsedTimeSeconds = 0L
        elevationGainMeters = 0.0f
        smoothedAltitudeMeters = null
        altitudeValleyMeters = null
        altitudePeakMeters = null
        isClimbing = false
        altitudeInitBuffer.clear()
        hrZoneSecondsMap.clear()
        currentHeartRateBpm = 0
        latitude = null
        longitude = null
        bearingDegrees = 0.0f
        rideStatus = RideStatus.IDLE
    }
}

private const val KMH_CONVERSION_FACTOR = 3.6

private fun calculateAverageSpeed(distanceMeters: Double, elapsedTimeSeconds: Long): Float {
    return if (elapsedTimeSeconds > 0) {
        ((distanceMeters / elapsedTimeSeconds) * KMH_CONVERSION_FACTOR).toFloat()
    } else {
        0.0f
    }
}
