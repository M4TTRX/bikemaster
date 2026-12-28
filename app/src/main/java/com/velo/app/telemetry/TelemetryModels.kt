package com.velo.app.telemetry

/**
 * Strictly non-personal cold-boot latency metrics.
 */
data class ColdBootTelemetry(
    val appOnCreateMs: Long,
    val timeToFirstFrameMs: Long
)

/**
 * Strictly non-personal post-ride operational summary for debugging and quality monitoring.
 *
 * Explicitly excludes GPS coordinates, route names, ride titles, BLE MAC addresses,
 * BLE device names, heart rate values/zones, power values, and user/device identifiers.
 */
data class RideCompletedTelemetry(
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedKmh: Float,
    val isSimulator: Boolean,
    val hadActiveRoute: Boolean,
    val endedWhilePaused: Boolean,
    val autoPauseEnabled: Boolean,
    val speedSource: String,
    val connectedSensorTypes: List<String>,
    val bleSensorCount: Int,
    val wearOsConnected: Boolean,
    val gpsActive: Boolean,
    val locationPointCount: Int,
    val speedSampleCount: Int,
    val cadenceSampleCount: Int,
    val powerSampleCount: Int,
    val heartRateSampleCount: Int
)
