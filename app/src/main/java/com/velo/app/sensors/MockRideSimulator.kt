@file:Suppress("MagicNumber")

package com.velo.app.sensors

import com.velo.app.data.gpx.RouteNavigationEngine
import com.velo.app.model.HeartRateZone
import com.velo.app.model.RideTelemetry
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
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
 * Supports replaying an active [GpxRoute] with realistic climb vs flat kinetics.
 */
class MockRideSimulator(private val scope: CoroutineScope) {

    private val stateLock = Any()
    private val simulatorDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val _telemetry = MutableStateFlow(RideTelemetry.initial())
    val telemetry: StateFlow<RideTelemetry> = _telemetry.asStateFlow()

    private var simulationJob: Job? = null
    private var tick = 0
    private var totalPowerJoules: Long = 0L
    private var activeRoute: GpxRoute? = null
    private var lastSimulatedElevation: Double? = null
    private val hrZoneSecondsMap = mutableMapOf<HeartRateZone, Long>()

    fun setActiveRoute(route: GpxRoute?) = synchronized(stateLock) {
        activeRoute = route
        lastSimulatedElevation = null
    }

    fun getActiveRoute(): GpxRoute? = synchronized(stateLock) {
        activeRoute
    }

    fun start() = synchronized(stateLock) {
        if (simulationJob?.isActive == true) return
        simulationJob = scope.launch(simulatorDispatcher) {
            while (isActive) {
                delay(1000L) // Throttled to 1Hz update rate
                val nextTelemetry = synchronized(stateLock) {
                    if (!isActive) return@launch
                    tick++
                    computeNextTelemetry()
                }
                _telemetry.value = nextTelemetry
            }
        }
    }

    private fun computeNextTelemetry(): RideTelemetry {
        val currentRoute = activeRoute
        val prev = _telemetry.value
        val metrics = if (currentRoute != null && currentRoute.points.size >= 2) {
            simulateRouteKinetics(currentRoute, prev.distanceMeters)
        } else {
            simulateDefaultKinetics()
        }

        totalPowerJoules += metrics.power
        val newDistance = prev.distanceMeters + (metrics.speed / 3.6)
        val newElapsed = prev.elapsedTimeSeconds + 1
        val newElevation = prev.elevationGainMeters + metrics.elevationDelta
        val newCadence = (85 + (sin(tick * 0.07) * 10).toInt()).coerceIn(60, 110)
        val newMaxSpeed = max(prev.maxSpeedKmh, metrics.speed)
        val newMaxPower = max(prev.maxPowerWatts, metrics.power)
        val newAvgPower = if (newElapsed > 0) (totalPowerJoules / newElapsed).toInt() else 0

        val hrZone = HeartRateZone.fromBpm(metrics.heartRate)
        if (hrZone != null) {
            val cur = hrZoneSecondsMap.getOrDefault(hrZone, 0L)
            hrZoneSecondsMap[hrZone] = cur + 1L
        }
        val activeZoneSecs = if (hrZone != null) hrZoneSecondsMap.getOrDefault(hrZone, 0L) else 0L

        return prev.copy(
            speedKmh = metrics.speed,
            maxSpeedKmh = newMaxSpeed,
            heartRateBpm = metrics.heartRate,
            distanceMeters = newDistance,
            elapsedTimeSeconds = newElapsed,
            cadenceRpm = newCadence,
            avgSpeedKmh = ((newDistance / 1000.0) / (newElapsed / 3600.0)).toFloat(),
            elevationGainMeters = newElevation,
            powerWatts = metrics.power,
            avgPowerWatts = newAvgPower,
            maxPowerWatts = newMaxPower,
            isGpsActive = true,
            isHeartRateConnected = true,
            isBlePowerConnected = true,
            latitude = metrics.lat,
            longitude = metrics.lon,
            bearingDegrees = metrics.bearing,
            hrZoneSeconds = hrZoneSecondsMap.toMap(),
            timeInCurrentHrZoneSeconds = activeZoneSecs
        )
    }

    private fun simulateRouteKinetics(
        route: GpxRoute,
        distanceMeters: Double
    ): SimulatedMetrics {
        val interp = interpolateRoutePoint(route, distanceMeters)
        val currentSpeed: Float
        val currentHr: Int
        val currentPower: Int

        if (interp.isInsideClimb) {
            val gradeFactor = (interp.gradePercent.coerceIn(3.0f, 12.0f) - 3.0f) * 0.4f
            currentSpeed = (17.5f - gradeFactor + (sin(tick * 0.1) * 1.0).toFloat())
                .coerceIn(12.0f, 20.0f)
            currentHr = (172 + (sin(tick * 0.05) * 4).toInt()).coerceIn(165, 182)
            currentPower = (310 + (sin(tick * 0.09) * 25).toInt()).coerceIn(260, 380)
        } else {
            currentSpeed = (35.0f + (sin(tick * 0.08) * 3.0).toFloat()).coerceIn(28.0f, 42.0f)
            currentHr = (145 + (sin(tick * 0.05) * 8).toInt()).coerceIn(130, 160)
            currentPower = (210 + (sin(tick * 0.09) * 25).toInt()).coerceIn(160, 260)
        }

        var eleDelta = 0.0f
        if (interp.elevationMeters != null) {
            val lastEle = lastSimulatedElevation
            if (lastEle != null && interp.elevationMeters > lastEle) {
                eleDelta = (interp.elevationMeters - lastEle).toFloat()
            }
            lastSimulatedElevation = interp.elevationMeters
        }

        return SimulatedMetrics(
            speed = currentSpeed,
            heartRate = currentHr,
            power = currentPower,
            elevationDelta = eleDelta,
            lat = interp.latitude,
            lon = interp.longitude,
            bearing = interp.bearingDegrees
        )
    }

    private fun simulateDefaultKinetics(): SimulatedMetrics {
        val speedWave = (sin(tick * 0.08) * 12.0).toFloat()
        val currentSpeed = (32.0f + speedWave).coerceAtLeast(0.0f)
        val hrWave = (sin(tick * 0.05) * 35).toInt()
        val currentHr = (135 + hrWave).coerceIn(90, 185)
        val powerWave = (sin(tick * 0.09) * 60).toInt()
        val currentPower = (210 + powerWave).coerceIn(120, 380)
        val eleDelta = if (tick % 5 == 0) 1.0f else 0.0f

        return SimulatedMetrics(
            speed = currentSpeed,
            heartRate = currentHr,
            power = currentPower,
            elevationDelta = eleDelta,
            lat = null,
            lon = null,
            bearing = 0.0f
        )
    }

    fun stop() = synchronized(stateLock) {
        simulationJob?.cancel()
        simulationJob = null
    }

    fun reset() = synchronized(stateLock) {
        stop()
        tick = 0
        totalPowerJoules = 0L
        lastSimulatedElevation = null
        hrZoneSecondsMap.clear()
        _telemetry.value = RideTelemetry.initial()
    }
}

private data class SimulatedMetrics(
    val speed: Float,
    val heartRate: Int,
    val power: Int,
    val elevationDelta: Float,
    val lat: Double?,
    val lon: Double?,
    val bearing: Float
)

private data class RoutePointInterpolation(
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double?,
    val bearingDegrees: Float,
    val gradePercent: Float,
    val isInsideClimb: Boolean
)

private fun interpolateRoutePoint(route: GpxRoute, distanceMeters: Double): RoutePointInterpolation {
    val points = route.points
    if (points.size < 2) {
        val pt = points.firstOrNull() ?: GpxTrackPoint(0.0, 0.0)
        return RoutePointInterpolation(pt.latitude, pt.longitude, pt.elevationMeters, 0.0f, 0.0f, false)
    }

    val totalDist = route.totalDistanceMeters
    val distOnRoute = if (totalDist > 0.0) distanceMeters % totalDist else 0.0

    var idx = 0
    while (idx < points.size - 2 && points[idx + 1].cumulativeDistanceMeters < distOnRoute) {
        idx++
    }

    val p1 = points[idx]
    val p2 = points[idx + 1]
    val segDist = p2.cumulativeDistanceMeters - p1.cumulativeDistanceMeters
    val fraction = if (segDist > 0.0) {
        ((distOnRoute - p1.cumulativeDistanceMeters) / segDist).coerceIn(0.0, 1.0)
    } else {
        0.0
    }

    val lat = p1.latitude + fraction * (p2.latitude - p1.latitude)
    val lon = p1.longitude + fraction * (p2.longitude - p1.longitude)
    val ele = if (p1.elevationMeters != null && p2.elevationMeters != null) {
        p1.elevationMeters + fraction * (p2.elevationMeters - p1.elevationMeters)
    } else {
        p1.elevationMeters ?: p2.elevationMeters
    }
    val bearing = RouteNavigationEngine.computeBearing(
        p1.latitude, p1.longitude,
        p2.latitude, p2.longitude
    )
    val grade = p1.smoothedGradePercent + (fraction * (p2.smoothedGradePercent - p1.smoothedGradePercent)).toFloat()
    val isClimb = route.climbs.any { distOnRoute in it.startDistanceMeters..it.endDistanceMeters }

    return RoutePointInterpolation(lat, lon, ele, bearing, grade, isClimb)
}
