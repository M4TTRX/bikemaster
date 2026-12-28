package com.velo.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.velo.app.model.CompletedRide
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.UnitSystem
import com.velo.app.ui.dashboard.RideDashboardIdlePreview
import com.velo.app.ui.dashboard.RideDashboardPausedPreview
import com.velo.app.ui.dashboard.RideDashboardRecordingThreeDigitPreview
import com.velo.app.ui.dashboard.RideDashboardRecordingTwoDigitPreview
import com.velo.app.ui.dashboard.RideDashboardScreen
import com.velo.app.ui.summary.RideSummaryScreen
import com.velo.app.ui.theme.LightBackground
import com.velo.app.ui.theme.VeloTheme
import com.velo.app.viewmodel.SaveRideState
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class RideDashboardVisualAndUiTest {

    private val ciSafeRoborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.015f)
    )

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun idleDashboardRendersPitchBlackOledPixelsAndTriggersStartAndRouteCallbacks() {
        var startClicked = false
        var routeClicked = false
        var rootView: View? = null

        composeRule.setContent {
            rootView = LocalView.current
            VeloTheme(darkTheme = true) {
                RideDashboardScreen(
                    telemetry = RideTelemetry.initial(),
                    unitSystem = UnitSystem.METRIC,
                    rideStatus = RideStatus.IDLE,
                    onStartClick = { startClicked = true },
                    onPauseClick = {},
                    onResumeClick = {},
                    onFinishClick = {},
                    onResetClick = {},
                    onLoadSampleRoute = { routeClicked = true }
                )
            }
        }

        composeRule.waitForIdle()
        val view = requireNotNull(rootView)
        assertTrue("Host view must lay out with positive bounds", view.width > 10 && view.height > 10)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        assertNotNull(bitmap)
        assertEquals("Top-left corner must be pure OLED black", Color.BLACK, bitmap.getPixel(2, 2))
        assertEquals(
            "Bottom-left corner must be pure OLED black",
            Color.BLACK,
            bitmap.getPixel(2, bitmap.height - 3)
        )
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/dashboard_idle_oled.png",
            roborazziOptions = ciSafeRoborazziOptions
        )

        composeRule.onNodeWithText("START RIDE").assertIsDisplayed().performClick()
        assertTrue("Start button callback must fire", startClicked)

        composeRule.onNodeWithText("Load GPX").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Sample Route").assertIsDisplayed().performClick()
        assertTrue("Sample route callback must fire from RouteSourceSheet", routeClicked)
    }

    @Test
    fun recordingControlsDispatchPauseCallback() {
        var pauseClicked = false

        composeRule.setContent {
            VeloTheme(darkTheme = true) {
                RideDashboardScreen(
                    telemetry = RideTelemetry(speedKmh = 33.3f, heartRateBpm = 148),
                    unitSystem = UnitSystem.METRIC,
                    rideStatus = RideStatus.RECORDING,
                    onStartClick = {},
                    onPauseClick = { pauseClicked = true },
                    onResumeClick = {},
                    onFinishClick = {},
                    onResetClick = {}
                )
            }
        }

        composeRule.onNodeWithText("PAUSE").assertIsDisplayed().performClick()
        assertTrue("Pause button callback must fire", pauseClicked)
    }

    @Test
    fun pausedControlsDispatchFinishAndResumeCallbacks() {
        var finishClicked = false
        var resumeClicked = false

        composeRule.setContent {
            VeloTheme(darkTheme = true) {
                RideDashboardScreen(
                    telemetry = RideTelemetry(speedKmh = 0.0f),
                    unitSystem = UnitSystem.METRIC,
                    rideStatus = RideStatus.PAUSED,
                    onStartClick = {},
                    onPauseClick = {},
                    onResumeClick = { resumeClicked = true },
                    onFinishClick = { finishClicked = true },
                    onResetClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Finish").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Resume").assertIsDisplayed().performClick()
        assertTrue("Finish button callback must fire", finishClicked)
        assertTrue("Resume button callback must fire", resumeClicked)
    }

    @Test
    fun snapshotIdlePreview() {
        composeRule.setContent { RideDashboardIdlePreview() }
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/preview_idle.png",
            roborazziOptions = ciSafeRoborazziOptions
        )
    }

    @Test
    fun snapshotRecordingTwoDigitPreview() {
        composeRule.setContent { RideDashboardRecordingTwoDigitPreview() }
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/preview_recording_2digit.png",
            roborazziOptions = ciSafeRoborazziOptions
        )
    }

    @Test
    fun snapshotRecordingThreeDigitPreview() {
        composeRule.setContent { RideDashboardRecordingThreeDigitPreview() }
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/preview_recording_3digit.png",
            roborazziOptions = ciSafeRoborazziOptions
        )
    }

    @Test
    fun snapshotPausedPreview() {
        composeRule.setContent { RideDashboardPausedPreview() }
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/preview_paused.png",
            roborazziOptions = ciSafeRoborazziOptions
        )
    }

    @Test
    fun snapshotRecordingLargeFontScalePreview() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f)
            ) {
                RideDashboardRecordingTwoDigitPreview()
            }
        }
        composeRule.onNodeWithText("PAUSE").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/preview_recording_large_font.png",
            roborazziOptions = ciSafeRoborazziOptions
        )
    }

    @Test
    fun summaryScreenAppliesLightThemeAndDispatchesSaveAndDiscardCallbacks() {
        var saveClicked = false
        var discardClicked = false
        var rootView: View? = null

        composeRule.setContent {
            rootView = LocalView.current
            VeloTheme(darkTheme = false) {
                RideSummaryScreen(
                    ride = CompletedRide(
                        startTimeEpochMs = 1_700_000_000_000L,
                        endTimeEpochMs = 1_700_003_600_000L,
                        durationSeconds = 3600L,
                        distanceMeters = 25_000.0,
                        avgSpeedKmh = 25.0f,
                        maxSpeedKmh = 42.0f
                    ),
                    unitSystem = UnitSystem.METRIC,
                    saveRideState = SaveRideState.Idle,
                    onSaveTripClick = { saveClicked = true },
                    onDiscardTripClick = { discardClicked = true }
                )
            }
        }

        composeRule.waitForIdle()
        val view = requireNotNull(rootView)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        assertEquals(
            "Light mode summary screen background must use LightBackground",
            LightBackground.toArgb(),
            bitmap.getPixel(2, 2)
        )

        composeRule.onNodeWithText("Discard Trip").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Save Trip").assertIsDisplayed().performClick()
        assertTrue("Discard Trip callback must fire", discardClicked)
        assertTrue("Save Trip callback must fire", saveClicked)
    }
}
