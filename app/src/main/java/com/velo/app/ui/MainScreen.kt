@file:Suppress("LongMethod", "LongParameterList", "FunctionNaming", "MagicNumber", "CyclomaticComplexMethod")

package com.velo.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.PermissionController
import com.velo.app.data.PairedBleDevice
import com.velo.app.data.SettingsRepository
import com.velo.app.health.HealthConnectAvailability
import com.velo.app.model.CompletedRide
import com.velo.app.model.HealthConnectConfig
import com.velo.app.model.MetricType
import com.velo.app.model.PastRideSummary
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxRouteSummary
import com.velo.app.model.gpx.RouteNavigationState
import com.velo.app.sensors.DiscoveredSensor
import com.velo.app.ui.dashboard.RideDashboardScreen
import com.velo.app.ui.rides.PastRidesPage
import com.velo.app.ui.rides.RideShareLauncher
import com.velo.app.ui.settings.SensorPairingDialog
import com.velo.app.ui.settings.SettingsScreen
import com.velo.app.ui.summary.HealthConnectInviteDialog
import com.velo.app.ui.summary.RideSummaryScreen
import com.velo.app.viewmodel.PastRideDetailState
import com.velo.app.viewmodel.PastRideShareState
import com.velo.app.viewmodel.SaveRideState
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
    telemetry: RideTelemetry,
    themeMode: ThemeMode = ThemeMode.DARK,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    unitSystem: UnitSystem,
    speedSource: SpeedSource,
    wheelCircumferenceMm: Int,
    pairedBleDevices: List<PairedBleDevice>,
    cockpitTiles: List<MetricType> = SettingsRepository.DEFAULT_TILES,
    cockpitTileSources: Map<Int, String> = emptyMap(),
    rideStatus: RideStatus,
    isMockSimulatorEnabled: Boolean,
    isKeepScreenOn: Boolean,
    isAutoPauseEnabled: Boolean = true,
    isEmulator: Boolean,
    errorMessage: String? = null,
    onDismissError: () -> Unit = {},
    onUnitSystemChange: (UnitSystem) -> Unit,
    onSpeedSourceChange: (SpeedSource) -> Unit,
    onWheelCircumferenceChange: (Int) -> Unit,
    onUnpairSensor: (String) -> Unit,
    onUpdateSensorTypes: (address: String, types: Set<SensorDataType>) -> Unit,
    onTileConfigured: (slotIndex: Int, metricType: MetricType, sourceId: String?) -> Unit,
    onMockSimulatorChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onAutoPauseChange: (Boolean) -> Unit = {},
    discoveredSensors: List<DiscoveredSensor>,
    isScanning: Boolean,
    isWearOsCompanionInstalled: Boolean = false,
    isWearOsConnected: Boolean = false,
    onInstallWearOsCompanion: () -> Unit = {},
    onStartScan: () -> Unit,
    onPairSensor: (DiscoveredSensor) -> Unit,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onFinishClick: () -> Unit,
    onResetClick: () -> Unit,
    completedRide: CompletedRide? = null,
    saveRideState: SaveRideState = SaveRideState.Idle,
    healthConnectPermissions: Set<String> = emptySet(),
    healthConnectConfig: HealthConnectConfig = HealthConnectConfig(),
    healthConnectAvailability: HealthConnectAvailability = HealthConnectAvailability.NOT_SUPPORTED,
    isHealthConnectAuthorized: Boolean = false,
    onSaveTripClick: () -> Unit = {},
    onHealthConnectPermissionsResult: (Boolean) -> Unit = {},
    onSaveLocallyOnly: () -> Unit = {},
    onDismissSaveDialog: () -> Unit = {},
    onUpdateHealthConnectConfig: ((HealthConnectConfig) -> HealthConnectConfig) -> Unit = {},
    onRefreshHealthConnectStatus: () -> Unit = {},
    onToggleHealthConnectSyncEnabled: (Boolean) -> Unit = { enabled ->
        onUpdateHealthConnectConfig { current ->
            current.copy(
                isSyncEnabled = enabled,
                hasDismissedInvite = if (enabled) false else current.hasDismissedInvite
            )
        }
    },
    modifier: Modifier = Modifier,
    activeRoute: GpxRoute? = null,
    previewRoute: GpxRoute? = null,
    savedRoutes: List<GpxRouteSummary> = emptyList(),
    navigationState: RouteNavigationState? = null,
    onImportGpxUri: (Uri) -> Unit = {},
    onSelectSavedRouteForPreview: (String) -> Unit = {},
    onLoadSampleRouteForPreview: () -> Unit = {},
    onConfirmPreviewRoute: () -> Unit = {},
    onCancelPreviewRoute: () -> Unit = {},
    onClearActiveRoute: () -> Unit = {},
    onDeleteSavedRoute: (String) -> Unit = {},
    onImportKomootUrl: (suspend (String) -> Result<GpxRoute>)? = null,
    pastRides: List<PastRideSummary> = emptyList(),
    pastRideDetailState: PastRideDetailState = PastRideDetailState.Closed,
    pastRideShareState: PastRideShareState = PastRideShareState.Closed,
    onSelectPastRide: (String) -> Unit = {},
    onClosePastRideDetail: () -> Unit = {},
    onDeletePastRide: (String) -> Unit = {},
    onOpenPastRideShare: (String) -> Unit = {},
    onDismissPastRideShare: () -> Unit = {}
) {
    val pagerState = rememberPagerState(
        initialPage = CockpitPage.DASHBOARD.ordinal,
        pageCount = { CockpitPage.entries.size }
    )
    val coroutineScope = rememberCoroutineScope()
    var isDashboardPairingDialogOpen by remember { mutableStateOf(false) }

    val healthConnectLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { grantedPermissions ->
        val hasAll = grantedPermissions.containsAll(healthConnectPermissions)
        onHealthConnectPermissionsResult(hasAll)
    }

    if (saveRideState is SaveRideState.NeedsHealthConnectPermission) {
        HealthConnectInviteDialog(
            onConnectAndSave = {
                onDismissSaveDialog()
                healthConnectLauncher.launch(healthConnectPermissions)
            },
            onSaveLocallyOnly = {
                onDismissSaveDialog()
                onSaveLocallyOnly()
            },
            onDismiss = onDismissSaveDialog
        )
    }

    if (isDashboardPairingDialogOpen) {
        SensorPairingDialog(
            discoveredSensors = discoveredSensors,
            isScanning = isScanning,
            onSensorSelected = { sensor ->
                onPairSensor(sensor)
                isDashboardPairingDialogOpen = false
            },
            onDismiss = { isDashboardPairingDialogOpen = false }
        )
    }

    val context = LocalContext.current
    LaunchedEffect(pastRideShareState) {
        if (pastRideShareState is PastRideShareState.Ready) {
            RideShareLauncher.shareActivityFile(
                context = context,
                shareFile = pastRideShareState.payload.shareFile,
                ride = pastRideShareState.payload.ride,
                unitSystem = unitSystem
            )
            onDismissPastRideShare()
        }
    }

    LaunchedEffect(previewRoute) {
        if (previewRoute != null) {
            isDashboardPairingDialogOpen = false
            if (pagerState.currentPage != CockpitPage.DASHBOARD.ordinal) {
                pagerState.scrollToPage(CockpitPage.DASHBOARD.ordinal)
            }
        }
    }

    val isRideActive = isRideNavigationLocked(rideStatus)
    LaunchedEffect(isRideActive) {
        if (isRideActive) {
            isDashboardPairingDialogOpen = false
            onDismissPastRideShare()
            onClosePastRideDetail()
            if (pagerState.currentPage != CockpitPage.DASHBOARD.ordinal) {
                pagerState.scrollToPage(CockpitPage.DASHBOARD.ordinal)
            }
        }
    }

    BackHandler(
        enabled = pastRideDetailState !is PastRideDetailState.Closed ||
            pagerState.currentPage != CockpitPage.DASHBOARD.ordinal
    ) {
        if (pastRideDetailState !is PastRideDetailState.Closed &&
            pagerState.currentPage == CockpitPage.PAST_RIDES.ordinal
        ) {
            onClosePastRideDetail()
        } else {
            coroutineScope.launch {
                pagerState.animateScrollToPage(CockpitPage.DASHBOARD.ordinal)
            }
        }
    }

    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val mainBackgroundColor = if (isDark) Color(0xFF000000) else MaterialTheme.colorScheme.background

    HorizontalPager(
        state = pagerState,
        userScrollEnabled = !isRideActive && previewRoute == null && pastRideDetailState is PastRideDetailState.Closed,
        modifier = modifier
            .fillMaxSize()
            .background(mainBackgroundColor)
    ) { page ->
        when (page) {
            CockpitPage.SETTINGS.ordinal -> SettingsScreen(
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                unitSystem = unitSystem,
                onUnitSystemChange = onUnitSystemChange,
                speedSource = speedSource,
                onSpeedSourceChange = onSpeedSourceChange,
                wheelCircumferenceMm = wheelCircumferenceMm,
                onWheelCircumferenceChange = onWheelCircumferenceChange,
                pairedBleDevices = pairedBleDevices,
                onUnpairSensor = onUnpairSensor,
                onUpdateSensorTypes = onUpdateSensorTypes,
                isMockSimulatorEnabled = isMockSimulatorEnabled,
                onMockSimulatorChange = onMockSimulatorChange,
                isKeepScreenOn = isKeepScreenOn,
                onKeepScreenOnChange = onKeepScreenOnChange,
                isAutoPauseEnabled = isAutoPauseEnabled,
                onAutoPauseChange = onAutoPauseChange,
                discoveredSensors = discoveredSensors,
                isScanning = isScanning,
                isWearOsCompanionInstalled = isWearOsCompanionInstalled,
                isWearOsConnected = isWearOsConnected,
                onInstallWearOsCompanion = onInstallWearOsCompanion,
                onStartScan = onStartScan,
                onPairSensor = onPairSensor,
                isCadenceConnected = telemetry.isBleCadenceConnected,
                isSpeedConnected = telemetry.isBleSpeedConnected,
                isHeartRateConnected = telemetry.isHeartRateConnected,
                isPowerConnected = telemetry.isBlePowerConnected,
                isEmulator = isEmulator,
                healthConnectConfig = healthConnectConfig,
                healthConnectAvailability = healthConnectAvailability,
                isHealthConnectAuthorized = isHealthConnectAuthorized,
                onUpdateHealthConnectConfig = onUpdateHealthConnectConfig,
                onRefreshHealthConnectStatus = onRefreshHealthConnectStatus,
                onToggleHealthConnectSyncEnabled = onToggleHealthConnectSyncEnabled,
                onBackClick = {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(CockpitPage.DASHBOARD.ordinal)
                    }
                }
            )
            CockpitPage.DASHBOARD.ordinal -> {
                if (rideStatus == RideStatus.FINISHED && previewRoute == null) {
                    RideSummaryScreen(
                        ride = completedRide,
                        unitSystem = unitSystem,
                        saveRideState = saveRideState,
                        onSaveTripClick = onSaveTripClick,
                        onNewTripClick = onResetClick
                    )
                } else {
                    RideDashboardScreen(
                        telemetry = telemetry,
                        unitSystem = unitSystem,
                        rideStatus = rideStatus,
                        cockpitTiles = cockpitTiles,
                        cockpitTileSources = cockpitTileSources,
                        pairedDevices = pairedBleDevices,
                        isWearOsConnected = isWearOsConnected,
                        onAddSensorsClick = {
                            onStartScan()
                            isDashboardPairingDialogOpen = true
                        },
                        errorMessage = errorMessage,
                        onDismissError = onDismissError,
                        onTileConfigured = onTileConfigured,
                        onStartClick = onStartClick,
                        onPauseClick = onPauseClick,
                        onResumeClick = onResumeClick,
                        onFinishClick = onFinishClick,
                        onResetClick = onResetClick,
                        activeRoute = activeRoute,
                        previewRoute = previewRoute,
                        savedRoutes = savedRoutes,
                        navigationState = navigationState,
                        onImportGpxUri = onImportGpxUri,
                        onSelectSavedRoute = onSelectSavedRouteForPreview,
                        onLoadSampleRoute = onLoadSampleRouteForPreview,
                        onDeleteSavedRoute = onDeleteSavedRoute,
                        onConfirmPreviewRoute = onConfirmPreviewRoute,
                        onCancelPreviewRoute = onCancelPreviewRoute,
                        onClearActiveRoute = onClearActiveRoute,
                        onInspectActiveRoute = {
                            activeRoute?.let { onSelectSavedRouteForPreview(it.id) }
                        },
                        onImportKomootUrl = onImportKomootUrl
                    )
                }
            }
            CockpitPage.PAST_RIDES.ordinal -> PastRidesPage(
                rides = pastRides,
                detailState = pastRideDetailState,
                unitSystem = unitSystem,
                onBackToDashboard = {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(CockpitPage.DASHBOARD.ordinal)
                    }
                },
                onSelectRide = onSelectPastRide,
                onCloseDetail = onClosePastRideDetail,
                onShareRide = onOpenPastRideShare,
                onDeleteRide = onDeletePastRide
            )
        }
    }
}

internal fun isRideNavigationLocked(rideStatus: RideStatus): Boolean =
    rideStatus == RideStatus.RECORDING || rideStatus == RideStatus.PAUSED
