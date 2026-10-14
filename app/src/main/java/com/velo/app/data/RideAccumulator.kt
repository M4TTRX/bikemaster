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
    var energyJoules: Long = 0L
        private set

    @Volatile
    var elapsedTimeSeconds: Long = 0L
        private set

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
        rideStatus = RideStatus.IDLE
    }
}
