package com.velo.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WearTelemetryFormatterTest {

    @Test
    fun formatSpeedHandlesMetricImperialAndInvalidValues() {
        assertEquals("32.4", WearTelemetryFormatter.formatSpeed(32.4f, isImperial = false))
        assertEquals("20.1", WearTelemetryFormatter.formatSpeed(32.4f, isImperial = true))
        assertEquals("0.0", WearTelemetryFormatter.formatSpeed(-5.0f, isImperial = false))
        assertEquals("0.0", WearTelemetryFormatter.formatSpeed(Float.NaN, isImperial = false))
        assertEquals("km/h", WearTelemetryFormatter.speedUnit(isImperial = false))
        assertEquals("mph", WearTelemetryFormatter.speedUnit(isImperial = true))
    }

    @Test
    fun formatDistanceHandlesMetricImperialAndInvalidValues() {
        assertEquals("24.8", WearTelemetryFormatter.formatDistance(24_800.0, isImperial = false))
        assertEquals("15.4", WearTelemetryFormatter.formatDistance(24_800.0, isImperial = true))
        assertEquals("0.0", WearTelemetryFormatter.formatDistance(-100.0, isImperial = false))
        assertEquals("0.0", WearTelemetryFormatter.formatDistance(Double.POSITIVE_INFINITY, isImperial = true))
        assertEquals("km", WearTelemetryFormatter.distanceUnit(isImperial = false))
        assertEquals("mi", WearTelemetryFormatter.distanceUnit(isImperial = true))
    }

    @Test
    fun formatElapsedTimeSwitchesBetweenMmSsAndHMmSs() {
        assertEquals("00:00", WearTelemetryFormatter.formatElapsedTime(-12L))
        assertEquals("00:05", WearTelemetryFormatter.formatElapsedTime(5L))
        assertEquals("59:59", WearTelemetryFormatter.formatElapsedTime(3599L))
        assertEquals("1:00:00", WearTelemetryFormatter.formatElapsedTime(3600L))
        assertEquals("1:12:45", WearTelemetryFormatter.formatElapsedTime(4365L))
    }

    @Test
    fun formatHeartRateShowsDashesWhenUnavailable() {
        assertEquals("--", WearTelemetryFormatter.formatHeartRate(0))
        assertEquals("--", WearTelemetryFormatter.formatHeartRate(-40))
        assertEquals("148", WearTelemetryFormatter.formatHeartRate(148))
    }
}
