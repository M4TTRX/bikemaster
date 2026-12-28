package com.velo.app.sensors

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM
import com.velo.app.model.SensorDataType
import com.velo.app.sensors.parser.CscMeasurementParser
import com.velo.app.sensors.parser.CyclingPowerMeasurementParser
import com.velo.app.sensors.parser.HrmMeasurementParser
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.nordicsemi.android.ble.BleManager
import no.nordicsemi.android.ble.observer.ConnectionObserver
import java.util.UUID

private const val TAG = "SingleSensorBleManager"

/**
 * BLE Manager managing connection and GATT telemetry parsing for a single BLE sensor device.
 *
 * ## Thread-Safety Model & Owning Context
 * - **Parsers ([cscParser], [powerParser])**: Guarded by [parserLock]. GATT notification callbacks
 *   executing on Nordic BLE threads, timeout runnables executing on [Looper.getMainLooper], and lifecycle
 *   resets all acquire [parserLock] before reading or mutating parser state.
 * - **Reconnection State ([reconnectJob])**: Guarded by [reconnectLock] across connection attempts,
 *   disconnections, and explicit closures.
 * - **Hardware & Lifecycle State**: [isManualDisconnect], [currentDevice], [capabilitiesResolved],
 *   [cscCharacteristic], [hrmCharacteristic], [powerCharacteristic], and [wheelCircumferenceMm] are
 *   marked `@Volatile` for immediate cross-thread visibility.
 */
@Suppress("LongParameterList")
class SingleSensorBleManager(
    context: Context,
    wheelCircumferenceMm: Int = DEFAULT_WHEEL_CIRCUMFERENCE_MM,
    var enabledDataTypes: Set<SensorDataType> = setOf(
        SensorDataType.SPEED,
        SensorDataType.CADENCE,
        SensorDataType.POWER,
        SensorDataType.HEART_RATE
    ),
    private val onCadenceUpdate: (Int) -> Unit = {},
    private val onSpeedUpdate: (speedKmh: Float, distanceDeltaMeters: Double) -> Unit = { _, _ -> },
    private val onPowerUpdate: (Int) -> Unit = {},
    private val onHeartRateUpdate: (Int) -> Unit = {},
    private val onConnectionStateChange: (Boolean) -> Unit = {},
    private val onDetectedCapabilities: (Set<SensorDataType>) -> Unit = {},
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) : BleManager(context) {

    private val parserLock = Any()
    private val reconnectLock = Any()

    @Volatile
    var wheelCircumferenceMm: Int = wheelCircumferenceMm
        set(value) {
            field = value
            synchronized(parserLock) {
                cscParser.wheelCircumferenceMm = value
            }
        }

    private val cscParser = CscMeasurementParser(wheelCircumferenceMm)
    private val powerParser = CyclingPowerMeasurementParser()

    companion object {
        const val SPEED_TIMEOUT_MS = 5000L
        const val CADENCE_TIMEOUT_MS = 4500L
        const val POWER_TIMEOUT_MS = 4500L
        const val MAX_ACTIVE_RECONNECT_ATTEMPTS = 3
        const val BASE_RECONNECT_DELAY_MS = 2500L
        const val MAX_RECONNECT_DELAY_MS = 10_000L

        internal fun computeReconnectDelayMs(attempt: Int): Long {
            if (attempt <= 0) return BASE_RECONNECT_DELAY_MS
            val multiplier = 1L shl attempt.coerceAtMost(2)
            return (BASE_RECONNECT_DELAY_MS * multiplier).coerceAtMost(MAX_RECONNECT_DELAY_MS)
        }

        internal fun shouldUsePassiveAutoConnect(attempt: Int): Boolean {
            return attempt >= MAX_ACTIVE_RECONNECT_ATTEMPTS
        }

        val CSC_SERVICE_UUID: UUID = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
        val CSC_MEASUREMENT_UUID: UUID = UUID.fromString("00002A5B-0000-1000-8000-00805f9b34fb")

        val HRM_SERVICE_UUID: UUID = UUID.fromString("0000180D-0000-1000-8000-00805f9b34fb")
        val HRM_MEASUREMENT_UUID: UUID = UUID.fromString("00002A37-0000-1000-8000-00805f9b34fb")

        val CYCLING_POWER_SERVICE_UUID: UUID = UUID.fromString("00001818-0000-1000-8000-00805f9b34fb")
        val CYCLING_POWER_MEASUREMENT_UUID: UUID = UUID.fromString("00002A63-0000-1000-8000-00805f9b34fb")
    }

    @Volatile
    private var cscCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile
    private var hrmCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile
    private var powerCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    private var capabilitiesResolved = false

    @Volatile
    var isManualDisconnect = false
        private set
    @Volatile
    var currentDevice: BluetoothDevice? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var reconnectJob: Job? = null
    @Volatile
    private var reconnectAttempt = 0

    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val cadenceTimeoutRunnable = Runnable {
        synchronized(parserLock) {
            cscParser.clearCrankState()
            powerParser.reset()
        }
        onCadenceUpdate(0)
    }
    private val speedTimeoutRunnable = Runnable {
        synchronized(parserLock) {
            cscParser.clearWheelState()
        }
        onSpeedUpdate(0f, 0.0)
    }
    private val powerTimeoutRunnable = Runnable {
        onPowerUpdate(0)
    }

    init {
        setConnectionObserver(object : ConnectionObserver {
            override fun onDeviceConnecting(device: BluetoothDevice) {}

            override fun onDeviceConnected(device: BluetoothDevice) {}

            override fun onDeviceFailedToConnect(device: BluetoothDevice, reason: Int) {
                clearTimeouts()
                onConnectionStateChange(false)
                telemetryLogger.logWarning(
                    component = TAG,
                    message = "BLE device failed to connect",
                    attributes = mapOf("gatt_reason" to reason, "attempt" to reconnectAttempt)
                )
                scheduleReconnect(device)
            }

            override fun onDeviceReady(device: BluetoothDevice) {
                synchronized(reconnectLock) {
                    reconnectJob?.cancel()
                    reconnectJob = null
                    reconnectAttempt = 0
                }
                onConnectionStateChange(true)
            }

            override fun onDeviceDisconnecting(device: BluetoothDevice) {}

            override fun onDeviceDisconnected(device: BluetoothDevice, reason: Int) {
                clearTimeouts()
                capabilitiesResolved = false
                synchronized(parserLock) {
                    cscParser.reset()
                    powerParser.reset()
                }
                onCadenceUpdate(0)
                onSpeedUpdate(0f, 0.0)
                onPowerUpdate(0)
                onHeartRateUpdate(0)
                onConnectionStateChange(false)
                if (!isManualDisconnect) {
                    telemetryLogger.logWarning(
                        component = TAG,
                        message = "BLE device disconnected unexpectedly",
                        attributes = mapOf("gatt_reason" to reason)
                    )
                }
                scheduleReconnect(device)
            }
        })
    }

    fun startConnection(device: BluetoothDevice) {
        currentDevice = device
        isManualDisconnect = false
        synchronized(reconnectLock) {
            reconnectJob?.cancel()
            reconnectJob = null
            reconnectAttempt = 0
        }
        connect(device)
            .useAutoConnect(false)
            .retry(3, 500)
            .enqueue()
    }

    private fun scheduleReconnect(device: BluetoothDevice) {
        if (isManualDisconnect) return
        synchronized(reconnectLock) {
            reconnectJob?.cancel()
            val attempt = reconnectAttempt
            if (shouldUsePassiveAutoConnect(attempt)) {
                reconnectJob = null
                connect(device)
                    .useAutoConnect(true)
                    .enqueue()
                return
            }
            reconnectAttempt = attempt + 1
            val delayMs = computeReconnectDelayMs(attempt)
            reconnectJob = scope.launch {
                delay(delayMs)
                if (!isManualDisconnect && !isConnected) {
                    connect(device)
                        .useAutoConnect(false)
                        .retry(2, 500)
                        .enqueue()
                }
            }
        }
    }

    fun closeClient() {
        isManualDisconnect = true
        synchronized(reconnectLock) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
        clearTimeouts()
        try {
            disconnect().enqueue()
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException disconnecting sensor", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "IllegalStateException disconnecting sensor", e)
        }
        try {
            close()
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException closing sensor GATT", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "IllegalStateException closing sensor GATT", e)
        }
    }

    private fun clearTimeouts() {
        timeoutHandler.removeCallbacks(cadenceTimeoutRunnable)
        timeoutHandler.removeCallbacks(speedTimeoutRunnable)
        timeoutHandler.removeCallbacks(powerTimeoutRunnable)
    }

    @Deprecated("Overriding Nordic BleManager deprecated method")
    @Suppress("DEPRECATION")
    override fun getGattCallback(): BleManagerGattCallback = object : BleManagerGattCallback() {
        override fun isRequiredServiceSupported(gatt: BluetoothGatt): Boolean {
            val capabilities = mutableSetOf<SensorDataType>()

            val cscService = gatt.getService(CSC_SERVICE_UUID)
            if (cscService != null) {
                cscCharacteristic = cscService.getCharacteristic(CSC_MEASUREMENT_UUID)
                if (cscCharacteristic != null) {
                    capabilities.add(SensorDataType.SPEED)
                    capabilities.add(SensorDataType.CADENCE)
                }
            }

            val hrmService = gatt.getService(HRM_SERVICE_UUID)
            if (hrmService != null) {
                hrmCharacteristic = hrmService.getCharacteristic(HRM_MEASUREMENT_UUID)
                if (hrmCharacteristic != null) {
                    capabilities.add(SensorDataType.HEART_RATE)
                }
            }

            val powerService = gatt.getService(CYCLING_POWER_SERVICE_UUID)
            if (powerService != null) {
                powerCharacteristic = powerService.getCharacteristic(CYCLING_POWER_MEASUREMENT_UUID)
                if (powerCharacteristic != null) {
                    capabilities.add(SensorDataType.POWER)
                    capabilities.add(SensorDataType.CADENCE)
                }
            }

            if (capabilities.isNotEmpty()) {
                onDetectedCapabilities(capabilities)
            }

            return cscCharacteristic != null || hrmCharacteristic != null || powerCharacteristic != null
        }

        @Deprecated("Overriding Nordic BleManager deprecated method")
        @Suppress("DEPRECATION")
        override fun initialize() {
            cscCharacteristic?.let { initCsc(it) }
            hrmCharacteristic?.let { initHrm(it) }
            powerCharacteristic?.let { initPower(it) }
        }

        private fun initCsc(char: BluetoothGattCharacteristic) {
            setNotificationCallback(char).with { _, data ->
                val rawBytes = data.value
                val result = synchronized(parserLock) {
                    cscParser.parse(rawBytes)
                }
                if (result != null) {
                    // Dynamic capability detection for Decathlon / Van Rysel (single mode: speed OR cadence)
                    val detected = mutableSetOf<SensorDataType>()
                    if (result.hasWheel) detected.add(SensorDataType.SPEED)
                    if (result.hasCrank) detected.add(SensorDataType.CADENCE)
                    if (detected.isNotEmpty() && (!capabilitiesResolved ||
                            (result.hasWheel != enabledDataTypes.contains(SensorDataType.SPEED) &&
                             result.hasCrank != enabledDataTypes.contains(SensorDataType.CADENCE)))) {
                        capabilitiesResolved = true
                        onDetectedCapabilities(detected)
                    }

                    if (result.speedKmh != null && result.distanceDeltaMeters != null &&
                        enabledDataTypes.contains(SensorDataType.SPEED)
                    ) {
                        onSpeedUpdate(result.speedKmh, result.distanceDeltaMeters)
                        timeoutHandler.removeCallbacks(speedTimeoutRunnable)
                        timeoutHandler.postDelayed(speedTimeoutRunnable, SPEED_TIMEOUT_MS)
                    }

                    if (result.cadenceRpm != null && enabledDataTypes.contains(SensorDataType.CADENCE)) {
                        onCadenceUpdate(result.cadenceRpm)
                        timeoutHandler.removeCallbacks(cadenceTimeoutRunnable)
                        timeoutHandler.postDelayed(cadenceTimeoutRunnable, CADENCE_TIMEOUT_MS)
                    }
                }
            }
            enableNotifications(char).enqueue()
        }

        private fun initHrm(char: BluetoothGattCharacteristic) {
            setNotificationCallback(char).with { _, data ->
                val hr = HrmMeasurementParser.parseHeartRate(data.value)
                if (hr != null && enabledDataTypes.contains(SensorDataType.HEART_RATE)) {
                    onHeartRateUpdate(hr)
                }
            }
            enableNotifications(char).enqueue()
        }

        private fun initPower(char: BluetoothGattCharacteristic) {
            setNotificationCallback(char).with { _, data ->
                val result = synchronized(parserLock) {
                    powerParser.parse(data.value)
                }
                if (result != null) {
                    if (enabledDataTypes.contains(SensorDataType.POWER)) {
                        onPowerUpdate(result.instantaneousPowerWatts)
                        timeoutHandler.removeCallbacks(powerTimeoutRunnable)
                        timeoutHandler.postDelayed(powerTimeoutRunnable, POWER_TIMEOUT_MS)
                    }

                    if (result.cadenceRpm != null && enabledDataTypes.contains(SensorDataType.CADENCE)) {
                        onCadenceUpdate(result.cadenceRpm)
                        timeoutHandler.removeCallbacks(cadenceTimeoutRunnable)
                        timeoutHandler.postDelayed(cadenceTimeoutRunnable, CADENCE_TIMEOUT_MS)
                    }
                }
            }
            enableNotifications(char).enqueue()
        }

        override fun onServicesInvalidated() {
            cscCharacteristic = null
            hrmCharacteristic = null
            powerCharacteristic = null
            capabilitiesResolved = false
            synchronized(parserLock) {
                cscParser.reset()
                powerParser.reset()
            }
            clearTimeouts()
            onCadenceUpdate(0)
            onSpeedUpdate(0f, 0.0)
            onPowerUpdate(0)
            onHeartRateUpdate(0)
            onConnectionStateChange(false)
        }
    }
}
