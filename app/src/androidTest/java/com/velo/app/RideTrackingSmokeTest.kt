package com.velo.app

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.velo.app.service.RideTrackingService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RideTrackingSmokeTest {

    private fun requiredRuntimePermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }.toTypedArray()

    @get:Rule(order = 0)
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(*requiredRuntimePermissions())

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Test
    fun mainActivityAndApplicationGraphBootOnRealAndroidRuntime() {
        val app = ApplicationProvider.getApplicationContext<VeloApplication>()
        assertNotNull(app.settingsRepository)
        assertNotNull(app.rideRepository)
        assertNotNull(app.routeRepository)
        assertNotNull(app.rideStorageManager)

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(app, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val activity = instrumentation.startActivitySync(intent)
        try {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("START RIDE").assertIsDisplayed()
            composeRule.onNodeWithText("Load GPX").assertIsDisplayed()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun rideTrackingServiceBuildsPauseReminderNotificationOnOsRuntime() {
        val app = ApplicationProvider.getApplicationContext<VeloApplication>()
        val notification = RideTrackingService.buildPauseReminderNotification(app, hoursPaused = 2)
        assertEquals(
            "Ride Still in Progress",
            notification.extras.getString(android.app.Notification.EXTRA_TITLE)
        )
    }
}
