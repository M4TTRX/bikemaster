package com.velo.app.sensors

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM
import com.velo.app.model.SensorDataType
import com.velo.app.model.WheelSample
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "BleSensorManager"
private const val MAC_ADDRESS_LENGTH = 17
private const val MAC_SEPARATOR_INTERVAL = 3
private const val MAC_SEPARATOR_OFFSET = 2
private const val MAC_SEPARATOR_CHAR = ':'
private const val RECONNECT_SCAN_WINDOW_MS = 12_000L
private const val RECONNECT_SCAN_POLL_MS = 1_000L
private const val RECONNECT_SCAN_PAUSE_MS = 4_000L
private const val RECONNECT_SCAN_MAX_PAUSE_MS = 30_000L
private const val RECONNECT_MAX_BACKOFF_SHIFT = 3
private const val RECONNECT_RETRY_PAUSE_MS = 5_000L
private const val RECONNECT_DIRECT_FALLBACK_MS = 15_000L
private const val RECONNECT_MIN_ATTEMPT_INTERVAL_MS = 8_000L

internal fun computeReconnectScanPauseMs(cycle: Int): Long {
    if (cycle <= 0) return RECONNECT_SCAN_PAUSE_MS
    val multiplier = 1L shl cycle.coerceAtMost(RECONNECT_MAX_BACKOFF_SHIFT)
    return (RECONNECT_SCAN_PAUSE_MS * multiplier).coerceAtMost(RECONNECT_SCAN_MAX_PAUSE_MS)
}

private val DEFAULT_SENSOR_TYPES = setOf(
    SensorDataType.SPEED,
    SensorDataType.CADENCE,
    SensorDataType.POWER,
    SensorDataType.HEART_RATE
)

internal fun normalizeBluetoothAddress(address: String): String = address.trim().uppercase()

/**
 * Validates whether a given string is a correctly formatted 17-character
 * colon-separated Bluetooth MAC address (e.g. 00:11:22:33:44:55).
 */
fun isValidBluetoothMacAddress(address: String?): Boolean =
    address != null && address.length == MAC_ADDRESS_LENGTH && (0 until MAC_ADDRESS_LENGTH).all { i ->
        val c = address[i]
        if (i % MAC_SEPARATOR_INTERVAL == MAC_SEPARATOR_OFFSET) {
            c == MAC_SEPARATOR_CHAR
        } else {
            (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F')
        }
    }

@Suppress("TooManyFunctions")
open class BleSensorManager(
    private val context: Context? = null,
    productionScanner: BleScanner? = null,
    mockScanner: BleScanner? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) {

    private val bluetoothManager = context?.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val productionScanner: BleScanner = productionScanner ?: ProductionBleScanner(context, scope)
    private val mockScanner: BleScanner = mockScanner ?: MockBleScanner(scope)
    private var activeScanner: BleScanner? = null
    private var scannerForwardJob: Job? = null

    private val _cadenceFlow = MutableStateFlow(0)
    val cadenceFlow: StateFlow<Int> = _cadenceFlow.asStateFlow()

    private val _speedFlow = MutableStateFlow(0f)
    val speedFlow: StateFlow<Float> = _speedFlow.asStateFlow()

    private val _powerFlow = MutableStateFlow(0)
    val powerFlow: StateFlow<Int> = _powerFlow.asStateFlow()

    private val _wheelSampleFlow = MutableSharedFlow<WheelSample>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val wheelSampleFlow: SharedFlow<WheelSample> = _wheelSampleFlow.asSharedFlow()

    private val _heartRateFlow = MutableStateFlow(0)
    val heartRateFlow: StateFlow<Int> = _heartRateFlow.asStateFlow()

    private val _isCadenceConnected = MutableStateFlow(false)
    val isCadenceConnected: StateFlow<Boolean> = _isCadenceConnected.asStateFlow()

    private val _isSpeedConnected = MutableStateFlow(false)
    val isSpeedConnected: StateFlow<Boolean> = _isSpeedConnected.asStateFlow()

    private val _isPowerConnected = MutableStateFlow(false)
    val isPowerConnected: StateFlow<Boolean> = _isPowerConnected.asStateFlow()

    private val _isHeartRateConnected = MutableStateFlow(false)
    val isHeartRateConnected: StateFlow<Boolean> = _isHeartRateConnected.asStateFlow()

    private val _connectedDeviceAddresses = MutableStateFlow<Set<String>>(emptySet())
    val connectedDeviceAddresses: StateFlow<Set<String>> = _connectedDeviceAddresses.asStateFlow()

    private val _discoveredSensors = MutableStateFlow<List<DiscoveredSensor>>(emptyList())
    val discoveredSensors: StateFlow<List<DiscoveredSensor>> = _discoveredSensors.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    internal data class DesiredDevice(
        val address: String,
        val name: String,
        val enabledDataTypes: Set<SensorDataType>
    )

    private var currentWheelCircumferenceMm: Int = DEFAULT_WHEEL_CIRCUMFERENCE_MM
    private val activeClients = ConcurrentHashMap<String, SingleSensorBleManager>()
    private val desiredDevices = ConcurrentHashMap<String, DesiredDevice>()
    private val lastConnectAttemptMs = ConcurrentHashMap<String, Long>()
    private val reconnectLock = Any()
    private var reconnectMonitorJob: Job? = null
    private var isBluetoothReceiverRegistered = false

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            if (state == BluetoothAdapter.STATE_ON) {
                Log.i(TAG, "Bluetooth adapter turned ON; retrying disconnected paired sensors")
                retryDisconnectedDevices()
            }
        }
    }

    var onCapabilitiesResolved: ((address: String, detected: Set<SensorDataType>, enabled: Set<SensorDataType>) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    init {
        val handleScannerError: (String) -> Unit = { errorMsg ->
            telemetryLogger.logWarning(component = TAG, message = errorMsg)
            onError?.invoke(errorMsg)
        }
        this.productionScanner.onError = handleScannerError
        this.mockScanner.onError = handleScannerError
        registerBluetoothStateReceiver()
    }

    val connectedDeviceCount: Int
        get() = activeClients.values.count { it.isConnected }

    fun getConnectedSensorTypes(): Set<SensorDataType> {
        val connected = mutableSetOf<SensorDataType>()
        if (_isSpeedConnected.value) connected.add(SensorDataType.SPEED)
        if (_isCadenceConnected.value) connected.add(SensorDataType.CADENCE)
        if (_isPowerConnected.value) connected.add(SensorDataType.POWER)
        if (_isHeartRateConnected.value) connected.add(SensorDataType.HEART_RATE)
        return connected
    }

    @VisibleForTesting
    internal val desiredDeviceAddresses: Set<String>
        get() = desiredDevices.keys.toSet()

    @VisibleForTesting
    internal val isReconnectMonitoringActive: Boolean
        get() = synchronized(reconnectLock) { reconnectMonitorJob?.isActive == true }

    private fun registerBluetoothStateReceiver() {
        val appContext = context?.applicationContext ?: return
        if (isBluetoothReceiverRegistered) return
        try {
            val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            ContextCompat.registerReceiver(
                appContext,
                bluetoothStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isBluetoothReceiverRegistered = true
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException registering Bluetooth state receiver", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "IllegalArgumentException registering Bluetooth state receiver", e)
        }
    }

    private fun hasPermission(permission: String): Boolean {
        val ctx = context ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
        } else if (permission == Manifest.permission.BLUETOOTH_SCAN) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun setWheelCircumference(circumferenceMm: Int) {
        currentWheelCircumferenceMm = circumferenceMm
        activeClients.values.forEach { client ->
            client.wheelCircumferenceMm = circumferenceMm
        }
    }

    open fun updateSensorEnabledTypes(address: String, enabledTypes: Set<SensorDataType>) {
        val normAddress = normalizeBluetoothAddress(address)
        desiredDevices[normAddress]?.let { existing ->
            desiredDevices[normAddress] = existing.copy(enabledDataTypes = enabledTypes)
        }
        activeClients[normAddress]?.let { client ->
            client.enabledDataTypes = enabledTypes
            if (!enabledTypes.contains(SensorDataType.SPEED)) {
                _speedFlow.value = 0f
            }
            if (!enabledTypes.contains(SensorDataType.CADENCE)) {
                _cadenceFlow.value = 0
            }
            if (!enabledTypes.contains(SensorDataType.POWER)) {
                _powerFlow.value = 0
            }
            if (!enabledTypes.contains(SensorDataType.HEART_RATE)) {
                _heartRateFlow.value = 0
            }
            updateConnectionFlags()
        }
    }

    private fun updateConnectionFlags() {
        val connectedAddresses = activeClients.entries
            .filter { it.value.isConnected }
            .map { it.key }
            .toSet()
        _connectedDeviceAddresses.value = connectedAddresses

        val hasSpeed = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.SPEED) }
        val hasCadence = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.CADENCE) }
        val hasPower = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.POWER) }
        val hasHr = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.HEART_RATE) }

        _isSpeedConnected.value = hasSpeed
        _isCadenceConnected.value = hasCadence
        _isPowerConnected.value = hasPower
        _isHeartRateConnected.value = hasHr

        if (desiredDevices.keys.any { it !in connectedAddresses }) {
            ensureReconnectMonitoring()
        } else {
            stopReconnectMonitoring()
        }
    }

    open fun startScanning(isMockEnabled: Boolean = false) {
        stopScanning()
        stopReconnectMonitoring()
        _discoveredSensors.value = emptyList()
        _isScanning.value = true

        val scanner = if (isMockEnabled) mockScanner else productionScanner
        activeScanner = scanner
        scanner.onError = { errorMsg -> onError?.invoke(errorMsg) }

        scannerForwardJob = scope.launch {
            launch {
                scanner.discoveredSensors.collect { sensors ->
                    _discoveredSensors.value = sensors
                }
            }
            launch {
                scanner.isScanning.collect { scanning ->
                    _isScanning.value = scanning
                    if (!scanning) {
                        ensureReconnectMonitoring()
                    }
                }
            }
        }

        scanner.startScanning()
    }

    open fun stopScanning() {
        scannerForwardJob?.cancel()
        scannerForwardJob = null
        activeScanner?.stopScanning()
        activeScanner = null
        productionScanner.stopScanning()
        mockScanner.stopScanning()
        _isScanning.value = false
        ensureReconnectMonitoring()
    }

    private fun createSingleSensorClient(
        ctx: Context,
        normAddress: String,
        originalAddress: String,
        effectiveEnabledTypes: Set<SensorDataType>
    ): SingleSensorBleManager {
        return SingleSensorBleManager(
            context = ctx,
            wheelCircumferenceMm = currentWheelCircumferenceMm,
            enabledDataTypes = effectiveEnabledTypes,
            onCadenceUpdate = { rpm ->
                if (activeClients[normAddress]?.enabledDataTypes?.contains(SensorDataType.CADENCE) == true) {
                    _cadenceFlow.value = rpm
                }
            },
            onSpeedUpdate = { speedKmh, distDelta ->
                if (activeClients[normAddress]?.enabledDataTypes?.contains(SensorDataType.SPEED) == true) {
                    _speedFlow.value = speedKmh
                    _wheelSampleFlow.tryEmit(
                        WheelSample(
                            speedKmh = speedKmh,
                            distanceDeltaM = distDelta
                        )
                    )
                }
            },
            onPowerUpdate = { watts ->
                if (activeClients[normAddress]?.enabledDataTypes?.contains(SensorDataType.POWER) == true) {
                    _powerFlow.value = watts
                }
            },
            onHeartRateUpdate = { hr ->
                if (activeClients[normAddress]?.enabledDataTypes?.contains(SensorDataType.HEART_RATE) == true) {
                    _heartRateFlow.value = hr
                }
            },
            onConnectionStateChange = { connected ->
                if (connected) {
                    lastConnectAttemptMs.remove(normAddress)
                }
                updateConnectionFlags()
            },
            onDetectedCapabilities = { detected ->
                val clientRef = activeClients[normAddress]
                if (clientRef != null) {
                    clientRef.enabledDataTypes = detected
                    desiredDevices[normAddress]?.let { desired ->
                        desiredDevices[normAddress] = desired.copy(enabledDataTypes = detected)
                    }
                    onCapabilitiesResolved?.invoke(originalAddress, detected, detected)
                }
                updateConnectionFlags()
            },
            telemetryLogger = telemetryLogger
        )
    }

    private fun connectDiscoveredDevice(device: BluetoothDevice, desired: DesiredDevice) {
        val ctx = context ?: return
        val normAddress = normalizeBluetoothAddress(device.address)
        activeClients[normAddress]?.let { existingClient ->
            if (existingClient.isConnected) {
                existingClient.enabledDataTypes = desired.enabledDataTypes
                updateConnectionFlags()
                return
            }
            existingClient.closeClient()
            activeClients.remove(normAddress)
        }
        val client = createSingleSensorClient(
            ctx = ctx,
            normAddress = normAddress,
            originalAddress = desired.address,
            effectiveEnabledTypes = desired.enabledDataTypes
        )
        activeClients[normAddress] = client
        client.startConnection(device)
    }

    open fun connectDevice(
        address: String,
        name: String,
        enabledDataTypes: Set<SensorDataType> = DEFAULT_SENSOR_TYPES
    ) {
        val adapter = bluetoothAdapter
        val ctx = context
        val validationError = when {
            !isValidBluetoothMacAddress(address) -> "Invalid Bluetooth MAC address: $address"
            adapter == null -> "Bluetooth not supported on this device"
            ctx == null -> "Context unavailable"
            else -> null
        }
        if (validationError != null) {
            Log.e(TAG, "Cannot connect to $address: $validationError")
            telemetryLogger.logWarning(component = TAG, message = validationError)
            onError?.invoke(validationError)
            return
        }

        val normAddress = normalizeBluetoothAddress(address)
        val effectiveTypes = enabledDataTypes.ifEmpty { DEFAULT_SENSOR_TYPES }
        val desired = DesiredDevice(address.trim(), name, effectiveTypes)
        desiredDevices[normAddress] = desired

        val hasConnectPermission = hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        when {
            !hasConnectPermission -> {
                Log.w(TAG, "Bluetooth connect permission missing; deferring connection to $normAddress")
                onError?.invoke("Bluetooth connect permission required")
            }
            !adapter!!.isEnabled -> {
                Log.w(TAG, "Bluetooth adapter is disabled; deferring connection to $normAddress")
            }
            else -> {
                startConnectionForDesiredDevice(adapter, ctx!!, normAddress, desired)
                ensureReconnectMonitoring(immediateLowLatency = true)
            }
        }
    }

    private fun startConnectionForDesiredDevice(
        adapter: BluetoothAdapter,
        ctx: Context,
        normAddress: String,
        desired: DesiredDevice
    ) {
        val existingClient = activeClients[normAddress]
        if (existingClient?.isConnected == true) {
            existingClient.enabledDataTypes = desired.enabledDataTypes
            updateConnectionFlags()
            return
        }
        existingClient?.closeClient()
        activeClients.remove(normAddress)

        try {
            val device = adapter.getRemoteDevice(normAddress)
            lastConnectAttemptMs[normAddress] = System.currentTimeMillis()
            val client = createSingleSensorClient(ctx, normAddress, desired.address, desired.enabledDataTypes)
            activeClients[normAddress] = client
            client.startConnection(device)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid Bluetooth MAC address '${desired.address}': ${e.message}", e)
            telemetryLogger.logError(component = TAG, message = "Invalid Bluetooth MAC address", throwable = e)
            onError?.invoke("Invalid Bluetooth MAC address: ${desired.address}")
        }
    }

    open fun retryDisconnectedDevices() {
        val missing = desiredDevices.keys - _connectedDeviceAddresses.value
        if (missing.isEmpty()) return

        for (normAddress in missing) {
            lastConnectAttemptMs.remove(normAddress)
        }

        val adapter = bluetoothAdapter
        if (adapter?.isEnabled == true && hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
            attemptDirectConnectForMissing(adapter, missing)
        }
        ensureReconnectMonitoring(immediateLowLatency = true)
    }

    private fun attemptDirectConnectForMissing(adapter: BluetoothAdapter, missing: Set<String>) {
        val now = System.currentTimeMillis()
        for (normAddress in missing) {
            val desired = desiredDevices[normAddress]
            val existing = activeClients[normAddress]
            val lastAttempt = lastConnectAttemptMs[normAddress] ?: 0L
            val shouldAttempt = desired != null &&
                existing?.isConnected != true &&
                now - lastAttempt >= RECONNECT_MIN_ATTEMPT_INTERVAL_MS
            if (shouldAttempt) {
                try {
                    val device = adapter.getRemoteDevice(normAddress)
                    lastConnectAttemptMs[normAddress] = now
                    connectDiscoveredDevice(device, desired!!)
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "Invalid MAC address during reconnect for $normAddress", e)
                } catch (e: SecurityException) {
                    Log.w(TAG, "SecurityException during direct reconnect for $normAddress", e)
                }
            }
        }
    }

    private fun stopReconnectMonitoring() {
        synchronized(reconnectLock) {
            reconnectMonitorJob?.cancel()
            reconnectMonitorJob = null
        }
    }

    private fun ensureReconnectMonitoring(immediateLowLatency: Boolean = false) {
        synchronized(reconnectLock) {
            val hasMissing = desiredDevices.keys.any { it !in _connectedDeviceAddresses.value }
            if (!hasMissing || _isScanning.value) {
                reconnectMonitorJob?.cancel()
                reconnectMonitorJob = null
                return
            }
            if (reconnectMonitorJob?.isActive != true || immediateLowLatency) {
                reconnectMonitorJob?.cancel()
                reconnectMonitorJob = scope.launch {
                    runReconnectMonitorLoop(immediateLowLatency)
                }
            }
        }
    }

    private suspend fun runReconnectMonitorLoop(initialLowLatency: Boolean) {
        var useLowLatency = initialLowLatency
        var cycle = 0
        var currentMissing = desiredDevices.keys - _connectedDeviceAddresses.value
        while (currentMissing.isNotEmpty() && !_isScanning.value) {
            useLowLatency = performReconnectStep(currentMissing, useLowLatency, cycle)
            cycle++
            currentMissing = desiredDevices.keys - _connectedDeviceAddresses.value
        }
    }

    private suspend fun performReconnectStep(
        currentMissing: Set<String>,
        useLowLatency: Boolean,
        cycle: Int
    ): Boolean {
        val adapter = bluetoothAdapter
        val hasConnect = hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        val hasScan = hasPermission(Manifest.permission.BLUETOOTH_SCAN)
        val scanner = if (adapter?.isEnabled == true && hasConnect && hasScan) {
            adapter.bluetoothLeScanner
        } else {
            null
        }
        return when {
            adapter?.isEnabled != true || !hasConnect -> {
                delay(RECONNECT_RETRY_PAUSE_MS)
                useLowLatency
            }
            scanner != null -> {
                runTargetedReconnectScanCycle(scanner, currentMissing, useLowLatency)
                if (desiredDevices.keys.any { it !in _connectedDeviceAddresses.value }) {
                    delay(computeReconnectScanPauseMs(cycle))
                }
                false
            }
            else -> {
                attemptDirectConnectForMissing(adapter, currentMissing)
                delay(RECONNECT_DIRECT_FALLBACK_MS)
                useLowLatency
            }
        }
    }

    private suspend fun runTargetedReconnectScanCycle(
        scanner: BluetoothLeScanner,
        targetAddresses: Set<String>,
        useLowLatency: Boolean
    ) {
        val filters = targetAddresses.mapNotNull { addr ->
            try {
                ScanFilter.Builder().setDeviceAddress(addr).build()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Ignoring invalid reconnect scan filter address $addr", e)
                null
            }
        }
        if (filters.isEmpty()) return

        val scanMode = if (useLowLatency) {
            ScanSettings.SCAN_MODE_LOW_LATENCY
        } else {
            ScanSettings.SCAN_MODE_BALANCED
        }
        val settings = ScanSettings.Builder()
            .setScanMode(scanMode)
            .build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleReconnectScanResult(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "Targeted reconnect scan failed with error code $errorCode")
            }
        }

        val started = try {
            scanner.startScan(filters, settings, callback)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException starting targeted reconnect scan", e)
            false
        } catch (e: IllegalStateException) {
            Log.w(TAG, "IllegalStateException starting targeted reconnect scan", e)
            false
        }
        if (!started) return

        try {
            var elapsedMs = 0L
            while (elapsedMs < RECONNECT_SCAN_WINDOW_MS && !_isScanning.value) {
                if (desiredDevices.keys.none { it !in _connectedDeviceAddresses.value }) {
                    break
                }
                delay(RECONNECT_SCAN_POLL_MS)
                elapsedMs += RECONNECT_SCAN_POLL_MS
            }
        } finally {
            stopReconnectScan(scanner, callback)
        }
    }

    private fun handleReconnectScanResult(device: BluetoothDevice) {
        val normAddress = normalizeBluetoothAddress(device.address)
        val desired = desiredDevices[normAddress]
        val now = System.currentTimeMillis()
        val lastAttempt = lastConnectAttemptMs[normAddress] ?: 0L
        val shouldConnect = desired != null &&
            normAddress !in _connectedDeviceAddresses.value &&
            now - lastAttempt >= RECONNECT_MIN_ATTEMPT_INTERVAL_MS
        if (shouldConnect) {
            lastConnectAttemptMs[normAddress] = now
            Log.i(TAG, "Targeted scan spotted paired sensor $normAddress; initiating connect")
            connectDiscoveredDevice(device, desired!!)
        }
    }

    private fun stopReconnectScan(scanner: BluetoothLeScanner, callback: ScanCallback) {
        if (!hasPermission(Manifest.permission.BLUETOOTH_SCAN)) return
        try {
            scanner.stopScan(callback)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException stopping targeted reconnect scan", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "IllegalStateException stopping targeted reconnect scan", e)
        }
    }

    open fun disconnectDevice(address: String) {
        val normAddress = normalizeBluetoothAddress(address)
        desiredDevices.remove(normAddress)
        lastConnectAttemptMs.remove(normAddress)
        activeClients.remove(normAddress)?.let { client ->
            client.closeClient()
        }
        updateConnectionFlags()
    }

    fun disconnectAll() {
        desiredDevices.clear()
        lastConnectAttemptMs.clear()
        stopReconnectMonitoring()
        stopScanning()
        activeClients.values.forEach { it.closeClient() }
        activeClients.clear()
        _connectedDeviceAddresses.value = emptySet()
        _isCadenceConnected.value = false
        _isSpeedConnected.value = false
        _isPowerConnected.value = false
        _isHeartRateConnected.value = false
        _cadenceFlow.value = 0
        _speedFlow.value = 0f
        _powerFlow.value = 0
        _heartRateFlow.value = 0
    }
}
