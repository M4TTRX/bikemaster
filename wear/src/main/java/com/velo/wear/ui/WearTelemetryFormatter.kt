package com.velo.wear.ui

import java.util.Locale

private const val METERS_PER_KM = 1000.0
private const val KM_TO_MILES = 0.621371
private const val KM_TO_MILES_F = 0.621371f
private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L

object WearTelemetryFormatter {

    fun formatSpeed(speedKmh: Float, isImperial: Boolean): String {
        val safeSpeed = if (speedKmh.isFinite() && speedKmh >= 0f) speedKmh else 0f
        val displaySpeed = if (isImperial) safeSpeed * KM_TO_MILES_F else safeSpeed
        return String.format(Locale.US, "%.1f", displaySpeed)
    }

    fun speedUnit(isImperial: Boolean): String = if (isImperial) "mph" else "km/h"

    fun formatDistance(distanceMeters: Double, isImperial: Boolean): String {
        val safeMeters = if (distanceMeters.isFinite() && distanceMeters >= 0.0) distanceMeters else 0.0
        val km = safeMeters / METERS_PER_KM
        val displayDistance = if (isImperial) km * KM_TO_MILES else km
        return String.format(Locale.US, "%.1f", displayDistance)
    }

    fun distanceUnit(isImperial: Boolean): String = if (isImperial) "mi" else "km"

    fun formatElapsedTime(seconds: Long): String {
        val safeSeconds = seconds.coerceAtLeast(0L)
        val hours = safeSeconds / SECONDS_PER_HOUR
        val minutes = (safeSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val secs = safeSeconds % SECONDS_PER_MINUTE
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, secs)
        }
    }

    fun formatHeartRate(bpm: Int): String = if (bpm > 0) bpm.toString() else "--"
}
