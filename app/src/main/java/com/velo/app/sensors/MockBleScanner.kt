package com.velo.app.sensors

import com.velo.app.model.SensorDataType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Mock implementation of [BleScanner] providing simulated cycling sensors
 * for testing and simulator runs without real BLE hardware.
 */
class MockBleScanner(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    private val mockSensors: List<DiscoveredSensor> = DEFAULT_MOCK_SENSORS,
    private val simulatedScanDelayMs: Long = DEFAULT_SCAN_DELAY_MS
) : BleScanner {

    companion object {
        const val DEFAULT_SCAN_DELAY_MS = 500L

        val DEFAULT_MOCK_SENSORS: List<DiscoveredSensor> = listOf(
            DiscoveredSensor(
                name = "Decathlon Dual SPD/CAD",
                address = "D4:36:39:84:B2:C1",
                rssi = -58,
                detectedCapabilities = setOf(SensorDataType.SPEED, SensorDataType.CADENCE)
            ),
            DiscoveredSensor(
                name = "Stages Power L",
                address = "F1:22:33:44:55:66",
                rssi = -60,
                detectedCapabilities = setOf(SensorDataType.POWER, SensorDataType.CADENCE)
            ),
            DiscoveredSensor(
                name = "Wahoo SPEED & CADENCE",
                address = "C4:7D:CC:12:34:56",
                rssi = -62,
                detectedCapabilities = setOf(SensorDataType.SPEED, SensorDataType.CADENCE)
            ),
            DiscoveredSensor(
                name = "Polar H10 9A28B1",
                address = "00:22:D0:9A:28:B1",
                rssi = -55,
                detectedCapabilities = setOf(SensorDataType.HEART_RATE)
            )
        )
    }

    private val _discoveredSensors = MutableStateFlow<List<DiscoveredSensor>>(emptyList())
    override val discoveredSensors: StateFlow<List<DiscoveredSensor>> = _discoveredSensors.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    override var onError: ((String) -> Unit)? = null

    private var scanJob: Job? = null

    override fun startScanning() {
        stopScanning()
        _discoveredSensors.value = emptyList()
        _isScanning.value = true

        scanJob = scope.launch {
            if (simulatedScanDelayMs > 0) {
                delay(simulatedScanDelayMs)
            }
            if (_isScanning.value) {
                _discoveredSensors.value = mockSensors
                _isScanning.value = false
            }
        }
    }

    override fun stopScanning() {
        scanJob?.cancel()
        scanJob = null
        _isScanning.value = false
    }
}
