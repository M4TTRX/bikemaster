package com.velo.app.data

import com.velo.app.model.RideStatus
import com.velo.app.model.WheelSample
import kotlin.math.max

/**
 * Pure, unit-testable accumulator that consumes sensor and GPS telemetry events
 * and maintains ride distance, current speed, max speed, average speed, and elapsed time.
 */
class RideAccumulator {

    @Volatile
    var rideStatus: RideStatus = RideStatus.IDLE
        private set

    @Volatile
    var distanceMeters: Double = 0.0
        private set

    @Volatile
    var currentSpeedKmh: Float = 0.0f
        private set

    @Volatile
    var maxSpeedKmh: Float = 0.0f
        private set

    @Volatile
    var avgSpeedKmh: Float = 0.0f
        private set

    @Volatile
    var currentPowerWatts: Int = 0
        private set

    @Volatile
    var maxPowerWatts: Int = 0
        private set

    @Volatile
    var avgPowerWatts: Int = 0
        private set

    @Volatile
    var elevationGainMeters: Float = 0.0f
        private set

    @Volatile
    var smoothedAltitudeMeters: Double? = null
        private set

    @Volatile
    var energyJoules: Long = 0L
        private set

    @Volatile
    var elapsedTimeSeconds: Long = 0L
        private set

    private var altitudeValleyMeters: Double? = null
    private var altitudePeakMeters: Double? = null
    private var isClimbing: Boolean = false
    private val altitudeInitBuffer = mutableListOf<Double>()

    companion object {
        const val ALTITUDE_SMOOTHING_ALPHA = 0.04
        const val ELEVATION_HYSTERESIS_METERS = 4.5
        const val MAX_VERTICAL_ACCURACY_METERS = 25.0f
        const val ALTITUDE_INIT_SAMPLE_COUNT = 5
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
        updateAvgSpeed()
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
    fun onGpsUpdate(distanceDeltaM: Double, speedKmh: Float, isRecording: Boolean = (rideStatus == RideStatus.RECORDING)) {
        if (!isRecording) return

        if (distanceDeltaM > 0.0) {
            distanceMeters += distanceDeltaM
        }
        val safeSpeed = max(0.0f, speedKmh)
        currentSpeedKmh = safeSpeed
        if (safeSpeed > maxSpeedKmh) {
            maxSpeedKmh = safeSpeed
        }
        updateAvgSpeed()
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
        updateAvgSpeed()
        updateAvgPower()
    }

    private fun updateAvgSpeed() {
        avgSpeedKmh = if (elapsedTimeSeconds > 0) {
            ((distanceMeters / 1000.0) / (elapsedTimeSeconds / 3600.0)).toFloat()
        } else {
            0.0f
        }
    }

    private fun updateAvgPower() {
        avgPowerWatts = if (elapsedTimeSeconds > 0) {
            (energyJoules / elapsedTimeSeconds).toInt()
        } else {
            0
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
        rideStatus = RideStatus.IDLE
    }
}
