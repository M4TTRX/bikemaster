package com.velo.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.velo.app.data.PairedBleDevice
import com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.UnitSystem
import com.velo.app.ui.components.SensorStatusDialog
import com.velo.app.ui.settings.SettingsScreen
import com.velo.app.ui.theme.VeloTheme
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
@Config(application = Application::class, sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class SensorUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sensorStatusDialogShowsEmptyStateAndAddSensorButtonWhenNothingConnected() {
        var addClicked = false
        var dismissed = false

        composeRule.setContent {
            VeloTheme(darkTheme = true) {
                SensorStatusDialog(
                    telemetry = RideTelemetry.initial(),
                    pairedDevices = listOf(
                        PairedBleDevice(
                            address = "AA:BB:CC:DD:EE:01",
                            name = "Polar H10",
                            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
                            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
                        )
                    ),
                    connectedDeviceAddresses = emptySet(),
                    isWearOsConnected = false,
                    onAddSensorsClick = { addClicked = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("No sensors connected").assertIsDisplayed()
        composeRule.onNodeWithText("Pair a Bluetooth sensor to get started").assertIsDisplayed()
        composeRule.onNodeWithText("Polar H10").assertDoesNotExist()
        composeRule.onNodeWithText("GPS Location").assertDoesNotExist()
        composeRule.onNodeWithText("Heart Rate").assertDoesNotExist()
        composeRule.onNodeWithText("Speed & Cadence").assertDoesNotExist()
        composeRule.onNodeWithText("Power Meter").assertDoesNotExist()

        composeRule.onNodeWithText("Add Sensor").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()

        assertTrue("Expected onDismiss to fire before opening pairing UI", dismissed)
        assertTrue("Expected onAddSensorsClick to fire", addClicked)
    }

    @Test
    fun sensorStatusDialogShowsOnlyConnectedSensors() {
        composeRule.setContent {
            VeloTheme(darkTheme = true) {
                SensorStatusDialog(
                    telemetry = RideTelemetry(
                        heartRateBpm = 148,
                        isHeartRateConnected = true
                    ),
                    pairedDevices = listOf(
                        PairedBleDevice(
                            address = "AA:BB:CC:DD:EE:01",
                            name = "Polar H10",
                            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
                            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
                        ),
                        PairedBleDevice(
                            address = "AA:BB:CC:DD:EE:02",
                            name = "Magene Cadence",
                            detectedCapabilities = setOf(SensorDataType.CADENCE),
                            enabledDataTypes = setOf(SensorDataType.CADENCE)
                        )
                    ),
                    connectedDeviceAddresses = setOf("aa:bb:cc:dd:ee:01"),
                    isWearOsConnected = false,
                    onAddSensorsClick = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Polar H10").assertIsDisplayed()
        composeRule.onNodeWithText("Connected · 148 BPM").assertIsDisplayed()
        composeRule.onNodeWithText("Magene Cadence").assertDoesNotExist()
        composeRule.onNodeWithText("GPS Location").assertDoesNotExist()
        composeRule.onNodeWithText("Power Meter").assertDoesNotExist()
    }

    @Test
    fun settingsScreenShowsConnectedAndDisconnectedStatesWithForget() {
        val hrSensor = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Polar H10",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )
        val cadenceSensor = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:02",
            name = "Magene Cadence",
            detectedCapabilities = setOf(SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.CADENCE)
        )

        composeRule.setContent {
            VeloTheme(darkTheme = true) {
                SettingsScreen(
                    unitSystem = UnitSystem.METRIC,
                    onUnitSystemChange = {},
                    speedSource = SpeedSource.AUTO,
                    onSpeedSourceChange = {},
                    wheelCircumferenceMm = DEFAULT_WHEEL_CIRCUMFERENCE_MM,
                    onWheelCircumferenceChange = {},
                    pairedBleDevices = listOf(hrSensor, cadenceSensor),
                    onUnpairSensor = {},
                    onUpdateSensorTypes = { _, _ -> },
                    isMockSimulatorEnabled = false,
                    onMockSimulatorChange = {},
                    isKeepScreenOn = true,
                    onKeepScreenOnChange = {},
                    discoveredSensors = emptyList(),
                    isScanning = false,
                    onStartScan = {},
                    onPairSensor = {},
                    connectedBleDeviceAddresses = setOf("aa:bb:cc:dd:ee:01"),
                    isCadenceConnected = false,
                    isSpeedConnected = false,
                    isHeartRateConnected = true,
                    isPowerConnected = false,
                    isEmulator = false,
                    onBackClick = {}
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithText("Connected • AA:BB:CC:DD:EE:01").assertExists()
        composeRule.onNodeWithText("Disconnected • AA:BB:CC:DD:EE:02").assertExists()
        assertEquals(2, composeRule.onAllNodesWithText("Forget").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Add Sensor").assertExists()
    }
}
