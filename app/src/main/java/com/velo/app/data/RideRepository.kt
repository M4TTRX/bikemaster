package com.velo.app.data

import android.location.Location
import android.util.Log
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.DiscoveredSensor
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.MockRideSimulator
import com.velo.app.sensors.WearOsManager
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
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import androidx.annotation.VisibleForTesting
import kotlin.math.max

private const val TAG = "DefaultRideRepository"

interface RideRepository {
    val telemetry: StateFlow<RideTelemetry>
    val rideStatus: StateFlow<RideStatus>
    val discoveredSensors: StateFlow<List<DiscoveredSensor>>
    val isScanning: StateFlow<Boolean>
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
    fun installWearOsCompanion()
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
@Suppress("LargeClass")
class DefaultRideRepository(
    private val locationTracker: LocationTracker,
    private val bleSensorManager: BleSensorManager,
    private val wearOsManager: WearOsManager,
    private val settingsRepository: SettingsRepository? = null,
    private val accumulator: RideAccumulator = RideAccumulator(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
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

    private fun normalizeAddress(address: String): String = address.trim().uppercase()

    private val _rideStatus = MutableStateFlow(RideStatus.IDLE)
    override val rideStatus: StateFlow<RideStatus> = _rideStatus.asStateFlow()
    override val isWearOsCompanionInstalled: StateFlow<Boolean> = wearOsManager.isCompanionInstalled
    override val isWearOsConnected: StateFlow<Boolean> = wearOsManager.isConnected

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

    override var onPauseReminder: ((hoursPaused: Int) -> Unit)? = null

    private var consecutiveStoppedSeconds = 0
    private var consecutiveMovingSeconds = 0
    private var lastRemindedHour = 0

    private val _errorMessage = MutableStateFlow<String?>(null)
    override val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    override fun reportError(message: String) {
        _errorMessage.value = message
    }

    override fun clearError() {
        _errorMessage.value = null
    }

    private val _speedSource = MutableStateFlow(SpeedSource.AUTO)

    private val _realTelemetry = MutableStateFlow(RideTelemetry.initial())

    private val _useSimulator = MutableStateFlow(false)

    /** Active location tracking job. Guarded by [trackingLock]. */
    private var locationJob: Job? = null

    /** Active speed sensor collection job. Guarded by [trackingLock]. */
    private var speedSensorJob: Job? = null

    /** Active 1Hz timer job. Guarded by [trackingLock]. */
    private var timerJob: Job? = null

    /** Most recent GPS fix for distance delta calculation. Guarded by [trackingLock]. Owned by [pipelineDispatcher]. */
    private var lastLocation: Location? = null

    override val discoveredSensors: StateFlow<List<DiscoveredSensor>> = bleSensorManager.discoveredSensors
    override val isScanning: StateFlow<Boolean> = bleSensorManager.isScanning

    private val baseFlow = combine(
        _useSimulator,
        simulator.telemetry,
        _realTelemetry,
        _speedSource
    ) { useSim, simData, realData, speedSrc ->
        val base = if (useSim) simData else realData
        base.copy(speedSource = speedSrc)
    }

    override val telemetry: StateFlow<RideTelemetry> = combine(
        baseFlow,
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
        wearOsManager.startListening()
        wearOsManager.sendRideStatus(_rideStatus.value.name)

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
                    _realTelemetry.update {
                        it.copy(heartRateBpm = hr)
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
                    _useSimulator.value = mockEnabled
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

    private fun startTrackingRealData() = synchronized(trackingLock) {
        if (timerJob?.isActive == true && locationJob?.isActive == true && speedSensorJob?.isActive == true) {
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

        // GPS collection: ONLY active while RECORDING
        locationJob = scope.launch(pipelineDispatcher) {
            try {
                locationTracker.getLocationFlow().collect { location ->
                    val gpsSpeedKmh = (location.speed * 3.6f).coerceAtLeast(0f)
                    if (_rideStatus.value != RideStatus.RECORDING) {
                        if (_rideStatus.value == RideStatus.PAUSED && !shouldUseSpeedSensor()) {
                            _realTelemetry.update {
                                it.copy(speedKmh = gpsSpeedKmh, isGpsActive = true)
                            }
                        }
                        return@collect
                    }
                    val prev = synchronized(trackingLock) {
                        val p = lastLocation
                        lastLocation = location
                        p
                    }
                    var addedDistance = 0.0

                    if (prev != null && (!location.hasAccuracy() || location.accuracy < 25f)) {
                        val deltaDist = prev.distanceTo(location).toDouble()
                        // Filter stationary GPS jitter
                        if (deltaDist > 1.5 && gpsSpeedKmh > 1.5f) {
                            addedDistance = deltaDist
                        }
                    }

                    if (location.hasAltitude()) {
                        val verticalAccuracy = if (location.hasVerticalAccuracy()) {
                            location.verticalAccuracyMeters
                        } else {
                            null
                        }
                        accumulator.onAltitudeSample(location.altitude, verticalAccuracy)
                    }

                    val useSensor = shouldUseSpeedSensor()

                    if (!useSensor) {
                        accumulator.onGpsUpdate(addedDistance, gpsSpeedKmh)
                    }

                    val snap = accumulator.snapshot()
                    _realTelemetry.update { cur ->
                        val activeSpeed = if (useSensor) cur.speedKmh else snap.currentSpeedKmh
                        cur.copy(
                            speedKmh = activeSpeed,
                            maxSpeedKmh = snap.maxSpeedKmh,
                            distanceMeters = snap.distanceMeters,
                            avgSpeedKmh = snap.avgSpeedKmh,
                            elevationGainMeters = snap.elevationGainMeters,
                            isGpsActive = true
                        )
                    }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Location permission denied while tracking ride", e)
                reportError("Location permission denied: ${e.localizedMessage ?: "Permission missing"}")
            }
        }
    }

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
                        maxPowerWatts = snap.maxPowerWatts
                    )
                }
            }
        }

        val currentSpeed = if (_useSimulator.value) {
            simulator.telemetry.value.speedKmh
        } else {
            _realTelemetry.value.speedKmh
        }

        checkAutoPauseAndReminders(currentSpeed, currentTimeMs)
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

    private fun stopTrackingRealData() = synchronized(trackingLock) {
        locationJob?.cancel()
        locationJob = null
        speedSensorJob?.cancel()
        speedSensorJob = null
        timerJob?.cancel()
        timerJob = null
        lastLocation = null
    }

    private fun startOrResumeRecording(useSimulator: Boolean) {
        _errorMessage.value = null
        _useSimulator.value = useSimulator
        _rideStatus.value = RideStatus.RECORDING
        accumulator.setRideStatus(RideStatus.RECORDING)
        wearOsManager.startListening()
        wearOsManager.openCompanionApp()
        wearOsManager.sendRideStatus("RECORDING")
        if (useSimulator) {
            stopTrackingRealData()
            simulator.start()
        } else {
            simulator.stop()
            accumulator.onPowerSample(bleSensorManager.powerFlow.value)
            synchronized(trackingLock) {
                lastLocation = null
                if (timerJob?.isActive != true || locationJob?.isActive != true || speedSensorJob?.isActive != true) {
                    startTrackingRealData()
                }
            }
        }
    }

    override fun startRide(useSimulator: Boolean): Unit = synchronized(trackingLock) {
        if (_rideStatus.value == RideStatus.IDLE) {
            accumulator.reset()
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
            Log.i(TAG, "Ride started at $now (simulator: $useSimulator)")
        }
        startOrResumeRecording(useSimulator)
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
        wearOsManager.sendRideStatus("PAUSED")
        simulator.stop()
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
        wearOsManager.sendRideStatus("FINISHED")
        simulator.stop()
        stopTrackingRealData()

        _realTelemetry.update {
            it.copy(
                rideEndTime = effectiveEndTime,
                pauseStartTime = null,
                isAutoPaused = false
            )
        }

        val snap = accumulator.snapshot()
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        val formattedEnd = isoFormat.format(Date(effectiveEndTime))
        val formattedStart = rideStartTimeEpochMs?.let { isoFormat.format(Date(it)) } ?: "unknown"
        val formattedPause = pauseStartBeforeFinish?.let { isoFormat.format(Date(it)) } ?: "none"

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
        wearOsManager.sendRideStatus("IDLE")
        wearOsManager.startListening()
        _rideStatus.value = RideStatus.IDLE
        accumulator.reset()
        rideStartTimeEpochMs = null
        rideEndTimeEpochMs = null
        pauseStartTimeEpochMs = null
        isAutoPausedState = false
        consecutiveStoppedSeconds = 0
        consecutiveMovingSeconds = 0
        lastRemindedHour = 0
        _realTelemetry.value = RideTelemetry.initial(speedSource = _speedSource.value)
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

    override fun installWearOsCompanion() {
        wearOsManager.installCompanionApp()
    }
}
