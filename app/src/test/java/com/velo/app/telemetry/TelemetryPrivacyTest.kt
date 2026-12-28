package com.velo.app.telemetry

import com.velo.app.data.DefaultRideRepository
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryPrivacyTest {

    @Test
    fun sanitizerRedactsMacAddressesUrisPathsCoordsAndHeartRate() {
        val raw = "Failed connecting AA:BB:CC:DD:EE:FF from content://com.android.providers/docs/123 " +
            "file /storage/emulated/0/ride.gpx at 45.5017, -73.5673 with 162 bpm"
        val sanitized = TelemetrySanitizer.sanitizeMessage(raw)

        assertFalse(sanitized.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(sanitized.contains("content://"))
        assertFalse(sanitized.contains("/storage/emulated/0/ride.gpx"))
        assertFalse(sanitized.contains("45.5017"))
        assertFalse(sanitized.contains("162 bpm"))

        assertTrue(sanitized.contains("[REDACTED_MAC]"))
        assertTrue(sanitized.contains("[REDACTED_URI]"))
        assertTrue(sanitized.contains("[REDACTED_PATH]"))
        assertTrue(sanitized.contains("[REDACTED_COORD]"))
        assertTrue(sanitized.contains("[REDACTED_HR]"))
    }

    @Test
    fun sanitizerDropsForbiddenAttributeKeysAndSanitizesRemainingStrings() {
        val input = mapOf<String, Any?>(
            "duration_seconds" to 3600L,
            "lat" to 45.5017,
            "lon" to -73.5673,
            "latitude" to 45.5,
            "longitude" to -73.5,
            "mac" to "AA:BB:CC:DD:EE:FF",
            "address" to "AA:BB:CC:DD:EE:FF",
            "device_name" to "Polar H10",
            "sensor_name" to "Garmin Speed",
            "bpm" to 155,
            "heart_rate" to 155,
            "title" to "Morning commute to work",
            "route_name" to "Home to Office",
            "user" to "alice",
            "email" to "alice@example.com",
            "ip" to "192.0.2.1",
            "uri" to "content://secret",
            "path" to "/data/user/0/com.velo.app/files/ride.json",
            "component" to "RideRepository",
            "error_detail" to "Bad sensor AA:BB:CC:DD:EE:FF",
            "nullable_key" to null
        )

        val result = TelemetrySanitizer.sanitizeAttributes(input)

        assertEquals(3, result.size)
        assertEquals(3600L, result["duration_seconds"])
        assertEquals("RideRepository", result["component"])
        assertEquals("Bad sensor [REDACTED_MAC]", result["error_detail"])
    }

    @Test
    fun finishRideEmitsNonPersonalOperationalTelemetry() {
        val capturedSummaries = mutableListOf<RideCompletedTelemetry>()
        val recorder = object : TelemetryLogger {
            override fun logColdBoot(metrics: ColdBootTelemetry) = Unit
            override fun logRideCompleted(summary: RideCompletedTelemetry) {
                capturedSummaries.add(summary)
            }
            override fun logWarning(component: String, message: String, attributes: Map<String, Any?>) = Unit
            override fun logError(
                component: String,
                message: String,
                throwable: Throwable?,
                attributes: Map<String, Any?>
            ) = Unit
            override fun logFatalCrash(threadName: String, throwable: Throwable) = Unit
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repo = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(scope = scope),
            wearOsManager = WearOsManager(scope = scope),
            scope = scope,
            telemetryLogger = recorder
        )

        try {
            repo.startRide(useSimulator = true)
            repo.finishRide()

            assertEquals(1, capturedSummaries.size)
            val summary = capturedSummaries.single()
            assertTrue(summary.isSimulator)
            assertFalse(summary.hadActiveRoute)
            assertFalse(summary.endedWhilePaused)
            assertNotNull(summary.speedSource)
            assertTrue(summary.locationPointCount >= 2)
            assertEquals(0, summary.bleSensorCount)
            assertFalse(summary.wearOsConnected)
        } finally {
            repo.resetRide()
            scope.cancel()
        }
    }

    @Test
    fun datadogSiteDefaultsToEu1ForDataResidency() {
        assertEquals(com.datadog.android.DatadogSite.EU1, DatadogTelemetryLogger.resolveDatadogSite(""))
        assertEquals(com.datadog.android.DatadogSite.EU1, DatadogTelemetryLogger.resolveDatadogSite("EU1"))
        assertEquals(com.datadog.android.DatadogSite.EU1, DatadogTelemetryLogger.resolveDatadogSite("unknown"))
        assertEquals(com.datadog.android.DatadogSite.US1, DatadogTelemetryLogger.resolveDatadogSite("us1"))
    }
}
