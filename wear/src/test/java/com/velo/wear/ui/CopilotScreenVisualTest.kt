package com.velo.wear.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.velo.shared.WearTelemetry
import com.velo.wear.data.WatchRideStatus
import com.velo.wear.theme.VeloWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-xhdpi")
class CopilotScreenVisualTest {

    private val ciSafeRoborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.015f)
    )

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun copilotConnectedRendersOledBlackAndRideMetrics() {
        assertCopilotSnapshot(
            status = WatchRideStatus.CONNECTED,
            telemetry = WearTelemetry(
                speedKmh = 32.4f,
                distanceMeters = 24_800.0,
                elapsedTimeSeconds = 4_365L,
                heartRateBpm = 148
            ),
            expectedTexts = listOf("148", "32.4", "24.8", "1:12:45"),
            snapshotPath = "src/test/snapshots/wear_copilot_connected.png"
        )
    }

    @Test
    fun copilotPausedRendersOledBlackAndPausedLabel() {
        assertCopilotSnapshot(
            status = WatchRideStatus.PAUSED,
            telemetry = WearTelemetry(
                speedKmh = 0.0f,
                distanceMeters = 18_200.0,
                elapsedTimeSeconds = 2_610L,
                heartRateBpm = 122
            ),
            expectedTexts = listOf("122", "0.0", "18.2", "43:30", "PAUSED"),
            snapshotPath = "src/test/snapshots/wear_copilot_paused.png"
        )
    }

    @Test
    fun copilotDisconnectedRendersOledBlackAndFallbackHr() {
        assertCopilotSnapshot(
            status = WatchRideStatus.NOT_CONNECTED,
            telemetry = WearTelemetry(),
            expectedTexts = listOf("--", "0.0", "00:00", "NO PHONE"),
            snapshotPath = "src/test/snapshots/wear_copilot_disconnected.png"
        )
    }

    private fun assertCopilotSnapshot(
        status: WatchRideStatus,
        telemetry: WearTelemetry,
        expectedTexts: List<String>,
        snapshotPath: String
    ) {
        composeRule.mainClock.autoAdvance = false
        var rootView: View? = null
        composeRule.setContent {
            rootView = LocalView.current
            VeloWearTheme {
                CopilotScreen(
                    status = status,
                    telemetry = telemetry
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        expectedTexts.forEach { text ->
            composeRule.onAllNodesWithText(text).onFirst().assertIsDisplayed()
        }

        val view = requireNotNull(rootView)
        assertTrue("Wear host view must lay out", view.width > 10 && view.height > 10)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        assertEquals("Wear corner must be OLED black", Color.BLACK, bitmap.getPixel(4, 4))

        composeRule.onRoot().captureRoboImage(
            filePath = snapshotPath,
            roborazziOptions = ciSafeRoborazziOptions
        )
    }
}
