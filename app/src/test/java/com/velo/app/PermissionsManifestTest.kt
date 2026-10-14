package com.velo.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PermissionsManifestTest {

    private fun getProjectRoot(): File {
        return File(".").canonicalFile.let {
            if (it.name == "app" || it.name == "wear") it.parentFile else it
        }
    }

    @Test
    fun testAppManifestPermissions() {
        val manifestFile = File(getProjectRoot(), "app/src/main/AndroidManifest.xml")
        assertTrue("Manifest file should exist: ${manifestFile.path}", manifestFile.exists())
        val content = manifestFile.readText()

        // Unused/overbroad permissions that MUST NOT be present in :app
        assertFalse(
            "ACCESS_BACKGROUND_LOCATION must not be present in app manifest",
            content.contains("android.permission.ACCESS_BACKGROUND_LOCATION")
        )
        assertFalse(
            "WAKE_LOCK must not be present in app manifest (Compose / FLAG_KEEP_SCREEN_ON is used)",
            content.contains("android.permission.WAKE_LOCK")
        )

        // Required permissions that MUST be present in :app
        assertTrue(
            "ACCESS_FINE_LOCATION must be present",
            content.contains("android.permission.ACCESS_FINE_LOCATION")
        )
        assertTrue(
            "ACCESS_COARSE_LOCATION must be present",
            content.contains("android.permission.ACCESS_COARSE_LOCATION")
        )
        assertTrue(
            "FOREGROUND_SERVICE must be present",
            content.contains("android.permission.FOREGROUND_SERVICE\"")
        )
        assertTrue(
            "FOREGROUND_SERVICE_LOCATION must be present",
            content.contains("android.permission.FOREGROUND_SERVICE_LOCATION")
        )
        assertTrue(
            "FOREGROUND_SERVICE_CONNECTED_DEVICE must be present",
            content.contains("android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE")
        )
    }

    @Test
    fun testWearManifestPermissions() {
        val manifestFile = File(getProjectRoot(), "wear/src/main/AndroidManifest.xml")
        assertTrue("Wear manifest file should exist: ${manifestFile.path}", manifestFile.exists())
        val content = manifestFile.readText()

        // Unused/overbroad permissions that MUST NOT be present in :wear
        assertFalse(
            "USE_FULL_SCREEN_INTENT must not be present in wear manifest",
            content.contains("android.permission.USE_FULL_SCREEN_INTENT")
        )
        assertFalse(
            "FOREGROUND_SERVICE must not be present in wear manifest (no foreground service in wear)",
            content.contains("android.permission.FOREGROUND_SERVICE\"")
        )
        assertFalse(
            "FOREGROUND_SERVICE_HEALTH must not be present in wear manifest",
            content.contains("android.permission.FOREGROUND_SERVICE_HEALTH")
        )

        // Required permissions for wear companion
        assertTrue(
            "BODY_SENSORS must be present in wear manifest",
            content.contains("android.permission.BODY_SENSORS")
        )
        assertTrue(
            "POST_NOTIFICATIONS must be present in wear manifest",
            content.contains("android.permission.POST_NOTIFICATIONS")
        )
        assertTrue(
            "WAKE_LOCK must be present in wear manifest for WearableListenerService",
            content.contains("android.permission.WAKE_LOCK")
        )
    }

    @Test
    fun testWearDataListenerServiceDoesNotUseFullScreenIntent() {
        val serviceFile = File(
            getProjectRoot(),
            "wear/src/main/java/com/velo/wear/communication/WearOsDataListenerService.kt"
        )
        assertTrue("WearOsDataListenerService file should exist", serviceFile.exists())
        val content = serviceFile.readText()

        assertFalse(
            "WearOsDataListenerService must not call setFullScreenIntent",
            content.contains("setFullScreenIntent")
        )
        assertFalse(
            "WearOsDataListenerService must not use CATEGORY_ALARM",
            content.contains("CATEGORY_ALARM")
        )
        assertTrue(
            "WearOsDataListenerService must set contentIntent",
            content.contains("setContentIntent")
        )
    }
}
