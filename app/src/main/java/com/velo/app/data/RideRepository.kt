package com.velo.app.data

import android.location.Location
import android.util.Log
import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.TimedSample
import com.velo.app.model.UnitSystem
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.DiscoveredSensor
import com.velo.app.sensors.LocationMode
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.MockRideSimulator
import com.velo.app.sensors.WearOsManager
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.RideCompletedTelemetry
import com.velo.app.telemetry.TelemetryLogger
import com.velo.shared.WearTelemetry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import androidx.annotation.VisibleForTesting
import com.velo.app.data.gpx.RouteNavigationEngine
import com.velo.app.data.gpx.RouteRepository
import com.velo.app.model.gpx.GpxRoute
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val TAG = "DefaultRideRepository"

interface RideRepository {
    val telemetry: StateFlow<RideTelemetry>
    val rideStatus: StateFlow<RideStatus>
    val lastCompletedRide: StateFlow<CompletedRide?>
    val discoveredSensors: StateFlow<List<DiscoveredSensor>>
    val isScanning: StateFlow<Boolean>
    val connectedBleDeviceAddresses: StateFlow<Set<String>>
    val isWearOsCompanionInstalled: StateFlow<Boolean>
    val isWearOsConnected: StateFlow<Boolean>
    val errorMessage: StateFlow<String?>
    val isAutoPauseEnabled: StateFlow<Boolean>
    val rideStartTime: Long?
    val rideEndTime: Long?
    val pauseStartTime: Long?
    val isAutoPaused: Boolean
    var onPauseReminder: ((hoursPaused: Int) -> Unit)?
    fun reportError(message: String)
    fun clearError()
    fun startRide(useSimulator: Boolean)
    fun pauseRide()
    fun resumeRide(useSimulator: Boolean)
    fun finishRide()
    fun resetRide()
    fun startSensorScan()
    fun stopSensorScan()
    fun pairSensor(sensor: DiscoveredSensor)
    fun updateSensorEnabledTypes(address: String, types: Set<SensorDataType>)
    fun unpairSensor(address: String)
    fun disconnectSensor(address: String)
    fun connectSensor(address: String)
    fun reconnectPairedSensors()
    fun installWearOsCompanion()
    fun setActiveRoute(route: GpxRoute?)
    fun attachRouteRepository(routeRepository: RouteRepository)
}

/**
 * Default implementation of [RideRepository] coordinating sensor telemetry, GPS tracking,
 * wear companion status, and mock simulation.
 *
 * ## Thread-Safety Model & Owning Context
 * - **Serial Pipeline Context ([pipelineDispatcher])**: All asynchronous telemetry streams
 *   ([BleSensorManager.wheelSampleFlow], [LocationTracker.getLocationFlow], [BleSensorManager.powerFlow],
 *   [BleSensorManager.cadenceFlow], heart rate, speed, and timer ticks) are processed sequentially
 *   on a single-threaded serial dispatcher (`Dispatchers.Default.limitedParallelism(1)`). This guarantees
 *   deterministic, non-interleaved updates to the telemetry accumulator and state flows.
 * - **Tracking State Lock ([trackingLock])**: Protects lifecycle job handles ([locationJob],
 *   [speedSensorJob], [timerJob]) and [lastLocation] across external caller threads ([startRide],
 *   [pauseRide], [resumeRide], [finishRide], [resetRide]) and pipeline coroutines.
 * - **Paired Devices Lock ([pairedDevicesLock])**: Protects [lastPairedDevices] cache diffing and
 *   lookup between background settings flow collection and caller thread connection queries.
 * - **Disconnected Sensors Set ([userDisconnectedSensors])**: Thread-safe [ConcurrentHashMap.newKeySet].
 * - **State Flows**: Mutated safely via [MutableStateFlow.update] or [MutableStateFlow.value].
 */
@Suppress("LargeClass", "LongParameterList")
class DefaultRideRepository(
    private val locationTracker: LocationTracker,
    private val bleSensorManager: BleSensorManager,
    private val wearOsManager: WearOsManager,
    private val settingsRepository: SettingsRepository? = null,
    private val accumulator: RideAccumulator = RideAccumulator(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) : RideRepository {

    private val pipelineDispatcher: CoroutineDispatcher =
        scope.coroutineContext[CoroutineDispatcher]?.limitedParallelism(1)
            ?: Dispatchers.Default.limitedParallelism(1)

    private val trackingLock = Any()
    private val pairedDevicesLock = Any()

    private val simulator = MockRideSimulator(scope)
    private val userDisconnectedSensors = ConcurrentHashMap.newKeySet<String>()

    /** Cached mapping of paired BLE devices. Guarded by [pairedDevicesLock]. */
    @Volatile
    private var lastPairedDevices: Map<String, PairedBleDevice> = emptyMap()

    @Volatile
    private var isImperialUnits: Boolean = false

    private fun normalizeAddress(address: String): String = address.trim().uppercase()

    private val _rideStatus = MutableStateFlow(RideStatus.IDLE)
    override val rideStatus: StateFlow<RideStatus> = _rideStatus.asStateFlow()
    private val _lastCompletedRide = MutableStateFlow<CompletedRide?>(null)
    override val lastCompletedRide: StateFlow<CompletedRide?> = _lastCompletedRide.asStateFlow()
    override val isWearOsCompanionInstalled: StateFlow<Boolean> = wearOsManager.isCompanionInstalled
    override val isWearOsConnected: StateFlow<Boolean> = wearOsManager.isConnected

    private val locationPointsBuffer = mutableListOf<RecordedLocationPoint>()
    private val speedSamplesBuffer = mutableListOf<TimedSample<Float>>()
    private val cadenceSamplesBuffer = mutableListOf<TimedSample<Int>>()
    private val powerSamplesBuffer = mutableListOf<TimedSample<Int>>()
    private val heartRateSamplesBuffer = mutableListOf<TimedSample<Int>>()
    private var warmupSeconds = 0L
    private var aerobicSeconds = 0L
    private var cardioSeconds = 0L
    private var peakSeconds = 0L
    private var maxCadenceRpm = 0
    private var maxHeartRateBpm = 0
    private var simulatedGpsTick = 0

    private val navigationEngine = RouteNavigationEngine()
    private val _activeRoute = MutableStateFlow<GpxRoute?>(null)

    override fun setActiveRoute(route: GpxRoute?) {
        _activeRoute.value = route
        simulator.setActiveRoute(route)
        if (route == null) {
            navigationEngine.reset()
            stopPreRideLocation()
        } else if (_rideStatus.value == RideStatus.IDLE && !_useSimulator.value) {
            startPreRideLocation()
        }
    }

    private var routeRepositoryJob: Job? = null
    private val routeAttachLock = Any()

    override fun attachRouteRepository(routeRepository: RouteRepository) {
        synchronized(routeAttachLock) {
            if (routeRepositoryJob?.isActive == true) return
            routeRepositoryJob = scope.launch {
                routeRepository.activeRoute.collect { route ->
                    setActiveRoute(route)
                }
            }
        }
    }

    companion object {
        const val AUTO_PAUSE_SPEED_THRESHOLD_KMH = 1.0f
        const val AUTO_PAUSE_STOPPED_SECONDS_THRESHOLD = 6
        const val AUTO_RESUME_MOVING_SECONDS_THRESHOLD = 3
        const val PAUSE_REMINDER_INTERVAL_SECONDS = 3600L
    }

    private val _isAutoPauseEnabled = MutableStateFlow(true)
    override val isAutoPauseEnabled: StateFlow<Boolean> = _isAutoPauseEnabled.asStateFlow()

    @Volatile
    private var rideStartTimeEpochMs: Long? = null
    override val rideStartTime: Long? get() = rideStartTimeEpochMs

    @Volatile
    private var rideEndTimeEpochMs: Long? = null
    override val rideEndTime: Long? get() = rideEndTimeEpochMs

    @Volatile
    private var pauseStartTimeEpochMs: Long? = null
    override val pauseStartTime: Long? get() = pauseStartTimeEpochMs

    @Volatile
    private var isAutoPausedState: Boolean = false
    override val isAutoPaused: Boolean get() = isAutoPausedState

    @get:VisibleForTesting
    internal val isTrackingActive: Boolean
        get() = synchronized(trackingLock) {
            timerJob?.isActive == true || locationJob?.isActive == true || speedSensorJob?.isActive == true
        }

    override var onPauseReminder: ((hoursPaused: Int) -> Unit)? = null

    private var consecutiveStoppedSeconds = 0
    private var consecutiveMovingSeconds = 0
    private var lastRemindedHour = 0

    private val _errorMessage = MutableStateFlow<String?>(null)
    override val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    override fun reportError(message: String) {
        _errorMessage.value = message
        telemetryLogger.logError(component = TAG, message = message)
    }

    override fun clearError() {
        _errorMessage.value = null
    }

    private val _speedSource = MutableStateFlow(SpeedSource.AUTO)

    private val _realTelemetry = MutableStateFlow(RideTelemetry.initial())

    private val _useSimulator = MutableStateFlow(false)

    /** Active location tracking job. Guarded by [trackingLock]. */
    private var locationJob: Job? = null
    private var activeLocationMode: LocationMode? = null

    /** Active speed sensor collection job. Guarded by [trackingLock]. */
    private var speedSensorJob: Job? = null

    /** Active 1Hz timer job. Guarded by [trackingLock]. */
    private var timerJob: Job? = null

    /** Passive pre-ride GPS job when IDLE with an active route. Guarded by [trackingLock]. */
    private var preRideLocationJob: Job? = null

    /** Most recent GPS fix for distance delta calculation. Guarded by [trackingLock]. Owned by [pipelineDispatcher]. */
    private var lastLocation: Location? = null

    override val discoveredSensors: StateFlow<List<DiscoveredSensor>> = bleSensorManager.discoveredSensors
    override val isScanning: StateFlow<Boolean> = bleSensorManager.isScanning
    override val connectedBleDeviceAddresses: StateFlow<Set<String>> = bleSensorManager.connectedDeviceAddresses

    private val baseFlow = combine(
        _useSimulator,
        simulator.telemetry,
        _realTelemetry,
        _speedSource
    ) { useSim, simData, realData, speedSrc ->
        val base = if (useSim) simData else realData
        base.copy(speedSource = speedSrc)
    }

    private val baseWithNavFlow = combine(
        baseFlow,
        _activeRoute
    ) { base, route ->
        val navState = if (route == null || base.latitude == null || base.longitude == null) {
            null
        } else {
            navigationEngine.updateNavigation(
                route = route,
                riderLatitude = base.latitude,
                riderLongitude = base.longitude,
                cumulativeRideDistanceMeters = base.distanceMeters,
                timeInHrZoneSeconds = base.timeInCurrentHrZoneSeconds
            )
        }
        base.copy(navigationState = navState)
    }

    override val telemetry: StateFlow<RideTelemetry> = combine(
        baseWithNavFlow,
        bleSensorManager.isCadenceConnected,
        bleSensorManager.isSpeedConnected,
        bleSensorManager.isPowerConnected,
        combine(
            bleSensorManager.isHeartRateConnected,
            wearOsManager.isConnected,
            wearOsManager.wearOsHeartRate
        ) { bleHr, wearConn, hr ->
            bleHr || wearConn || hr > 0
        }
    ) { base, bleCadConn, bleSpeedConn, blePowConn, hrConn ->
        base.copy(
            isBleCadenceConnected = bleCadConn || base.isBleCadenceConnected,
            isBleSpeedConnected = bleSpeedConn || base.isBleSpeedConnected,
            isBlePowerConnected = blePowConn || base.isBlePowerConnected,
            isHeartRateConnected = hrConn || base.isHeartRateConnected
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = _realTelemetry.value
    )

    init {
        scope.launch(Dispatchers.IO) {
            wearOsManager.startListening()
            wearOsManager.sendRideStatus(_rideStatus.value)
        }

        // Collect BLE cadence
        scope.launch(pipelineDispatcher) {
            bleSensorManager.cadenceFlow.collect { cad ->
                if (!_useSimulator.value) {
                    _realTelemetry.update {
                        it.copy(cadenceRpm = cad)
                    }
                }
            }
        }

        // Collect BLE power
        scope.launch(pipelineDispatcher) {
            bleSensorManager.powerFlow.collect { watts ->
                if (!_useSimulator.value) {
                    accumulator.onPowerSample(watts)
                    val snap = accumulator.snapshot()
                    _realTelemetry.update { cur ->
                        cur.copy(
                            powerWatts = snap.currentPowerWatts,
                            maxPowerWatts = snap.maxPowerWatts,
                            avgPowerWatts = snap.avgPowerWatts
                        )
                    }
                }
            }
        }

        // Collect BLE & Wear OS heart rate
        scope.launch(pipelineDispatcher) {
            combine(bleSensorManager.heartRateFlow, wearOsManager.wearOsHeartRate) { bleHr, wearHr ->
                if (bleHr > 0) bleHr else wearHr
            }.collect { hr ->
                if (!_useSimulator.value) {
                    accumulator.onHeartRateSample(hr)
                    val snap = accumulator.snapshot()
                    _realTelemetry.update {
                        it.copy(
                            heartRateBpm = hr,
                            hrZoneSeconds = snap.hrZoneSeconds,
                            timeInCurrentHrZoneSeconds = snap.activeHrZoneSeconds
                        )
                    }
                }
            }
        }

        // Collect live BLE speed (for live speedometer display when idle or paused)
        scope.launch(pipelineDispatcher) {
            bleSensorManager.speedFlow.collect { speedKmh ->
                if (!_useSimulator.value && shouldUseSpeedSensor()) {
                    if (_rideStatus.value != RideStatus.RECORDING) {
                        _realTelemetry.update { it.copy(speedKmh = speedKmh) }
                    }
                }
            }
        }

        // Settings observation (speed source, wheel circumference, paired devices, simulator, auto-pause)
        if (settingsRepository != null) {
            scope.launch {
                settingsRepository.isAutoPauseEnabled.collect { autoPause ->
                    _isAutoPauseEnabled.value = autoPause
                }
            }

            scope.launch {
                settingsRepository.isMockSimulatorEnabled.collect { mockEnabled ->
                    if (_rideStatus.value == RideStatus.IDLE) {
                        _useSimulator.value = mockEnabled
                    }
                }
            }

            scope.launch {
                settingsRepository.speedSourceFlow.collect { source ->
                    _speedSource.value = source
                    _realTelemetry.update { it.copy(speedSource = source) }
                }
            }

            scope.launch {
                settingsRepository.wheelCircumferenceFlow.collect { circumferenceMm ->
                    bleSensorManager.setWheelCircumference(circumferenceMm)
                }
            }

            scope.launch {
                settingsRepository.unitSystemFlow.collect { unitSystem ->
                    isImperialUnits = unitSystem == UnitSystem.IMPERIAL
                }
            }

            scope.launch(pipelineDispatcher) {
                settingsRepository.pairedBleDevicesFlow.collect { savedDevices ->
                    val newDeviceMap = savedDevices.associateBy { normalizeAddress(it.address) }
                    val previousDeviceMap = synchronized(pairedDevicesLock) {
                        val prev = lastPairedDevices
                        lastPairedDevices = newDeviceMap
                        prev
                    }

                    // 1. Disconnect removed devices
                    val removedAddresses = previousDeviceMap.keys - newDeviceMap.keys
                    for (address in removedAddresses) {
                        userDisconnectedSensors.remove(address)
                        val originalAddress = previousDeviceMap[address]?.address ?: address
                        bleSensorManager.disconnectDevice(originalAddress)
                    }

                    // 2. Connect newly added devices (unless explicitly disconnected by user)
                    val addedDevices = newDeviceMap.filterKeys { it !in previousDeviceMap }
                    for ((normAddress, device) in addedDevices) {
                        if (!userDisconnectedSensors.contains(normAddress)) {
                            bleSensorManager.connectDevice(device.address, device.name, device.enabledDataTypes)
                        }
                    }

                    // 3. For devices that remained paired, update enabled data types if changed
                    for ((normAddress, device) in newDeviceMap) {
                        val oldDevice = previousDeviceMap[normAddress]
                        if (oldDevice != null && oldDevice.enabledDataTypes != device.enabledDataTypes) {
                            if (!userDisconnectedSensors.contains(normAddress)) {
                                bleSensorManager.updateSensorEnabledTypes(device.address, device.enabledDataTypes)
                            }
                        }
                    }
                }
            }

            bleSensorManager.onCapabilitiesResolved = { address, detected, enabled ->
                scope.launch {
                    settingsRepository.updateSensorCapabilities(address, detected, enabled)
                }
            }
        }

        bleSensorManager.onError = { errorMsg ->
            reportError(errorMsg)
        }
    }

    private fun shouldUseSpeedSensor(): Boolean {
        val src = _speedSource.value
        val hasSensor = bleSensorManager.isSpeedConnected.value
        return when (src) {
            SpeedSource.SPEED_SENSOR -> true
            SpeedSource.AUTO -> hasSensor
            SpeedSource.GPS -> false
        }
    }

    private fun isHighAccuracyTrackingActive(): Boolean {
        val timerActive = timerJob?.isActive == true
        val locActive = locationJob?.isActive == true && activeLocationMode == LocationMode.RECORDING_HIGH_ACCURACY
        val speedActive = speedSensorJob?.isActive == true
        return timerActive && locActive && speedActive
    }

    private fun toRecordedLocationPoint(
        location: Location,
        verticalAccuracy: Float?
    ): RecordedLocationPoint = RecordedLocationPoint(
        timestampEpochMs = if (location.time > 0) location.time else System.currentTimeMillis(),
        latitude = location.latitude,
        longitude = location.longitude,
        altitudeMeters = if (location.hasAltitude()) location.altitude else null,
        horizontalAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
        verticalAccuracyMeters = verticalAccuracy,
        speedMps = if (location.hasSpeed()) location.speed else null
    )

    private fun computeFilteredDistanceDelta(prev: Location?, current: Location, gpsSpeedKmh: Float): Double {
        if (prev == null) return 0.0
        val accuracy = if (current.hasAccuracy()) current.accuracy else null
        return filterGpsDistanceDelta(
            accuracyMeters = accuracy,
            deltaDistanceMeters = prev.distanceTo(current).toDouble(),
            gpsSpeedKmh = gpsSpeedKmh
        )
    }

    private fun processRecordedLocation(location: Location) {
        val gpsSpeedKmh = (location.speed * 3.6f).coerceAtLeast(0f)
        if (_rideStatus.value != RideStatus.RECORDING) {
            if (_rideStatus.value == RideStatus.PAUSED && !shouldUseSpeedSensor()) {
                _realTelemetry.update {
                    it.copy(speedKmh = gpsSpeedKmh, isGpsActive = true)
                }
            }
            return
        }
        val prev = synchronized(trackingLock) {
            val p = lastLocation
            lastLocation = location
            p
        }
        val verticalAccuracy = if (location.hasVerticalAccuracy()) location.verticalAccuracyMeters else null
        locationPointsBuffer.add(toRecordedLocationPoint(location, verticalAccuracy))
        val addedDistance = computeFilteredDistanceDelta(prev, location, gpsSpeedKmh)
        if (location.hasAltitude()) {
            accumulator.onAltitudeSample(location.altitude, verticalAccuracy)
        }
        val useSensor = shouldUseSpeedSensor()
        accumulator.onGpsUpdate(
            distanceDeltaM = if (!useSensor) addedDistance else 0.0,
            speedKmh = if (!useSensor) gpsSpeedKmh else 0.0f,
            location = RideAccumulator.GpsLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                bearingDegrees = location.bearing
            )
        )
        val snap = accumulator.snapshot()
        _realTelemetry.update { cur ->
            cur.copy(
                speedKmh = if (useSensor) cur.speedKmh else snap.currentSpeedKmh,
                maxSpeedKmh = snap.maxSpeedKmh,
                distanceMeters = snap.distanceMeters,
                avgSpeedKmh = snap.avgSpeedKmh,
                elevationGainMeters = snap.elevationGainMeters,
                isGpsActive = true,
                latitude = location.latitude,
                longitude = location.longitude,
                bearingDegrees = location.bearing
            )
        }
    }

    private fun startLocationCollection(mode: LocationMode) = synchronized(trackingLock) {
        if (locationJob?.isActive == true && activeLocationMode == mode) {
            return@synchronized
        }
        locationJob?.cancel()
        activeLocationMode = mode
        locationJob = scope.launch(pipelineDispatcher) {
            try {
                locationTracker.getLocationFlow(mode).collect { location ->
                    processRecordedLocation(location)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Location permission denied while tracking ride", e)
                telemetryLogger.logError(
                    component = "LocationTracker",
                    message = "Location permission denied while tracking ride",
                    throwable = e
                )
                reportError("Location permission denied: ${e.localizedMessage ?: "Permission missing"}")
            }
        }
    }

    private fun startTrackingRealData() = synchronized(trackingLock) {
        if (isHighAccuracyTrackingActive()) {
            return@synchronized
        }
        stopTrackingRealData()
        lastLocation = null

        // 1Hz accurate clock
        timerJob = scope.launch(pipelineDispatcher) {
            while (isActive) {
                delay(1000L)
                handleClockTick(System.currentTimeMillis())
            }
        }

        // Wheel sensor speed & distance accumulation: ONLY while RECORDING
        speedSensorJob = scope.launch(pipelineDispatcher) {
            bleSensorManager.wheelSampleFlow.collect { sample ->
                if (_rideStatus.value != RideStatus.RECORDING) {
                    if (_rideStatus.value == RideStatus.PAUSED && shouldUseSpeedSensor()) {
                        _realTelemetry.update { it.copy(speedKmh = max(0.0f, sample.speedKmh)) }
                    }
                    return@collect
                }
                if (!shouldUseSpeedSensor()) return@collect

                accumulator.onWheelSample(sample)
                val snap = accumulator.snapshot()

                _realTelemetry.update { cur ->
                    cur.copy(
                        speedKmh = snap.currentSpeedKmh,
                        maxSpeedKmh = snap.maxSpeedKmh,
                        distanceMeters = snap.distanceMeters,
                        avgSpeedKmh = snap.avgSpeedKmh
                    )
                }
            }
        }

        // GPS collection in high-accuracy mode while RECORDING
        startLocationCollection(LocationMode.RECORDING_HIGH_ACCURACY)
    }

    @Suppress("MagicNumber", "LongMethod", "CyclomaticComplexMethod")
    @VisibleForTesting
    internal fun handleClockTick(currentTimeMs: Long = System.currentTimeMillis()): Unit = synchronized(trackingLock) {
        if (_rideStatus.value == RideStatus.RECORDING) {
            if (!_useSimulator.value) {
                accumulator.onTimerTick()
                val snap = accumulator.snapshot()
                _realTelemetry.update { cur ->
                    cur.copy(
                        elapsedTimeSeconds = snap.elapsedTimeSeconds,
                        avgSpeedKmh = snap.avgSpeedKmh,
                        avgPowerWatts = snap.avgPowerWatts,
                        maxPowerWatts = snap.maxPowerWatts,
                        hrZoneSeconds = snap.hrZoneSeconds,
                        timeInCurrentHrZoneSeconds = snap.activeHrZoneSeconds
                    )
                }
                val curSpeed = if (shouldUseSpeedSensor()) _realTelemetry.value.speedKmh else snap.currentSpeedKmh
                speedSamplesBuffer.add(TimedSample(currentTimeMs, curSpeed))
                val curCad = bleSensorManager.cadenceFlow.value
                if (curCad > 0 || bleSensorManager.isCadenceConnected.value) {
                    cadenceSamplesBuffer.add(TimedSample(currentTimeMs, curCad))
                    if (curCad > maxCadenceRpm) maxCadenceRpm = curCad
                }
                val curPower = snap.currentPowerWatts
                if (curPower > 0 || bleSensorManager.isPowerConnected.value) {
                    powerSamplesBuffer.add(TimedSample(currentTimeMs, curPower))
                }
                val curHr = _realTelemetry.value.heartRateBpm
                if (curHr > 0) {
                    heartRateSamplesBuffer.add(TimedSample(currentTimeMs, curHr))
                    if (curHr > maxHeartRateBpm) maxHeartRateBpm = curHr
                    when (_realTelemetry.value.heartRateZone) {
                        HeartRateZone.WARMUP -> warmupSeconds++
                        HeartRateZone.AEROBIC -> aerobicSeconds++
                        HeartRateZone.CARDIO -> cardioSeconds++
                        HeartRateZone.PEAK -> peakSeconds++
                        null -> {}
                    }
                }
            } else {
                val sim = simulator.telemetry.value
                simulatedGpsTick++
                recordSimulatedLocationPoint(currentTimeMs, sim)
                speedSamplesBuffer.add(TimedSample(currentTimeMs, sim.speedKmh))
                cadenceSamplesBuffer.add(TimedSample(currentTimeMs, sim.cadenceRpm))
                powerSamplesBuffer.add(TimedSample(currentTimeMs, sim.powerWatts))
                heartRateSamplesBuffer.add(TimedSample(currentTimeMs, sim.heartRateBpm))
                if (sim.cadenceRpm > maxCadenceRpm) maxCadenceRpm = sim.cadenceRpm
                if (sim.heartRateBpm > maxHeartRateBpm) maxHeartRateBpm = sim.heartRateBpm
                when (sim.heartRateZone) {
                    HeartRateZone.WARMUP -> warmupSeconds++
                    HeartRateZone.AEROBIC -> aerobicSeconds++
                    HeartRateZone.CARDIO -> cardioSeconds++
                    HeartRateZone.PEAK -> peakSeconds++
                    null -> {}
                }
            }
        }

        val currentSpeed = if (_useSimulator.value) {
            simulator.telemetry.value.speedKmh
        } else {
            _realTelemetry.value.speedKmh
        }

        checkAutoPauseAndReminders(currentSpeed, currentTimeMs)
        syncTelemetryToWear()
    }

    private fun syncTelemetryToWear() {
        val active = if (_useSimulator.value) simulator.telemetry.value else _realTelemetry.value
        wearOsManager.sendTelemetry(
            WearTelemetry(
                speedKmh = active.speedKmh,
                distanceMeters = active.distanceMeters,
                elapsedTimeSeconds = active.elapsedTimeSeconds,
                heartRateBpm = active.heartRateBpm,
                isImperial = isImperialUnits
            )
        )
    }

    @VisibleForTesting
    internal fun checkAutoPauseAndReminders(
        currentSpeedKmh: Float,
        currentTimeMs: Long = System.currentTimeMillis()
    ): Unit = synchronized(trackingLock) {
        val status = _rideStatus.value
        val autoPause = _isAutoPauseEnabled.value

        when (status) {
            RideStatus.RECORDING -> {
                consecutiveMovingSeconds = 0
                if (autoPause) {
                    if (currentSpeedKmh < AUTO_PAUSE_SPEED_THRESHOLD_KMH) {
                        consecutiveStoppedSeconds++
                        if (consecutiveStoppedSeconds >= AUTO_PAUSE_STOPPED_SECONDS_THRESHOLD) {
                            pauseRideInternal(isAutoPause = true, pauseTimeMs = currentTimeMs)
                        }
                    } else {
                        consecutiveStoppedSeconds = 0
                    }
                } else {
                    consecutiveStoppedSeconds = 0
                }
            }
            RideStatus.PAUSED -> {
                consecutiveStoppedSeconds = 0
                if (autoPause) {
                    if (currentSpeedKmh >= AUTO_PAUSE_SPEED_THRESHOLD_KMH) {
                        consecutiveMovingSeconds++
                        if (consecutiveMovingSeconds >= AUTO_RESUME_MOVING_SECONDS_THRESHOLD) {
                            resumeRideInternal()
                        }
                    } else {
                        consecutiveMovingSeconds = 0
                    }
                } else {
                    consecutiveMovingSeconds = 0
                }

                val pauseStart = pauseStartTimeEpochMs
                if (pauseStart != null) {
                    val elapsedPauseSeconds = (currentTimeMs - pauseStart) / 1000L
                    val hours = (elapsedPauseSeconds / PAUSE_REMINDER_INTERVAL_SECONDS).toInt()
                    if (hours > lastRemindedHour) {
                        lastRemindedHour = hours
                        onPauseReminder?.invoke(hours)
                    }
                }
            }
            else -> {
                consecutiveStoppedSeconds = 0
                consecutiveMovingSeconds = 0
            }
        }
    }

    private fun startPreRideLocation() = synchronized(trackingLock) {
        if (preRideLocationJob?.isActive == true) return@synchronized
        if (_rideStatus.value != RideStatus.IDLE || _activeRoute.value == null || _useSimulator.value) {
            return@synchronized
        }
        preRideLocationJob = scope.launch(pipelineDispatcher) {
            try {
                locationTracker.getLocationFlow(LocationMode.PRE_RIDE_BALANCED).collect { location ->
                    if (_rideStatus.value == RideStatus.IDLE && !_useSimulator.value) {
                        _realTelemetry.update { cur ->
                            cur.copy(
                                isGpsActive = true,
                                latitude = location.latitude,
                                longitude = location.longitude,
                                bearingDegrees = location.bearing
                            )
                        }
                    }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Location permission not granted for pre-ride GPS fix", e)
            }
        }
    }

    private fun stopPreRideLocation() = synchronized(trackingLock) {
        preRideLocationJob?.cancel()
        preRideLocationJob = null
    }

    private fun stopTrackingRealData() = synchronized(trackingLock) {
        stopPreRideLocation()
        locationJob?.cancel()
        locationJob = null
        activeLocationMode = null
        speedSensorJob?.cancel()
        speedSensorJob = null
        timerJob?.cancel()
        timerJob = null
        lastLocation = null
    }

    private fun startOrResumeRecording(useSimulator: Boolean) {
        stopPreRideLocation()
        _errorMessage.value = null
        _useSimulator.value = useSimulator
        _rideStatus.value = RideStatus.RECORDING
        accumulator.setRideStatus(RideStatus.RECORDING)
        wearOsManager.startListening()
        wearOsManager.openCompanionApp()
        wearOsManager.sendRideStatus(RideStatus.RECORDING)
        syncTelemetryToWear()
        if (useSimulator) {
            stopTrackingRealData()
            simulator.start()
            synchronized(trackingLock) {
                if (timerJob?.isActive != true) {
                    timerJob = scope.launch(pipelineDispatcher) {
                        while (isActive) {
                            delay(1000L)
                            handleClockTick(System.currentTimeMillis())
                        }
                    }
                }
            }
        } else {
            simulator.stop()
            reconnectPairedSensors()
            accumulator.onPowerSample(bleSensorManager.powerFlow.value)
            synchronized(trackingLock) {
                lastLocation = null
                if (!isHighAccuracyTrackingActive()) {
                    startTrackingRealData()
                }
            }
        }
    }

    override fun startRide(useSimulator: Boolean): Unit = synchronized(trackingLock) {
        when (_rideStatus.value) {
            RideStatus.IDLE -> {
                initializeNewRide(useSimulator)
                startOrResumeRecording(useSimulator)
            }
            RideStatus.RECORDING -> startOrResumeRecording(useSimulator)
            RideStatus.PAUSED -> resumeRideInternal(useSimulator)
            RideStatus.FINISHED -> {
                Log.w(TAG, "Ignoring startRide() while FINISHED; call resetRide() first")
            }
        }
    }

    private fun initializeNewRide(useSimulator: Boolean) {
        accumulator.reset()
        locationPointsBuffer.clear()
        speedSamplesBuffer.clear()
        cadenceSamplesBuffer.clear()
        powerSamplesBuffer.clear()
        heartRateSamplesBuffer.clear()
        warmupSeconds = 0L
        aerobicSeconds = 0L
        cardioSeconds = 0L
        peakSeconds = 0L
        maxCadenceRpm = 0
        maxHeartRateBpm = 0
        simulatedGpsTick = 0
        _lastCompletedRide.value = null
        val now = System.currentTimeMillis()
        rideStartTimeEpochMs = now
        rideEndTimeEpochMs = null
        pauseStartTimeEpochMs = null
        isAutoPausedState = false
        consecutiveStoppedSeconds = 0
        consecutiveMovingSeconds = 0
        lastRemindedHour = 0
        _realTelemetry.update {
            it.copy(
                rideStartTime = now,
                rideEndTime = null,
                pauseStartTime = null,
                isAutoPaused = false
            )
        }
        if (useSimulator) {
            recordSimulatedLocationPoint(now, simulator.telemetry.value)
        } else {
            val preRide = _realTelemetry.value
            if (preRide.latitude != null && preRide.longitude != null) {
                locationPointsBuffer.add(
                    RecordedLocationPoint(
                        timestampEpochMs = now,
                        latitude = preRide.latitude,
                        longitude = preRide.longitude,
                        altitudeMeters = null,
                        horizontalAccuracyMeters = null,
                        verticalAccuracyMeters = null,
                        speedMps = null
                    )
                )
            }
        }
        Log.i(TAG, "Ride started at $now (simulator: $useSimulator)")
    }

    override fun pauseRide(): Unit = synchronized(trackingLock) {
        pauseRideInternal(isAutoPause = false)
    }

    private fun pauseRideInternal(
        isAutoPause: Boolean,
        pauseTimeMs: Long = System.currentTimeMillis()
    ): Unit = synchronized(trackingLock) {
        if (_rideStatus.value != RideStatus.RECORDING) return
        _rideStatus.value = RideStatus.PAUSED
        accumulator.setRideStatus(RideStatus.PAUSED)
        wearOsManager.sendRideStatus(RideStatus.PAUSED)
        syncTelemetryToWear()
        simulator.stop()
        if (_useSimulator.value) {
            timerJob?.cancel()
            timerJob = null
        } else {
            val needGpsAutoResume = isAutoPause && _isAutoPauseEnabled.value && !shouldUseSpeedSensor()
            if (needGpsAutoResume) {
                startLocationCollection(LocationMode.AUTO_PAUSE_MONITOR)
            } else {
                locationJob?.cancel()
                locationJob = null
                activeLocationMode = null
            }
        }
        isAutoPausedState = isAutoPause
        pauseStartTimeEpochMs = pauseTimeMs
        lastRemindedHour = 0
        consecutiveStoppedSeconds = 0
        consecutiveMovingSeconds = 0
        _realTelemetry.update {
            it.copy(
                isAutoPaused = isAutoPause,
                pauseStartTime = pauseTimeMs
            )
        }
        Log.i(TAG, "Ride paused (autoPaused: $isAutoPause) at $pauseTimeMs")
    }

    override fun resumeRide(useSimulator: Boolean): Unit = synchronized(trackingLock) {
        if (_rideStatus.value != RideStatus.PAUSED) return
        resumeRideInternal(useSimulator)
    }

    private fun resumeRideInternal(useSimulator: Boolean = _useSimulator.value): Unit = synchronized(trackingLock) {
        isAutoPausedState = false
        pauseStartTimeEpochMs = null
        consecutiveStoppedSeconds = 0
        consecutiveMovingSeconds = 0
        lastRemindedHour = 0
        _realTelemetry.update {
            it.copy(
                isAutoPaused = false,
                pauseStartTime = null
            )
        }
        startOrResumeRecording(useSimulator)
        Log.i(TAG, "Ride resumed")
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    override fun finishRide(): Unit = synchronized(trackingLock) {
        if (_rideStatus.value != RideStatus.RECORDING && _rideStatus.value != RideStatus.PAUSED) return
        val wasPaused = (_rideStatus.value == RideStatus.PAUSED)
        val pauseStartBeforeFinish = pauseStartTimeEpochMs
        val effectiveEndTime = if (wasPaused && pauseStartBeforeFinish != null) {
            pauseStartBeforeFinish
        } else {
            System.currentTimeMillis()
        }
        rideEndTimeEpochMs = effectiveEndTime
        isAutoPausedState = false
        pauseStartTimeEpochMs = null
        consecutiveStoppedSeconds = 0
        consecutiveMovingSeconds = 0
        lastRemindedHour = 0

        _rideStatus.value = RideStatus.FINISHED
        accumulator.setRideStatus(RideStatus.FINISHED)
        wearOsManager.sendRideStatus(RideStatus.FINISHED)
        syncTelemetryToWear()
        simulator.stop()
        stopTrackingRealData()

        _realTelemetry.update {
            it.copy(
                rideEndTime = effectiveEndTime,
                pauseStartTime = null,
                isAutoPaused = false
            )
        }

        val isSim = _useSimulator.value
        val simData = simulator.telemetry.value
        val snap = accumulator.snapshot()

        val activeDuration = if (isSim) simData.elapsedTimeSeconds else snap.elapsedTimeSeconds
        val totalDist = if (isSim) simData.distanceMeters else snap.distanceMeters
        val avgSpd = if (isSim) simData.avgSpeedKmh else snap.avgSpeedKmh
        val maxSpd = if (isSim) simData.maxSpeedKmh else snap.maxSpeedKmh
        val elev = if (isSim) simData.elevationGainMeters else snap.elevationGainMeters

        val avgCad = if (cadenceSamplesBuffer.isNotEmpty()) {
            val nonZero = cadenceSamplesBuffer.map { it.value }.filter { it > 0 }
            if (nonZero.isNotEmpty()) nonZero.average().toInt() else 0
        } else null

        val avgHr = if (heartRateSamplesBuffer.isNotEmpty()) {
            val nonZero = heartRateSamplesBuffer.map { it.value }.filter { it > 0 }
            if (nonZero.isNotEmpty()) nonZero.average().toInt() else null
        } else null

        val avgPow = if (isSim) {
            if (simData.avgPowerWatts > 0) simData.avgPowerWatts else null
        } else {
            if (snap.avgPowerWatts > 0) snap.avgPowerWatts else null
        }

        val maxPow = if (isSim) {
            if (simData.maxPowerWatts > 0) simData.maxPowerWatts else null
        } else {
            if (snap.maxPowerWatts > 0) snap.maxPowerWatts else null
        }

        val startTime = rideStartTimeEpochMs ?: (effectiveEndTime - activeDuration * 1000L)
        val rideTitle = _activeRoute.value?.name ?: deriveSmartRideTitle(
            startTimeEpochMs = startTime,
            distanceMeters = totalDist,
            durationSeconds = activeDuration,
            elevationGainMeters = elev,
            avgSpeedKmh = avgSpd
        )
        if (isSim && locationPointsBuffer.size < 2) {
            simulatedGpsTick++
            recordSimulatedLocationPoint(effectiveEndTime, simData)
        }

        val completed = CompletedRide(
            title = rideTitle,
            startTimeEpochMs = startTime,
            endTimeEpochMs = effectiveEndTime,
            durationSeconds = activeDuration,
            distanceMeters = totalDist,
            avgSpeedKmh = avgSpd,
            maxSpeedKmh = maxSpd,
            avgCadenceRpm = avgCad,
            maxCadenceRpm = if (maxCadenceRpm > 0) maxCadenceRpm else null,
            avgPowerWatts = avgPow,
            maxPowerWatts = maxPow,
            elevationGainMeters = elev,
            avgHeartRateBpm = avgHr,
            maxHeartRateBpm = if (maxHeartRateBpm > 0) maxHeartRateBpm else null,
            heartRateZoneDurationsSeconds = mapOf(
                HeartRateZone.WARMUP to warmupSeconds,
                HeartRateZone.AEROBIC to aerobicSeconds,
                HeartRateZone.CARDIO to cardioSeconds,
                HeartRateZone.PEAK to peakSeconds
            ),
            locationPoints = locationPointsBuffer.toList(),
            speedSamples = speedSamplesBuffer.toList(),
            cadenceSamples = cadenceSamplesBuffer.toList(),
            powerSamples = powerSamplesBuffer.toList(),
            heartRateSamples = heartRateSamplesBuffer.toList()
        )
        _lastCompletedRide.value = completed

        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val formattedEnd = isoFormat.format(Date(effectiveEndTime))
        val formattedStart = rideStartTimeEpochMs?.let { isoFormat.format(Date(it)) } ?: "unknown"
        val formattedPause = pauseStartBeforeFinish?.let { isoFormat.format(Date(it)) } ?: "none"

        val connectedSensorTypes = buildList {
            bleSensorManager.getConnectedSensorTypes().forEach { add("BLE_${it.name}") }
            if (wearOsManager.isConnected.value) add("WEAR_OS_HR")
            if (_realTelemetry.value.isGpsActive || locationPointsBuffer.isNotEmpty()) add("GPS")
        }
        telemetryLogger.logRideCompleted(
            RideCompletedTelemetry(
                durationSeconds = activeDuration,
                distanceMeters = totalDist,
                avgSpeedKmh = avgSpd,
                isSimulator = isSim,
                hadActiveRoute = _activeRoute.value != null,
                endedWhilePaused = wasPaused,
                autoPauseEnabled = _isAutoPauseEnabled.value,
                speedSource = _speedSource.value.name,
                connectedSensorTypes = connectedSensorTypes,
                bleSensorCount = bleSensorManager.connectedDeviceCount,
                wearOsConnected = wearOsManager.isConnected.value,
                gpsActive = _realTelemetry.value.isGpsActive || locationPointsBuffer.isNotEmpty(),
                locationPointCount = locationPointsBuffer.size,
                speedSampleCount = speedSamplesBuffer.size,
                cadenceSampleCount = cadenceSamplesBuffer.size,
                powerSampleCount = powerSamplesBuffer.size,
                heartRateSampleCount = heartRateSamplesBuffer.size
            )
        )

        Log.i(
            TAG,
            "Ride finished. Started: $formattedStart ($rideStartTimeEpochMs), " +
                "Ended: $formattedEnd ($effectiveEndTime) " +
                "[endedWhilePaused=$wasPaused, pauseStart=$formattedPause], " +
                "Active duration: ${snap.elapsedTimeSeconds}s, Distance: ${snap.distanceMeters}m"
        )
    }

    override fun resetRide(): Unit = synchronized(trackingLock) {
        _errorMessage.value = null
        stopTrackingRealData()
        simulator.stop()
        simulator.reset()
        wearOsManager.sendRideStatus(RideStatus.IDLE)
        wearOsManager.sendTelemetry(WearTelemetry(isImperial = isImperialUnits))
        wearOsManager.startListening()
        _rideStatus.value = RideStatus.IDLE
        accumulator.reset()
        navigationEngine.reset()
        _lastCompletedRide.value = null
        locationPointsBuffer.clear()
        speedSamplesBuffer.clear()
        cadenceSamplesBuffer.clear()
        powerSamplesBuffer.clear()
        heartRateSamplesBuffer.clear()
        warmupSeconds = 0L
        aerobicSeconds = 0L
        cardioSeconds = 0L
        peakSeconds = 0L
        maxCadenceRpm = 0
        maxHeartRateBpm = 0
        simulatedGpsTick = 0
        rideStartTimeEpochMs = null
        rideEndTimeEpochMs = null
        pauseStartTimeEpochMs = null
        isAutoPausedState = false
        consecutiveStoppedSeconds = 0
        consecutiveMovingSeconds = 0
        lastRemindedHour = 0
        _realTelemetry.value = RideTelemetry.initial(speedSource = _speedSource.value)
        if (_activeRoute.value != null && !_useSimulator.value) {
            startPreRideLocation()
        }
        Log.i(TAG, "Ride reset to IDLE")
    }

    override fun startSensorScan() {
        bleSensorManager.startScanning(isMockEnabled = _useSimulator.value)
    }

    override fun stopSensorScan() {
        bleSensorManager.stopScanning()
    }

    override fun pairSensor(sensor: DiscoveredSensor) {
        val norm = normalizeAddress(sensor.address)
        userDisconnectedSensors.remove(norm)
        val defaultEnabled = if (sensor.detectedCapabilities.isNotEmpty()) {
            sensor.detectedCapabilities
        } else {
            // For unknown sensors, enable all standard types until GATT discovery confirms capabilities
            setOf(
                SensorDataType.SPEED,
                SensorDataType.CADENCE,
                SensorDataType.POWER,
                SensorDataType.HEART_RATE
            )
        }

        bleSensorManager.connectDevice(sensor.address, sensor.name, defaultEnabled)

        if (settingsRepository != null) {
            scope.launch {
                settingsRepository.savePairedDevice(
                    PairedBleDevice(
                        address = sensor.address,
                        name = sensor.name,
                        detectedCapabilities = sensor.detectedCapabilities,
                        enabledDataTypes = defaultEnabled
                    )
                )
            }
        }
        stopSensorScan()
    }

    override fun updateSensorEnabledTypes(address: String, types: Set<SensorDataType>) {
        bleSensorManager.updateSensorEnabledTypes(address, types)
        if (settingsRepository != null) {
            scope.launch {
                settingsRepository.updateSensorEnabledTypes(address, types)
            }
        }
    }

    override fun unpairSensor(address: String) {
        val norm = normalizeAddress(address)
        userDisconnectedSensors.remove(norm)
        bleSensorManager.disconnectDevice(address)
        if (settingsRepository != null) {
            scope.launch {
                settingsRepository.removePairedDevice(address)
            }
        }
    }

    override fun disconnectSensor(address: String) {
        val norm = normalizeAddress(address)
        userDisconnectedSensors.add(norm)
        bleSensorManager.disconnectDevice(address)
    }

    override fun connectSensor(address: String) {
        val norm = normalizeAddress(address)
        userDisconnectedSensors.remove(norm)
        val device = synchronized(pairedDevicesLock) { lastPairedDevices[norm] }
        if (device != null) {
            bleSensorManager.connectDevice(
                address = device.address,
                name = device.name,
                enabledDataTypes = device.enabledDataTypes
            )
        } else {
            bleSensorManager.connectDevice(address, address)
        }
    }

    override fun reconnectPairedSensors() {
        val devicesSnapshot = synchronized(pairedDevicesLock) { lastPairedDevices.toMap() }
        val connected = connectedBleDeviceAddresses.value
        for ((normAddress, device) in devicesSnapshot) {
            if (!userDisconnectedSensors.contains(normAddress) && normAddress !in connected) {
                bleSensorManager.connectDevice(
                    address = device.address,
                    name = device.name,
                    enabledDataTypes = device.enabledDataTypes
                )
            }
        }
        bleSensorManager.retryDisconnectedDevices()
    }

    @Suppress("MagicNumber")
    private fun recordSimulatedLocationPoint(currentTimeMs: Long, sim: RideTelemetry) {
        val lat = if (sim.latitude != null && sim.longitude != null) {
            sim.latitude
        } else {
            45.5017 + sin(simulatedGpsTick * 0.02) * 0.003
        }
        val lon = if (sim.latitude != null && sim.longitude != null) {
            sim.longitude
        } else {
            -73.5673 + cos(simulatedGpsTick * 0.02) * 0.003
        }
        val alt = 25.0 + sin(simulatedGpsTick * 0.05) * 10.0
        locationPointsBuffer.add(
            RecordedLocationPoint(
                timestampEpochMs = currentTimeMs,
                latitude = lat,
                longitude = lon,
                altitudeMeters = alt,
                horizontalAccuracyMeters = 5.0f,
                verticalAccuracyMeters = 5.0f,
                speedMps = sim.speedKmh / 3.6f
            )
        )
    }

    override fun installWearOsCompanion() {
        wearOsManager.installCompanionApp()
    }
}

private const val MORNING_START_HOUR = 5
private const val MORNING_END_HOUR = 10
private const val LUNCH_START_HOUR = 11
private const val LUNCH_END_HOUR = 13
private const val AFTERNOON_START_HOUR = 14
private const val AFTERNOON_END_HOUR = 17
private const val EVENING_START_HOUR = 18
private const val EVENING_END_HOUR = 21
private const val EPIC_DISTANCE_METERS = 80_000.0
private const val EPIC_DURATION_SECONDS = 10_800L
private const val CLIMBY_ELEVATION_METERS = 800f
private const val FAST_AVG_SPEED_KMH = 30f
private const val SHORT_DISTANCE_METERS = 15_000.0
private const val SHORT_DURATION_SECONDS = 2400L
private const val MAX_GPS_ACCURACY_METERS = 25f
private const val MIN_GPS_DELTA_METERS = 1.5
private const val MIN_GPS_SPEED_KMH = 1.5f

internal fun filterGpsDistanceDelta(
    accuracyMeters: Float?,
    deltaDistanceMeters: Double,
    gpsSpeedKmh: Float
): Double {
    val accuracyValid = accuracyMeters == null ||
        (accuracyMeters.isFinite() && accuracyMeters < MAX_GPS_ACCURACY_METERS)
    val moving = deltaDistanceMeters.isFinite() &&
        deltaDistanceMeters > MIN_GPS_DELTA_METERS &&
        gpsSpeedKmh.isFinite() &&
        gpsSpeedKmh > MIN_GPS_SPEED_KMH
    return if (accuracyValid && moving) deltaDistanceMeters else 0.0
}

internal fun deriveTimeOfDayPeriod(startTimeEpochMs: Long): String {
    val hour = Calendar.getInstance().apply {
        timeInMillis = startTimeEpochMs
    }.get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in MORNING_START_HOUR..MORNING_END_HOUR -> "Morning"
        in LUNCH_START_HOUR..LUNCH_END_HOUR -> "Lunch"
        in AFTERNOON_START_HOUR..AFTERNOON_END_HOUR -> "Afternoon"
        in EVENING_START_HOUR..EVENING_END_HOUR -> "Evening"
        else -> "Night"
    }
}

internal fun deriveTimeOfDayRideTitle(startTimeEpochMs: Long): String =
    "${deriveTimeOfDayPeriod(startTimeEpochMs)} Ride"

internal fun deriveSmartRideTitle(
    startTimeEpochMs: Long,
    distanceMeters: Double,
    durationSeconds: Long,
    elevationGainMeters: Float,
    avgSpeedKmh: Float
): String {
    val cal = Calendar.getInstance().apply { timeInMillis = startTimeEpochMs }
    val timeOfDay = deriveTimeOfDayPeriod(startTimeEpochMs)
    val dayName = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.US) ?: "Weekend"

    val candidates = when {
        distanceMeters >= EPIC_DISTANCE_METERS || durationSeconds >= EPIC_DURATION_SECONDS -> listOf(
            "Epic $dayName Ride",
            "Long $dayName $timeOfDay Spin",
            "Endurance $timeOfDay Ride",
            "Big $dayName Loop"
        )
        elevationGainMeters >= CLIMBY_ELEVATION_METERS -> listOf(
            "Climbing $dayName Ride",
            "Hilly $timeOfDay Session",
            "$dayName Mountain Spin",
            "Elevation $timeOfDay Ride"
        )
        avgSpeedKmh >= FAST_AVG_SPEED_KMH && distanceMeters >= SHORT_DISTANCE_METERS -> listOf(
            "Fast $dayName $timeOfDay Ride",
            "Tempo $timeOfDay Spin",
            "Brisk $dayName Cruise"
        )
        distanceMeters < SHORT_DISTANCE_METERS && durationSeconds < SHORT_DURATION_SECONDS -> listOf(
            "Short $timeOfDay Ride",
            "Quick $dayName Spin",
            "Easy $dayName $timeOfDay Roll",
            "Brief $timeOfDay Loop"
        )
        else -> listOf(
            "$dayName $timeOfDay Ride",
            "Steady $timeOfDay Spin",
            "$dayName $timeOfDay Cruise",
            "$timeOfDay Road Spin"
        )
    }

    val index = kotlin.random.Random(startTimeEpochMs).nextInt(candidates.size)
    return candidates[index]
}
