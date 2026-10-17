package com.velo.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.velo.app.model.ThemeMode
import com.velo.app.ui.MainScreen
import com.velo.app.ui.theme.VeloTheme
import com.velo.app.viewmodel.RideViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: RideViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!fineGranted && !coarseGranted) {
            viewModel.reportError("Location permission is needed to record GPS rides.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleGpxIntent(intent)

        val permissionsToRequest = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        permissionLauncher.launch(permissionsToRequest.toTypedArray())

        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val isDarkTheme = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            VeloTheme(darkTheme = isDarkTheme) {
                DisposableEffect(isDarkTheme) {
                    val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                    insetsController.isAppearanceLightStatusBars = !isDarkTheme
                    insetsController.isAppearanceLightNavigationBars = !isDarkTheme
                    onDispose { }
                }

                val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                val unitSystem by viewModel.unitSystem.collectAsStateWithLifecycle()
                val rideStatus by viewModel.rideStatus.collectAsStateWithLifecycle()
                val speedSource by viewModel.speedSource.collectAsStateWithLifecycle()
                val wheelCircumferenceMm by viewModel.wheelCircumferenceMm.collectAsStateWithLifecycle()
                val pairedBleDevices by viewModel.pairedBleDevices.collectAsStateWithLifecycle()
                val cockpitTiles by viewModel.cockpitTiles.collectAsStateWithLifecycle()
                val cockpitTileSources by viewModel.cockpitTileSources.collectAsStateWithLifecycle()
                val isMockSimulatorEnabled by viewModel.isMockSimulatorEnabled.collectAsStateWithLifecycle()
                val isKeepScreenOn by viewModel.isKeepScreenOn.collectAsStateWithLifecycle()
                val isAutoPauseEnabled by viewModel.isAutoPauseEnabled.collectAsStateWithLifecycle()
                val discoveredSensors by viewModel.discoveredSensors.collectAsStateWithLifecycle()
                val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
                val isWearOsCompanionInstalled by viewModel.isWearOsCompanionInstalled.collectAsStateWithLifecycle()
                val isWearOsConnected by viewModel.isWearOsConnected.collectAsStateWithLifecycle()
                val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
                val completedRide by viewModel.completedRide.collectAsStateWithLifecycle()
                val saveRideState by viewModel.saveRideState.collectAsStateWithLifecycle()
                val healthConnectConfig by viewModel.healthConnectConfig.collectAsStateWithLifecycle()
                val healthConnectAvailability by viewModel.healthConnectAvailability.collectAsStateWithLifecycle()
                val isHealthConnectAuthorized by viewModel.isHealthConnectAuthorized.collectAsStateWithLifecycle()
                val savedRoutes by viewModel.savedRoutes.collectAsStateWithLifecycle()
                val previewRoute by viewModel.previewRoute.collectAsStateWithLifecycle()
                val activeRoute by viewModel.activeRoute.collectAsStateWithLifecycle()
                val navigationState by viewModel.navigationState.collectAsStateWithLifecycle()

                LaunchedEffect(errorMessage) {
                    errorMessage?.let { msg ->
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                    }
                }

                DisposableEffect(isKeepScreenOn) {
                    if (isKeepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                MainScreen(
                    errorMessage = errorMessage,
                    onDismissError = { viewModel.clearError() },
                    telemetry = telemetry,
                    themeMode = themeMode,
                    onThemeModeChange = { viewModel.onThemeModeChange(it) },
                    unitSystem = unitSystem,
                    speedSource = speedSource,
                    wheelCircumferenceMm = wheelCircumferenceMm,
                    pairedBleDevices = pairedBleDevices,
                    cockpitTiles = cockpitTiles,
                    cockpitTileSources = cockpitTileSources,
                    rideStatus = rideStatus,
                    isMockSimulatorEnabled = isMockSimulatorEnabled,
                    isKeepScreenOn = isKeepScreenOn,
                    isEmulator = viewModel.isEmulator,
                    discoveredSensors = discoveredSensors,
                    isScanning = isScanning,
                    isWearOsCompanionInstalled = isWearOsCompanionInstalled,
                    isWearOsConnected = isWearOsConnected,
                    onInstallWearOsCompanion = { viewModel.onInstallWearOsCompanion() },
                    onStartScan = { viewModel.startSensorScan() },
                    onPairSensor = { viewModel.pairSensor(it) },
                    onUnpairSensor = { viewModel.unpairSensor(it) },
                    onUpdateSensorTypes = { address, types -> viewModel.updateSensorEnabledTypes(address, types) },
                    onTileConfigured = { slot, metric, sourceId -> viewModel.onTileConfigured(slot, metric, sourceId) },
                    onSpeedSourceChange = { viewModel.onSpeedSourceChange(it) },
                    onWheelCircumferenceChange = { viewModel.onWheelCircumferenceChange(it) },
                    onUnitSystemChange = { viewModel.onUnitSystemChange(it) },
                    onMockSimulatorChange = { viewModel.onMockSimulatorChange(it) },
                    isAutoPauseEnabled = isAutoPauseEnabled,
                    onAutoPauseChange = { viewModel.onAutoPauseChange(it) },
                    onKeepScreenOnChange = { viewModel.onKeepScreenOnChange(it) },
                    onStartClick = { viewModel.onStartClick() },
                    onPauseClick = { viewModel.onPauseClick() },
                    onResumeClick = { viewModel.onResumeClick() },
                    onFinishClick = { viewModel.onFinishClick() },
                    onResetClick = { viewModel.onResetClick() },
                    completedRide = completedRide,
                    saveRideState = saveRideState,
                    healthConnectPermissions = viewModel.healthConnectPermissions,
                    healthConnectConfig = healthConnectConfig,
                    healthConnectAvailability = healthConnectAvailability,
                    isHealthConnectAuthorized = isHealthConnectAuthorized,
                    onSaveTripClick = { viewModel.onSaveRideClick() },
                    onHealthConnectPermissionsResult = { viewModel.onHealthConnectPermissionsResult(it) },
                    onSaveLocallyOnly = { viewModel.onSaveLocallyOnly() },
                    onDismissSaveDialog = { viewModel.onDismissSaveDialog() },
                    onUpdateHealthConnectConfig = { viewModel.onUpdateHealthConnectConfig(it) },
                    onRefreshHealthConnectStatus = { viewModel.refreshHealthConnectStatus() },
                    onToggleHealthConnectSyncEnabled = { viewModel.setHealthConnectSyncEnabled(it) },
                    activeRoute = activeRoute,
                    previewRoute = previewRoute,
                    savedRoutes = savedRoutes,
                    navigationState = navigationState,
                    onImportGpxUri = { viewModel.onImportGpxUri(it) },
                    onSelectSavedRouteForPreview = { viewModel.onSelectSavedRouteForPreview(it) },
                    onLoadSampleRouteForPreview = { viewModel.onLoadSampleRouteForPreview() },
                    onConfirmPreviewRoute = { viewModel.onConfirmPreviewRoute() },
                    onCancelPreviewRoute = { viewModel.onCancelPreviewRoute() },
                    onClearActiveRoute = { viewModel.onClearActiveRoute() },
                    onDeleteSavedRoute = { viewModel.onDeleteSavedRoute(it) }
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleGpxIntent(intent)
    }

    private fun handleGpxIntent(incomingIntent: android.content.Intent?) {
        val uri = incomingIntent?.data ?: return
        viewModel.onImportGpxUri(uri)
    }
}

