package com.velo.wear

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WearSmokeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun wearMainActivityLaunchesAndMarksForegroundState() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val activity = instrumentation.startActivitySync(intent)
        try {
            composeRule.waitForIdle()
            assertTrue(MainActivity.isForeground)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
