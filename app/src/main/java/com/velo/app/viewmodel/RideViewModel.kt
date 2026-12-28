@file:Suppress("TooManyFunctions")

package com.velo.app.viewmodel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.velo.app.VeloApplication
import com.velo.app.data.PairedBleDevice
import com.velo.app.data.RideRepository
import com.velo.app.data.SettingsRepository
import com.velo.app.data.export.RideStorageManager
import com.velo.app.health.HealthConnectAvailability
import com.velo.app.health.HealthConnectManager
import com.velo.app.model.CompletedRide
import com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM
import com.velo.app.model.HealthConnectConfig
import com.velo.app.model.MetricType
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import com.velo.app.sensors.DiscoveredSensor
import com.velo.app.service.RideTrackingService
import com.velo.app.util.isRunningOnEmulator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import android.net.Uri
import com.velo.app.data.gpx.DefaultRouteRepository
import com.velo.app.data.gpx.GpxParser
import com.velo.app.data.gpx.LocalUriGpxRouteSource
import com.velo.app.data.gpx.RouteNavigationEngine
import com.velo.app.data.gpx.RouteRepository
import com.velo.app.model.PastRideSummary
import com.velo.app.model.ShareableRideFile
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxRouteSummary
import com.velo.app.model.gpx.RouteNavigationState
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.File

private const val TAG = "RideViewModel"

sealed interface SaveRideState {
    object Idle : SaveRideState
    object Saving : SaveRideState
    data class Success(val message: String) : SaveRideState
    data class Error(val message: String) : SaveRideState
    object NeedsHealthConnectPermission : SaveRideState
}

sealed interface PastRideDetailState {
    data object Closed : PastRideDetailState
    data class Loading(val rideId: String) : PastRideDetailState
    data class Content(val ride: CompletedRide, val route: GpxRoute?) : PastRideDetailState
    data class Error(val message: String) : PastRideDetailState
}

data class PastRideSharePayload(
    val ride: CompletedRide,
    val shareFile: ShareableRideFile
)

sealed interface PastRideShareState {
    data object Closed : PastRideShareState
    data class Preparing(val rideId: String) : PastRideShareState
    data class Ready(
        val payload: PastRideSharePayload,
        val isSyncingHealthConnect: Boolean = false,
        val healthConnectStatusMessage: String? = null,
        val isHealthConnectError: Boolean = false
    ) : PastRideShareState
}

class RideViewModel @JvmOverloads constructor(
    application: Application,
    private val settingsRepository: SettingsRepository,
    private val rideRepository: RideRepository,
    private val routeRepository: RouteRepository = (application as? VeloApplication)?.routeRepository
        ?: DefaultRouteRepository(
            File(application.filesDir, "routes"),
            LocalUriGpxRouteSource(application.contentResolver)
        ),
    private val healthConnectManager: HealthConnectManager = HealthConnectManager(
        application,
        (application as? VeloApplication)?.telemetryLogger ?: com.velo.app.telemetry.NoOpTelemetryLogger
    ),
    private val rideStorageManager: RideStorageManager = (application as? VeloApplication)?.rideStorageManager
        ?: RideStorageManager(application)
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        settingsRepository = (application as VeloApplication).settingsRepository,
        rideRepository = (application as VeloApplication).rideRepository,
        routeRepository = (application as VeloApplication).routeRepository,
        rideStorageManager = (application as VeloApplication).rideStorageManager
    )

    val savedRoutes: StateFlow<List<GpxRouteSummary>> = routeRepository.savedRoutes
    val previewRoute: StateFlow<GpxRoute?> = routeRepository.previewRoute
    val activeRoute: StateFlow<GpxRoute?> = routeRepository.activeRoute

    val pastRides: StateFlow<List<PastRideSummary>> = rideStorageManager.savedRides

    private val _pastRideDetailState = MutableStateFlow<PastRideDetailState>(PastRideDetailState.Closed)
    val pastRideDetailState: StateFlow<PastRideDetailState> = _pastRideDetailState.asStateFlow()

    private val _pastRideShareState = MutableStateFlow<PastRideShareState>(PastRideShareState.Closed)
    val pastRideShareState: StateFlow<PastRideShareState> = _pastRideShareState.asStateFlow()

    init {
        rideRepository.attachRouteRepository(routeRepository)
    }

    val navigationState: StateFlow<RouteNavigationState?> = rideRepository.telemetry
        .map { it.navigationState }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun onImportGpxUri(uri: Uri) {
        viewModelScope.launch {
            routeRepository.importAndPreviewRoute(uri).onFailure { error ->
                Log.e(TAG, "Failed to import GPX from $uri", error)
                reportError("Failed to import GPX: ${error.message}")
            }
        }
    }

    suspend fun importKomootRoute(urlOrText: String): Result<GpxRoute> {
        val result = routeRepository.importAndPreviewKomootUrl(urlOrText)
        result.onFailure { error ->
            Log.e(TAG, "Failed to import Komoot route from $urlOrText", error)
            reportError("Failed to import Komoot tour: ${error.message}")
        }
        return result
    }

    fun onImportKomootUrl(urlOrText: String) {
        viewModelScope.launch {
            importKomootRoute(urlOrText)
        }
    }

    fun onSelectSavedRouteForPreview(routeId: String) {
        viewModelScope.launch {
            routeRepository.selectSavedRouteForPreview(routeId).onFailure { error ->
                Log.e(TAG, "Failed to load saved route $routeId", error)
                reportError("Failed to load route: ${error.message}")
            }
        }
    }

    fun onConfirmPreviewRoute() {
        routeRepository.confirmPreviewRoute()
    }

    fun onCancelPreviewRoute() {
        routeRepository.cancelPreview()
    }

    fun onClearActiveRoute() {
        routeRepository.clearActiveRoute()
    }

    fun onDeleteSavedRoute(routeId: String) {
        viewModelScope.launch {
            routeRepository.deleteSavedRoute(routeId)
        }
    }

    fun onLoadSampleRouteForPreview() {
        viewModelScope.launch {
            val sample = com.velo.app.data.gpx.SampleGpxRoutes.galibierLoop()
            routeRepository.saveRoute(sample)
            routeRepository.setPreviewRoute(sample)
        }
    }

    val isEmulator: Boolean = isRunningOnEmulator()

    val completedRide: StateFlow<CompletedRide?> = rideRepository.lastCompletedRide

    val healthConnectConfig: StateFlow<HealthConnectConfig> = settingsRepository.healthConnectConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthConnectConfig())

    private val _healthConnectAvailability = MutableStateFlow(HealthConnectAvailability.NOT_SUPPORTED)
    val healthConnectAvailability: StateFlow<HealthConnectAvailability> = _healthConnectAvailability.asStateFlow()

    private val _isHealthConnectAuthorized = MutableStateFlow(false)
    val isHealthConnectAuthorized: StateFlow<Boolean> = _isHealthConnectAuthorized.asStateFlow()

    val healthConnectPermissions: Set<String>
        get() = healthConnectManager.permissionsForConfig(healthConnectConfig.value)

    private val _saveRideState = MutableStateFlow<SaveRideState>(SaveRideState.Idle)
    val saveRideState: StateFlow<SaveRideState> = _saveRideState.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = settingsRepository.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.DARK)

    val unitSystem: StateFlow<UnitSystem> = settingsRepository.unitSystemFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), settingsRepository.defaultUnitSystem)

    val speedSource: StateFlow<SpeedSource> = settingsRepository.speedSourceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SpeedSource.AUTO)

    val wheelCircumferenceMm: StateFlow<Int> = settingsRepository.wheelCircumferenceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DEFAULT_WHEEL_CIRCUMFERENCE_MM)

    val pairedBleDevices: StateFlow<List<PairedBleDevice>> = settingsRepository.pairedBleDevicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cockpitTiles: StateFlow<List<MetricType>> = settingsRepository.cockpitTilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsRepository.DEFAULT_TILES)

    val cockpitTileSources: StateFlow<Map<Int, String>> = settingsRepository.cockpitTileSourcesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val isMockSimulatorEnabled: StateFlow<Boolean> = settingsRepository.isMockSimulatorEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isKeepScreenOn: StateFlow<Boolean> = settingsRepository.isKeepScreenOnEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isAutoPauseEnabled: StateFlow<Boolean> = settingsRepository.isAutoPauseEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val rideStatus: StateFlow<RideStatus> = rideRepository.rideStatus
    val telemetry: StateFlow<RideTelemetry> = rideRepository.telemetry
    val discoveredSensors: StateFlow<List<DiscoveredSensor>> = rideRepository.discoveredSensors
    val isScanning: StateFlow<Boolean> = rideRepository.isScanning
    val connectedBleDeviceAddresses: StateFlow<Set<String>> = rideRepository.connectedBleDeviceAddresses
    val isWearOsCompanionInstalled: StateFlow<Boolean> = rideRepository.isWearOsCompanionInstalled
    val isWearOsConnected: StateFlow<Boolean> = rideRepository.isWearOsConnected
    val errorMessage: StateFlow<String?> = rideRepository.errorMessage

    init {
        viewModelScope.launch(Dispatchers.Default) {
            settingsRepository.healthConnectConfigFlow.collect { config ->
                refreshHealthConnectStatus(config)
            }
        }
    }

    fun refreshHealthConnectStatus(config: HealthConnectConfig = healthConnectConfig.value) {
        viewModelScope.launch(Dispatchers.Default) {
            val availability = healthConnectManager.getAvailability()
            _healthConnectAvailability.value = availability
            _isHealthConnectAuthorized.value = if (availability == HealthConnectAvailability.AVAILABLE) {
                healthConnectManager.hasRequiredPermissions(config)
            } else {
                false
            }
        }
    }

    fun onUpdateHealthConnectConfig(transform: (HealthConnectConfig) -> HealthConnectConfig) {
        viewModelScope.launch {
            settingsRepository.updateHealthConnectConfig(transform)
        }
    }

    fun setHealthConnectSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateHealthConnectConfig {
                it.copy(
                    isSyncEnabled = enabled,
                    hasDismissedInvite = if (enabled) false else it.hasDismissedInvite
                )
            }
        }
    }

    fun onHealthConnectConnectedFromSettings() {
        setHealthConnectSyncEnabled(true)
        refreshHealthConnectStatus()
    }

    fun reportError(message: String) {
        rideRepository.reportError(message)
    }

    fun clearError() {
        rideRepository.clearError()
    }

    fun onInstallWearOsCompanion() {
        rideRepository.installWearOsCompanion()
    }

    fun startSensorScan() {
        rideRepository.startSensorScan()
    }

    fun stopSensorScan() {
        rideRepository.stopSensorScan()
    }

    fun pairSensor(sensor: DiscoveredSensor) {
        rideRepository.pairSensor(sensor)
    }

    fun updateSensorEnabledTypes(address: String, types: Set<SensorDataType>) {
        rideRepository.updateSensorEnabledTypes(address, types)
    }

    fun unpairSensor(address: String) {
        rideRepository.unpairSensor(address)
    }

    fun connectSensor(address: String) {
        rideRepository.connectSensor(address)
    }

    fun disconnectSensor(address: String) {
        rideRepository.disconnectSensor(address)
    }

    fun reconnectPairedSensors() {
        rideRepository.reconnectPairedSensors()
    }

    fun onTileConfigured(slotIndex: Int, metricType: MetricType, sourceId: String?) {
        viewModelScope.launch {
            settingsRepository.setCockpitTile(slotIndex, metricType, sourceId)
        }
    }

    fun onSpeedSourceChange(speedSource: SpeedSource) {
        viewModelScope.launch {
            settingsRepository.setSpeedSource(speedSource)
        }
    }

    fun onWheelCircumferenceChange(circumferenceMm: Int) {
        viewModelScope.launch {
            settingsRepository.setWheelCircumference(circumferenceMm)
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(), Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            getApplication(), Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun onStartClick() {
        val useSim = isMockSimulatorEnabled.value
        if (!useSim && !hasLocationPermission()) {
            rideRepository.reportError("Location permission is required to track a ride.")
            return
        }
        rideRepository.clearError()
        rideRepository.startRide(useSim)
        sendServiceAction(RideTrackingService.ACTION_START)
    }

    fun onPauseClick() {
        rideRepository.pauseRide()
        sendServiceAction(RideTrackingService.ACTION_PAUSE)
    }

    fun onResumeClick() {
        val useSim = isMockSimulatorEnabled.value
        if (!useSim && !hasLocationPermission()) {
            rideRepository.reportError("Location permission is required to track a ride.")
            return
        }
        rideRepository.clearError()
        rideRepository.resumeRide(useSim)
        sendServiceAction(RideTrackingService.ACTION_RESUME)
    }

    fun onFinishClick() {
        rideRepository.finishRide()
        sendServiceAction(RideTrackingService.ACTION_STOP)
    }

    fun onResetClick() {
        _saveRideState.value = SaveRideState.Idle
        rideRepository.resetRide()
        sendServiceAction(RideTrackingService.ACTION_STOP)
    }

    fun onSaveRideClick() {
        val ride = completedRide.value ?: return
        val config = healthConnectConfig.value
        if (!config.isSyncEnabled || config.hasDismissedInvite) {
            saveGpxLocallyOnly(ride, "Saved locally as GPX")
            return
        }
        if (healthConnectManager.getAvailability() == HealthConnectAvailability.AVAILABLE) {
            viewModelScope.launch {
                val hasPermissions = healthConnectManager.hasRequiredPermissions(config)
                _isHealthConnectAuthorized.value = hasPermissions
                if (hasPermissions) {
                    performSaveAndUpload(ride, config)
                } else {
                    _saveRideState.value = SaveRideState.NeedsHealthConnectPermission
                }
            }
        } else {
            saveGpxLocallyOnly(ride, "Saved locally as GPX (Health Connect unavailable)")
        }
    }

    fun onHealthConnectPermissionsResult(granted: Boolean) {
        refreshHealthConnectStatus()
        val ride = completedRide.value
        if (granted && ride != null) {
            viewModelScope.launch {
                settingsRepository.updateHealthConnectConfig {
                    it.copy(isSyncEnabled = true, hasDismissedInvite = false)
                }
                val activeConfig = healthConnectConfig.value.copy(
                    isSyncEnabled = true,
                    hasDismissedInvite = false
                )
                performSaveAndUpload(ride, activeConfig)
            }
        } else if (!granted) {
            _saveRideState.value = SaveRideState.Idle
        }
    }

    fun onSaveLocallyOnly() {
        val ride = completedRide.value ?: return
        viewModelScope.launch {
            settingsRepository.updateHealthConnectConfig {
                it.copy(isSyncEnabled = false, hasDismissedInvite = true)
            }
        }
        saveGpxLocallyOnly(ride, "Saved locally as GPX")
    }

    private fun saveGpxLocallyOnly(ride: CompletedRide, successMessage: String) {
        _saveRideState.value = SaveRideState.Saving
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                rideStorageManager.saveRideAsGpx(ride)
            }
            if (file != null) {
                _saveRideState.value = SaveRideState.Success(successMessage)
            } else {
                _saveRideState.value = SaveRideState.Error("Failed to save ride locally")
            }
        }
    }

    fun onDismissSaveDialog() {
        if (_saveRideState.value is SaveRideState.NeedsHealthConnectPermission) {
            _saveRideState.value = SaveRideState.Idle
        }
    }

    private fun performSaveAndUpload(
        ride: CompletedRide,
        config: HealthConnectConfig = healthConnectConfig.value
    ) {
        _saveRideState.value = SaveRideState.Saving
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                rideStorageManager.saveRideAsGpx(ride)
            }
            val result = healthConnectManager.uploadRide(ride, config)
            if (result.isSuccess) {
                _saveRideState.value = SaveRideState.Success("Saved to Health Connect & GPX!")
            } else {
                val errorMsg = result.exceptionOrNull()?.localizedMessage ?: "Failed to upload to Health Connect"
                _saveRideState.value = SaveRideState.Error(errorMsg)
            }
        }
    }

    fun refreshPastRides() {
        viewModelScope.launch(Dispatchers.IO) {
            rideStorageManager.refreshRides()
        }
    }

    fun onSelectPastRide(rideId: String) {
        _pastRideDetailState.value = PastRideDetailState.Loading(rideId)
        viewModelScope.launch(Dispatchers.Default) {
            val ride = rideStorageManager.loadCompletedRide(rideId)
            if (ride == null) {
                _pastRideDetailState.value = PastRideDetailState.Error("Unable to load ride")
                return@launch
            }
            val route = if (ride.locationPoints.size >= 2) {
                val rawPoints = ride.locationPoints.map { pt ->
                    GpxParser.RawGpxPoint(
                        latitude = pt.latitude,
                        longitude = pt.longitude,
                        elevationMeters = pt.altitudeMeters
                    )
                }
                GpxParser.buildRouteFromPoints(
                    rawPoints = rawPoints,
                    name = ride.title,
                    sourceType = "RECORDED_RIDE",
                    routeId = ride.id
                )
            } else {
                null
            }
            _pastRideDetailState.value = PastRideDetailState.Content(ride = ride, route = route)
        }
    }

    fun onClosePastRideDetail() {
        _pastRideDetailState.value = PastRideDetailState.Closed
    }

    fun onDeletePastRide(rideId: String) {
        viewModelScope.launch(Dispatchers.Default) {
            val deleted = rideStorageManager.deleteRide(rideId)
            if (!deleted) {
                reportError("Failed to delete ride")
            }
            val activeDetailRideId = when (val detail = _pastRideDetailState.value) {
                is PastRideDetailState.Content -> detail.ride.id
                is PastRideDetailState.Loading -> detail.rideId
                else -> null
            }
            if (activeDetailRideId == rideId) {
                _pastRideDetailState.value = PastRideDetailState.Closed
            }
            val activeShareRideId = when (val shareState = _pastRideShareState.value) {
                is PastRideShareState.Ready -> shareState.payload.ride.id
                is PastRideShareState.Preparing -> shareState.rideId
                is PastRideShareState.Closed -> null
            }
            if (activeShareRideId == rideId) {
                _pastRideShareState.value = PastRideShareState.Closed
            }
        }
    }

    fun onOpenPastRideShare(rideId: String) {
        _pastRideShareState.value = PastRideShareState.Preparing(rideId)
        viewModelScope.launch(Dispatchers.Default) {
            val loadedFromDetail = (_pastRideDetailState.value as? PastRideDetailState.Content)
                ?.ride
                ?.takeIf { it.id == rideId }
            val ride = loadedFromDetail ?: rideStorageManager.loadCompletedRide(rideId)
            if (ride == null) {
                _pastRideShareState.value = PastRideShareState.Closed
                reportError("Unable to load ride for sharing")
                return@launch
            }
            val shareFile = rideStorageManager.prepareShareFile(ride)
            if (shareFile == null) {
                _pastRideShareState.value = PastRideShareState.Closed
                reportError("Failed to prepare ride file")
                return@launch
            }
            _pastRideShareState.value = PastRideShareState.Ready(
                payload = PastRideSharePayload(ride = ride, shareFile = shareFile)
            )
        }
    }

    fun onDismissPastRideShare() {
        _pastRideShareState.value = PastRideShareState.Closed
    }

    fun onSyncPastRideToHealthConnect(ride: CompletedRide) {
        val currentReady = _pastRideShareState.value as? PastRideShareState.Ready ?: return
        _pastRideShareState.value = currentReady.copy(
            isSyncingHealthConnect = true,
            healthConnectStatusMessage = null,
            isHealthConnectError = false
        )
        viewModelScope.launch(Dispatchers.Default) {
            val availability = healthConnectManager.getAvailability()
            if (availability != HealthConnectAvailability.AVAILABLE) {
                updateShareHealthStatus(
                    rideId = ride.id,
                    message = "Health Connect is not available on this device.",
                    isError = true
                )
                return@launch
            }
            val activeConfig = healthConnectConfig.value.copy(isSyncEnabled = true)
            val hasPerms = healthConnectManager.hasRequiredPermissions(activeConfig)
            if (!hasPerms) {
                updateShareHealthStatus(
                    rideId = ride.id,
                    message = "Grant Health Connect permissions in Settings to sync with Strava.",
                    isError = true
                )
                return@launch
            }
            val result = healthConnectManager.uploadRide(ride, activeConfig)
            if (result.isSuccess) {
                updateShareHealthStatus(
                    rideId = ride.id,
                    message = "Synced to Health Connect. Strava imports rides when linked.",
                    isError = false
                )
            } else {
                val msg = result.exceptionOrNull()?.localizedMessage ?: "Failed to sync to Health Connect"
                updateShareHealthStatus(rideId = ride.id, message = msg, isError = true)
            }
        }
    }

    private fun updateShareHealthStatus(rideId: String, message: String, isError: Boolean) {
        val state = _pastRideShareState.value
        if (state is PastRideShareState.Ready && state.payload.ride.id == rideId) {
            _pastRideShareState.value = state.copy(
                isSyncingHealthConnect = false,
                healthConnectStatusMessage = message,
                isHealthConnectError = isError
            )
        }
    }

    fun onThemeModeChange(themeMode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(themeMode)
        }
    }

    fun onUnitSystemChange(unitSystem: UnitSystem) {
        viewModelScope.launch {
            settingsRepository.setUnitSystem(unitSystem)
        }
    }

    fun onMockSimulatorChange(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setMockSimulatorEnabled(enabled)
            if (rideStatus.value == RideStatus.RECORDING) {
                rideRepository.startRide(enabled)
            }
        }
    }

    fun onKeepScreenOnChange(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setKeepScreenOnEnabled(enabled)
        }
    }

    fun onAutoPauseChange(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoPauseEnabled(enabled)
        }
    }

    private fun sendServiceAction(action: String) {
        val intent = Intent(getApplication(), RideTrackingService::class.java).apply {
            this.action = action
        }
        try {
            if (action == RideTrackingService.ACTION_START) {
                ContextCompat.startForegroundService(getApplication(), intent)
            } else {
                getApplication<Application>().startService(intent)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting service for action $action", e)
            val msg = e.localizedMessage ?: "Missing required permissions"
            rideRepository.reportError("Permission denied: $msg")
        } catch (e: IllegalStateException) {
            Log.e(TAG, "IllegalStateException starting service for action $action", e)
            val msg = e.localizedMessage ?: "Not allowed"
            rideRepository.reportError("Cannot start service in background: $msg")
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "IllegalArgumentException starting service for action $action", e)
            val msg = e.localizedMessage ?: "Invalid service arguments"
            rideRepository.reportError("Unable to start tracking service: $msg")
        }
    }
}
