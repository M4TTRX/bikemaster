package com.velo.app.service

import android.content.pm.ServiceInfo
import android.os.Build
import com.velo.app.model.RideTelemetry
import com.velo.app.model.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideTrackingServiceTest {

    @Test
    fun testForegroundServiceTypeResolution_preQ() {
        val type = RideTrackingService.resolveForegroundServiceType(
            hasLocationPermission = true,
            hasBtPermission = true,
            sdkInt = Build.VERSION_CODES.P // API 28
        )
        assertEquals(0, type)
    }

    @Test
    fun testForegroundServiceTypeResolution_bothPermissionsOnQAndAbove() {
        val type = RideTrackingService.resolveForegroundServiceType(
            hasLocationPermission = true,
            hasBtPermission = true,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE // API 34
        )
        val expected = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        assertEquals(expected, type)
    }

    @Test
    fun testForegroundServiceTypeResolution_locationOnly() {
        val type = RideTrackingService.resolveForegroundServiceType(
            hasLocationPermission = true,
            hasBtPermission = false,
            sdkInt = Build.VERSION_CODES.Q
        )
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, type)
    }

    @Test
    fun testForegroundServiceTypeResolution_btOnly() {
        val type = RideTrackingService.resolveForegroundServiceType(
            hasLocationPermission = false,
            hasBtPermission = true,
            sdkInt = Build.VERSION_CODES.Q
        )
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE, type)
    }

    @Test
    fun testForegroundServiceTypeResolution_neitherPermission() {
        val type = RideTrackingService.resolveForegroundServiceType(
            hasLocationPermission = false,
            hasBtPermission = false,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        )
        assertEquals(0, type)
    }

    @Test
    fun testFormatNotificationContent_recordingMetric() {
        val telemetry = RideTelemetry(
            speedKmh = 25.4f,
            distanceMeters = 12340.0,
            elapsedTimeSeconds = 3665L // 1h 01m 05s
        )
        val (title, content) = RideTrackingService.formatNotificationContent(
            telemetry = telemetry,
            isPaused = false,
            unitSystem = UnitSystem.METRIC
        )
        assertEquals("Recording Ride", title)
        assertTrue(content.contains("Speed: 25.4 km/h"))
        assertTrue(content.contains("12.3 km"))
        assertTrue(content.contains("1:01:05"))
    }

    @Test
    fun testFormatNotificationContent_recordingImperial() {
        val telemetry = RideTelemetry(
            speedKmh = 32.1868f, // ~20 mph
            distanceMeters = 16093.4, // ~10 mi
            elapsedTimeSeconds = 125L // 02m 05s
        )
        val (title, content) = RideTrackingService.formatNotificationContent(
            telemetry = telemetry,
            isPaused = false,
            unitSystem = UnitSystem.IMPERIAL
        )
        assertEquals("Recording Ride", title)
        assertTrue(content.contains("Speed: 20.0 mph"))
        assertTrue(content.contains("10.0 mi"))
        assertTrue(content.contains("02:05"))
    }

    @Test
    fun testFormatNotificationContent_paused() {
        val telemetry = RideTelemetry(
            speedKmh = 0.0f,
            distanceMeters = 5000.0,
            elapsedTimeSeconds = 900L // 15m 00s
        )
        val (title, content) = RideTrackingService.formatNotificationContent(
            telemetry = telemetry,
            isPaused = true,
            unitSystem = UnitSystem.METRIC
        )
        assertEquals("Ride Paused", title)
        assertTrue(content.contains("Paused"))
        assertTrue(content.contains("5.0 km"))
        assertTrue(content.contains("15:00"))
    }

    @Test
    fun testFormatNotificationContent_nullTelemetry() {
        val (recTitle, recContent) = RideTrackingService.formatNotificationContent(
            telemetry = null,
            isPaused = false,
            unitSystem = UnitSystem.METRIC
        )
        assertEquals("Recording Ride", recTitle)
        assertEquals("Speed: 0.0 km/h", recContent)

        val (pauseTitle, pauseContent) = RideTrackingService.formatNotificationContent(
            telemetry = null,
            isPaused = true,
            unitSystem = UnitSystem.METRIC
        )
        assertEquals("Ride Paused", pauseTitle)
        assertEquals("Tap to resume", pauseContent)
    }

    @Test
    fun testFormatNotificationContent_autoPaused() {
        val telemetry = RideTelemetry(
            speedKmh = 0.0f,
            distanceMeters = 3000.0,
            elapsedTimeSeconds = 600L,
            isAutoPaused = true
        )
        val (title, content) = RideTrackingService.formatNotificationContent(
            telemetry = telemetry,
            isPaused = true,
            unitSystem = UnitSystem.METRIC
        )
        assertEquals("Ride Auto-Paused", title)
        assertTrue(content.contains("Paused"))
    }

    @Test
    fun testFormatPauseReminderContent() {
        val (title1, text1) = RideTrackingService.formatPauseReminderContent(1)
        assertEquals("Ride Still in Progress", title1)
        assertEquals("Your ride has been paused for 1 hour. Did you forget to resume or finish?", text1)

        val (title2, text2) = RideTrackingService.formatPauseReminderContent(2)
        assertEquals("Ride Still in Progress", title2)
        assertEquals("Your ride has been paused for 2 hours. Did you forget to resume or finish?", text2)
    }

    @Test
    fun testReminderConstants() {
        assertEquals("velo_ride_reminders", RideTrackingService.REMINDER_CHANNEL_ID)
        assertEquals(1002, RideTrackingService.REMINDER_NOTIFICATION_ID)
    }
}
