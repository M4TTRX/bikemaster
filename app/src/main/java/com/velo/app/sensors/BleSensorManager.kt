package com.velo.app.sensors

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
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

    private val _discoveredSensors = MutableStateFlow<List<DiscoveredSensor>>(emptyList())
    val discoveredSensors: StateFlow<List<DiscoveredSensor>> = _discoveredSensors.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var currentWheelCircumferenceMm: Int = DEFAULT_WHEEL_CIRCUMFERENCE_MM
    private val activeClients = ConcurrentHashMap<String, SingleSensorBleManager>()

    var onCapabilitiesResolved: ((address: String, detected: Set<SensorDataType>, enabled: Set<SensorDataType>) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    init {
        val handleScannerError: (String) -> Unit = { errorMsg ->
            telemetryLogger.logWarning(component = TAG, message = errorMsg)
            onError?.invoke(errorMsg)
        }
        this.productionScanner.onError = handleScannerError
        this.mockScanner.onError = handleScannerError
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

    fun setWheelCircumference(circumferenceMm: Int) {
        currentWheelCircumferenceMm = circumferenceMm
        activeClients.values.forEach { client ->
            client.wheelCircumferenceMm = circumferenceMm
        }
    }

    open fun updateSensorEnabledTypes(address: String, enabledTypes: Set<SensorDataType>) {
        activeClients[address]?.let { client ->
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
        val hasSpeed = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.SPEED) }
        val hasCadence = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.CADENCE) }
        val hasPower = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.POWER) }
        val hasHr = activeClients.values.any { it.isConnected && it.enabledDataTypes.contains(SensorDataType.HEART_RATE) }

        _isSpeedConnected.value = hasSpeed
        _isCadenceConnected.value = hasCadence
        _isPowerConnected.value = hasPower
        _isHeartRateConnected.value = hasHr
    }

    open fun startScanning(isMockEnabled: Boolean = false) {
        stopScanning()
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
    }

    private fun createSingleSensorClient(
        ctx: Context,
        address: String,
        effectiveEnabledTypes: Set<SensorDataType>
    ): SingleSensorBleManager {
        return SingleSensorBleManager(
            context = ctx,
            wheelCircumferenceMm = currentWheelCircumferenceMm,
            enabledDataTypes = effectiveEnabledTypes,
            onCadenceUpdate = { rpm ->
                if (activeClients[address]?.enabledDataTypes?.contains(SensorDataType.CADENCE) == true) {
                    _cadenceFlow.value = rpm
                }
            },
            onSpeedUpdate = { speedKmh, distDelta ->
                if (activeClients[address]?.enabledDataTypes?.contains(SensorDataType.SPEED) == true) {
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
                if (activeClients[address]?.enabledDataTypes?.contains(SensorDataType.POWER) == true) {
                    _powerFlow.value = watts
                }
            },
            onHeartRateUpdate = { hr ->
                if (activeClients[address]?.enabledDataTypes?.contains(SensorDataType.HEART_RATE) == true) {
                    _heartRateFlow.value = hr
                }
            },
            onConnectionStateChange = { _ ->
                updateConnectionFlags()
            },
            onDetectedCapabilities = { detected ->
                val clientRef = activeClients[address]
                if (clientRef != null) {
                    clientRef.enabledDataTypes = detected
                    onCapabilitiesResolved?.invoke(address, detected, detected)
                }
                updateConnectionFlags()
            },
            telemetryLogger = telemetryLogger
        )
    }

    open fun connectDevice(
        address: String,
        name: String,
        enabledDataTypes: Set<SensorDataType> = setOf(
            SensorDataType.SPEED,
            SensorDataType.CADENCE,
            SensorDataType.POWER,
            SensorDataType.HEART_RATE
        )
    ) {
        val adapter = bluetoothAdapter
        val ctx = context
        val validationError = when {
            !isValidBluetoothMacAddress(address) -> "Invalid Bluetooth MAC address: $address"
            adapter == null -> "Bluetooth not supported on this device"
            ctx == null -> "Context unavailable"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) !=
                PackageManager.PERMISSION_GRANTED -> "Bluetooth connect permission required"
            else -> null
        }
        if (validationError != null) {
            Log.e(TAG, "Cannot connect to $address: $validationError")
            telemetryLogger.logWarning(component = TAG, message = validationError)
            onError?.invoke(validationError)
            return
        }

        val effectiveTypes = enabledDataTypes.ifEmpty {
            setOf(
                SensorDataType.SPEED,
                SensorDataType.CADENCE,
                SensorDataType.POWER,
                SensorDataType.HEART_RATE
            )
        }

        activeClients[address]?.let { existingClient ->
            if (existingClient.isConnected) {
                existingClient.enabledDataTypes = effectiveTypes
                updateConnectionFlags()
                return
            }
            existingClient.closeClient()
            activeClients.remove(address)
        }

        try {
            val device = adapter!!.getRemoteDevice(address)
            val client = createSingleSensorClient(ctx!!, address, effectiveTypes)
            activeClients[address] = client
            client.startConnection(device)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid Bluetooth MAC address '$address': ${e.message}", e)
            telemetryLogger.logError(component = TAG, message = "Invalid Bluetooth MAC address", throwable = e)
            onError?.invoke("Invalid Bluetooth MAC address: $address")
        }
    }

    open fun disconnectDevice(address: String) {
        activeClients.remove(address)?.let { client ->
            client.closeClient()
            updateConnectionFlags()
        }
    }

    fun disconnectAll() {
        stopScanning()
        activeClients.values.forEach { it.closeClient() }
        activeClients.clear()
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
