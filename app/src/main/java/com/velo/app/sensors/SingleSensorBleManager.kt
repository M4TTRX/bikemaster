package com.velo.app.sensors

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.velo.app.model.SensorDataType
import com.velo.app.sensors.parser.CscMeasurementParser
import com.velo.app.sensors.parser.CyclingPowerMeasurementParser
import com.velo.app.sensors.parser.HrmMeasurementParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.nordicsemi.android.ble.BleManager
import no.nordicsemi.android.ble.observer.ConnectionObserver
import java.util.UUID

class SingleSensorBleManager(
    context: Context,
    wheelCircumferenceMm: Int = 2105,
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
    private val onDetectedCapabilities: (Set<SensorDataType>) -> Unit = {}
) : BleManager(context) {

    var wheelCircumferenceMm: Int = wheelCircumferenceMm
        set(value) {
            field = value
            cscParser.wheelCircumferenceMm = value
        }

    private val cscParser = CscMeasurementParser(wheelCircumferenceMm)
    private val powerParser = CyclingPowerMeasurementParser()

    companion object {
        const val SPEED_TIMEOUT_MS = 5000L
        const val CADENCE_TIMEOUT_MS = 4500L
        const val POWER_TIMEOUT_MS = 4500L

        val CSC_SERVICE_UUID: UUID = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
        val CSC_MEASUREMENT_UUID: UUID = UUID.fromString("00002A5B-0000-1000-8000-00805f9b34fb")

        val HRM_SERVICE_UUID: UUID = UUID.fromString("0000180D-0000-1000-8000-00805f9b34fb")
        val HRM_MEASUREMENT_UUID: UUID = UUID.fromString("00002A37-0000-1000-8000-00805f9b34fb")

        val CYCLING_POWER_SERVICE_UUID: UUID = UUID.fromString("00001818-0000-1000-8000-00805f9b34fb")
        val CYCLING_POWER_MEASUREMENT_UUID: UUID = UUID.fromString("00002A63-0000-1000-8000-00805f9b34fb")
    }

    private var cscCharacteristic: BluetoothGattCharacteristic? = null
    private var hrmCharacteristic: BluetoothGattCharacteristic? = null
    private var powerCharacteristic: BluetoothGattCharacteristic? = null

    private var capabilitiesResolved = false

    var isManualDisconnect = false
        private set
    var currentDevice: BluetoothDevice? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var reconnectJob: Job? = null

    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val cadenceTimeoutRunnable = Runnable {
        cscParser.clearCrankState()
        powerParser.reset()
        onCadenceUpdate(0)
    }
    private val speedTimeoutRunnable = Runnable {
        cscParser.clearWheelState()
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
                scheduleReconnect(device)
            }

            override fun onDeviceReady(device: BluetoothDevice) {
                reconnectJob?.cancel()
                reconnectJob = null
                onConnectionStateChange(true)
            }

            override fun onDeviceDisconnecting(device: BluetoothDevice) {}

            override fun onDeviceDisconnected(device: BluetoothDevice, reason: Int) {
                clearTimeouts()
                capabilitiesResolved = false
                cscParser.reset()
                powerParser.reset()
                onCadenceUpdate(0)
                onSpeedUpdate(0f, 0.0)
                onPowerUpdate(0)
                onHeartRateUpdate(0)
                onConnectionStateChange(false)
                scheduleReconnect(device)
            }
        })
    }

    fun startConnection(device: BluetoothDevice) {
        currentDevice = device
        isManualDisconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        connect(device)
            .useAutoConnect(false)
            .retry(3, 500)
            .enqueue()
    }

    private fun scheduleReconnect(device: BluetoothDevice) {
        if (isManualDisconnect) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(2500L)
            if (!isManualDisconnect && !isConnected) {
                connect(device)
                    .useAutoConnect(false)
                    .retry(2, 500)
                    .enqueue()
            }
        }
    }

    fun closeClient() {
        isManualDisconnect = true
        reconnectJob?.cancel()
        reconnectJob = null
        clearTimeouts()
        try {
            disconnect().enqueue()
        } catch (e: Exception) {
            // Ignore
        }
        try {
            close()
        } catch (e: Exception) {
            // Ignore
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
            // 1. Cycling Speed and Cadence (0x1816)
            cscCharacteristic?.let { char ->
                setNotificationCallback(char).with { _, data ->
                    val rawBytes = data.value
                    val result = cscParser.parse(rawBytes)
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

            // 2. Heart Rate Measurement (0x180D)
            hrmCharacteristic?.let { char ->
                setNotificationCallback(char).with { _, data ->
                    val hr = HrmMeasurementParser.parseHeartRate(data.value)
                    if (hr != null && enabledDataTypes.contains(SensorDataType.HEART_RATE)) {
                        onHeartRateUpdate(hr)
                    }
                }
                enableNotifications(char).enqueue()
            }

            // 3. Cycling Power Measurement (0x1818)
            powerCharacteristic?.let { char ->
                setNotificationCallback(char).with { _, data ->
                    val result = powerParser.parse(data.value)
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
        }

        override fun onServicesInvalidated() {
            cscCharacteristic = null
            hrmCharacteristic = null
            powerCharacteristic = null
            capabilitiesResolved = false
            cscParser.reset()
            powerParser.reset()
            clearTimeouts()
            onCadenceUpdate(0)
            onSpeedUpdate(0f, 0.0)
            onPowerUpdate(0)
            onHeartRateUpdate(0)
            onConnectionStateChange(false)
        }
    }
}
