package com.velo.app.model

/**
 * Event emitted per Cycling Speed and Cadence (CSC) measurement notification.
 *
 * @param speedKmh Instantaneous speed in km/h.
 * @param distanceDeltaM Incremental distance in meters from the previous wheel revolution count.
 * @param timestamp Epoch timestamp in milliseconds when this sample was parsed.
 */
data class WheelSample(
    val speedKmh: Float,
    val distanceDeltaM: Double,
    val timestamp: Long = System.currentTimeMillis()
)
