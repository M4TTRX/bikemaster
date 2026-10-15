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
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "DefaultRideRepository"

interface RideRepository {
    val telemetry: StateFlow<RideTelemetry>
    val rideStatus: StateFlow<RideStatus>
    val discoveredSensors: StateFlow<List<DiscoveredSensor>>
    val isScanning: StateFlow<Boolean>
    val isWearOsCompanionInstalled: StateFlow<Boolean>
    val isWearOsConnected: StateFlow<Boolean>
    val errorMessage: StateFlow<String?>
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

    private val _errorMessage = MutableStateFlow<String?>(null)
    override val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    override fun reportError(message: String) {
        _errorMessage.value = message
    }

    override fun clearError() {
        _errorMessage.value = null
    }

    private val _speedSource = MutableStateFlow(SpeedSource.AUTO)

    private val _realTelemetry = MutableStateFlow(
        RideTelemetry(
            speedKmh = 0f,
            maxSpeedKmh = 0f,
            heartRateBpm = 0,
            distanceMeters = 0.0,
            elapsedTimeSeconds = 0L,
            cadenceRpm = 0,
            avgSpeedKmh = 0f,
            elevationGainMeters = 0f,
            powerWatts = 0,
            avgPowerWatts = 0,
            maxPowerWatts = 0,
            isGpsActive = false,
            isHeartRateConnected = false,
            isBleCadenceConnected = false,
            isBleSpeedConnected = false,
            isBlePowerConnected = false,
            speedSource = SpeedSource.AUTO
        )
    )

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

        // Settings observation (speed source, wheel circumference, paired devices, simulator)
        if (settingsRepository != null) {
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
        stopTrackingRealData()
        lastLocation = null

        // 1Hz accurate clock
        timerJob = scope.launch(pipelineDispatcher) {
            while (isActive) {
                delay(1000L)
                if (_rideStatus.value == RideStatus.RECORDING) {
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
        }

        // Wheel sensor speed & distance accumulation: ONLY while RECORDING
        speedSensorJob = scope.launch(pipelineDispatcher) {
            bleSensorManager.wheelSampleFlow.collect { sample ->
                if (_rideStatus.value != RideStatus.RECORDING) return@collect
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
                    if (_rideStatus.value != RideStatus.RECORDING) return@collect
                    val prev = synchronized(trackingLock) {
                        val p = lastLocation
                        lastLocation = location
                        p
                    }
                    val gpsSpeedKmh = (location.speed * 3.6f).coerceAtLeast(0f)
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

    private fun stopTrackingRealData() = synchronized(trackingLock) {
        locationJob?.cancel()
        locationJob = null
        speedSensorJob?.cancel()
        speedSensorJob = null
        timerJob?.cancel()
        timerJob = null
        lastLocation = null
    }

    override fun startRide(useSimulator: Boolean) = synchronized(trackingLock) {
        _errorMessage.value = null
        _useSimulator.value = useSimulator
        if (_rideStatus.value == RideStatus.IDLE) {
            accumulator.reset()
        }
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
            startTrackingRealData()
        }
    }

    override fun pauseRide() = synchronized(trackingLock) {
        _rideStatus.value = RideStatus.PAUSED
        accumulator.setRideStatus(RideStatus.PAUSED)
        wearOsManager.sendRideStatus("PAUSED")
        simulator.stop()
        stopTrackingRealData()
    }

    override fun resumeRide(useSimulator: Boolean) = synchronized(trackingLock) {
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
            startTrackingRealData()
        }
    }

    override fun finishRide() = synchronized(trackingLock) {
        _rideStatus.value = RideStatus.FINISHED
        accumulator.setRideStatus(RideStatus.FINISHED)
        wearOsManager.sendRideStatus("FINISHED")
        simulator.stop()
        stopTrackingRealData()
    }

    override fun resetRide() = synchronized(trackingLock) {
        _errorMessage.value = null
        stopTrackingRealData()
        simulator.stop()
        simulator.reset()
        wearOsManager.sendRideStatus("IDLE")
        wearOsManager.startListening()
        _rideStatus.value = RideStatus.IDLE
        accumulator.reset()
        _realTelemetry.value = RideTelemetry(
            speedKmh = 0f,
            maxSpeedKmh = 0f,
            heartRateBpm = 0,
            distanceMeters = 0.0,
            elapsedTimeSeconds = 0L,
            cadenceRpm = 0,
            avgSpeedKmh = 0f,
            elevationGainMeters = 0f,
            powerWatts = 0,
            avgPowerWatts = 0,
            maxPowerWatts = 0,
            isGpsActive = false,
            isHeartRateConnected = false,
            isBleCadenceConnected = false,
            isBleSpeedConnected = false,
            isBlePowerConnected = false,
            speedSource = _speedSource.value
        )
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
