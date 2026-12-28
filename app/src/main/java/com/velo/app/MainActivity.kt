package com.velo.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.velo.app.data.komoot.KomootUrlParser
import com.velo.app.model.ThemeMode
import com.velo.app.telemetry.ColdBootTelemetry
import com.velo.app.ui.MainScreen
import com.velo.app.ui.settings.PrivacyRationaleDialog
import com.velo.app.ui.theme.VeloTheme
import com.velo.app.viewmodel.RideViewModel

class MainActivity : ComponentActivity() {

    private companion object {
        const val ACTION_SHOW_PERMISSIONS_RATIONALE = "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"
        const val ACTION_VIEW_PERMISSION_USAGE = "android.intent.action.VIEW_PERMISSION_USAGE"
    }

    private val viewModel: RideViewModel by viewModels()
    private var showPrivacyRationale by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!fineGranted && !coarseGranted) {
            viewModel.reportError("Location permission is needed to record GPS rides.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val btConnectGranted = permissions[Manifest.permission.BLUETOOTH_CONNECT] == true
            val btScanGranted = permissions[Manifest.permission.BLUETOOTH_SCAN] == true
            if (btConnectGranted || btScanGranted) {
                viewModel.reconnectPairedSensors()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        val missingPermissions = mutableListOf(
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
        }.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (!showPrivacyRationale && missingPermissions.isNotEmpty()) {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        }

        scheduleColdBootReport()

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

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshHealthConnectStatus()
                            viewModel.refreshPastRides()
                            viewModel.reconnectPairedSensors()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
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
                val connectedBleDeviceAddresses by viewModel.connectedBleDeviceAddresses.collectAsStateWithLifecycle()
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
                val pastRides by viewModel.pastRides.collectAsStateWithLifecycle()
                val pastRideDetailState by viewModel.pastRideDetailState.collectAsStateWithLifecycle()
                val pastRideShareState by viewModel.pastRideShareState.collectAsStateWithLifecycle()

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
                    connectedBleDeviceAddresses = connectedBleDeviceAddresses,
                    isWearOsCompanionInstalled = isWearOsCompanionInstalled,
                    isWearOsConnected = isWearOsConnected,
                    onInstallWearOsCompanion = { viewModel.onInstallWearOsCompanion() },
                    onStartScan = { viewModel.startSensorScan() },
                    onStopScan = { viewModel.stopSensorScan() },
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
                    onDeleteSavedRoute = { viewModel.onDeleteSavedRoute(it) },
                    onImportKomootUrl = { url -> viewModel.importKomootRoute(url) },
                    pastRides = pastRides,
                    pastRideDetailState = pastRideDetailState,
                    pastRideShareState = pastRideShareState,
                    onSelectPastRide = { viewModel.onSelectPastRide(it) },
                    onClosePastRideDetail = { viewModel.onClosePastRideDetail() },
                    onDeletePastRide = { viewModel.onDeletePastRide(it) },
                    onOpenPastRideShare = { viewModel.onOpenPastRideShare(it) },
                    onDismissPastRideShare = { viewModel.onDismissPastRideShare() },
                    onSyncPastRideToHealthConnect = { viewModel.onSyncPastRideToHealthConnect(it) },
                    onRefreshPastRides = { viewModel.refreshPastRides() }
                )

                if (showPrivacyRationale) {
                    PrivacyRationaleDialog(
                        onDismiss = { showPrivacyRationale = false }
                    )
                }
            }
        }
    }

    private fun scheduleColdBootReport() {
        val app = application as? VeloApplication ?: return
        val decorView = window.decorView
        var reported = false
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (reported) return
                reported = true
                decorView.post {
                    if (decorView.viewTreeObserver.isAlive) {
                        decorView.viewTreeObserver.removeOnDrawListener(this)
                    }
                    reportFullyDrawn()
                    val firstFrameMs = (SystemClock.elapsedRealtime() - app.appOnCreateStartMs).coerceAtLeast(0L)
                    app.telemetryLogger.logColdBoot(
                        ColdBootTelemetry(
                            appOnCreateMs = app.appOnCreateDurationMs,
                            timeToFirstFrameMs = firstFrameMs
                        )
                    )
                }
            }
        }
        decorView.viewTreeObserver.addOnDrawListener(listener)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent == null) return

        when (incomingIntent.action) {
            Intent.ACTION_SEND -> handleSendIntent(incomingIntent)
            Intent.ACTION_VIEW -> handleViewIntent(incomingIntent)
            ACTION_SHOW_PERMISSIONS_RATIONALE,
            ACTION_VIEW_PERMISSION_USAGE -> showPrivacyRationale = true
        }
        incomingIntent.action = null
    }

    private fun handleSendIntent(intent: Intent) {
        val type = intent.type
        val isTextType = type == null || type == "text/plain" || type.startsWith("text/")
        if (!isTextType) return

        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
            ?: intent.data?.toString()
            ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.let {
                it.text?.toString() ?: it.uri?.toString()
            }

        if (!sharedText.isNullOrBlank()) {
            viewModel.onImportKomootUrl(sharedText)
        }
    }

    private fun handleViewIntent(intent: Intent) {
        val uri = intent.data ?: return
        val uriString = uri.toString()
        if (KomootUrlParser.parse(uriString) != null) {
            viewModel.onImportKomootUrl(uriString)
        } else {
            viewModel.onImportGpxUri(uri)
        }
    }
}

