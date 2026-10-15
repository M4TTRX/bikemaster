package com.velo.app.sensors

import com.velo.app.model.RideTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.sin

/**
 * Built-in simulator engine allowing end-to-end testing of real-time speed morphing,
 * power, heart rate zones, elevation gain, and cadence on the Android Emulator without
 * physical bike sensors.
 *
 * ## Thread-Safety Model & Owning Context
 * - **State Lock ([stateLock])**: Protects [tick], [totalPowerJoules], and [simulationJob]
 *   from concurrent access across external caller threads ([start], [stop], [reset]) and the simulation loop.
 * - **Serial Dispatcher ([simulatorDispatcher])**: The simulation coroutine executes on a dedicated
 *   single-threaded serial dispatcher (`Dispatchers.Default.limitedParallelism(1)`), guaranteeing ordered,
 *   non-interleaved tick execution.
 */
class MockRideSimulator(private val scope: CoroutineScope) {

    private val stateLock = Any()
    private val simulatorDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val _telemetry = MutableStateFlow(
        RideTelemetry(
            speedKmh = 0.0f,
            maxSpeedKmh = 0.0f,
            heartRateBpm = 0,
            distanceMeters = 0.0,
            elapsedTimeSeconds = 0L,
            cadenceRpm = 0,
            avgSpeedKmh = 0.0f,
            elevationGainMeters = 0f,
            powerWatts = 0,
            avgPowerWatts = 0,
            maxPowerWatts = 0,
            isGpsActive = false,
            isHeartRateConnected = false,
            isBlePowerConnected = false
        )
    )
    val telemetry: StateFlow<RideTelemetry> = _telemetry.asStateFlow()

    /** Running simulation job handle. Guarded by [stateLock]. */
    private var simulationJob: Job? = null

    /** Simulation tick counter (seconds). Guarded by [stateLock]. */
    private var tick = 0

    /** Cumulative simulation power in Joules for average power calculation. Guarded by [stateLock]. */
    private var totalPowerJoules: Long = 0L

    fun start() = synchronized(stateLock) {
        if (simulationJob?.isActive == true) return
        simulationJob = scope.launch(simulatorDispatcher) {
            while (isActive) {
                delay(1000L) // Throttled to 1Hz battery-saving update rate
                val nextTelemetry = synchronized(stateLock) {
                    if (!isActive) return@launch
                    tick++

                    // Create realistic smooth cycling dynamics
                    val speedWave = (sin(tick * 0.08) * 12.0).toFloat()
                    val currentSpeed = (32.0f + speedWave).coerceAtLeast(0.0f)

                    // Alternate HR through zones (Warmup -> Aerobic -> Cardio -> Peak)
                    val hrWave = (sin(tick * 0.05) * 35).toInt()
                    val currentHr = (135 + hrWave).coerceIn(90, 185)

                    // Power dynamics (160W - 320W)
                    val powerWave = (sin(tick * 0.09) * 60).toInt()
                    val currentPower = (210 + powerWave).coerceIn(120, 380)
                    totalPowerJoules += currentPower

                    val prev = _telemetry.value
                    val newDistance = prev.distanceMeters + (currentSpeed / 3.6)
                    val newElapsed = prev.elapsedTimeSeconds + 1
                    val newElevation = prev.elevationGainMeters + if (tick % 5 == 0) 1.0f else 0.0f
                    val newCadence = (85 + (sin(tick * 0.07) * 10).toInt()).coerceIn(60, 110)
                    val newMaxSpeed = max(prev.maxSpeedKmh, currentSpeed)
                    val newMaxPower = max(prev.maxPowerWatts, currentPower)
                    val newAvgPower = if (newElapsed > 0) (totalPowerJoules / newElapsed).toInt() else 0

                    prev.copy(
                        speedKmh = currentSpeed,
                        maxSpeedKmh = newMaxSpeed,
                        heartRateBpm = currentHr,
                        distanceMeters = newDistance,
                        elapsedTimeSeconds = newElapsed,
                        cadenceRpm = newCadence,
                        avgSpeedKmh = ((newDistance / 1000.0) / (newElapsed / 3600.0)).toFloat(),
                        elevationGainMeters = newElevation,
                        powerWatts = currentPower,
                        avgPowerWatts = newAvgPower,
                        maxPowerWatts = newMaxPower,
                        isGpsActive = true,
                        isHeartRateConnected = true,
                        isBlePowerConnected = true
                    )
                }
                _telemetry.value = nextTelemetry
            }
        }
    }

    fun stop() = synchronized(stateLock) {
        simulationJob?.cancel()
        simulationJob = null
    }

    fun reset() = synchronized(stateLock) {
        stop()
        tick = 0
        totalPowerJoules = 0L
        _telemetry.value = RideTelemetry(
            speedKmh = 0.0f,
            maxSpeedKmh = 0.0f,
            heartRateBpm = 0,
            distanceMeters = 0.0,
            elapsedTimeSeconds = 0L,
            cadenceRpm = 0,
            avgSpeedKmh = 0.0f,
            elevationGainMeters = 0.0f,
            powerWatts = 0,
            avgPowerWatts = 0,
            maxPowerWatts = 0,
            isGpsActive = false,
            isHeartRateConnected = false,
            isBlePowerConnected = false
        )
    }
}
