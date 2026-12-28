package com.velo.app.sensors

import com.velo.app.model.SensorDataType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleSensorManagerTest {

    private class TestScanner : BleScanner {
        private val _discoveredSensors = MutableStateFlow<List<DiscoveredSensor>>(emptyList())
        override val discoveredSensors: StateFlow<List<DiscoveredSensor>> = _discoveredSensors.asStateFlow()

        private val _isScanning = MutableStateFlow(false)
        override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

        override var onError: ((String) -> Unit)? = null

        var startScanningCallCount = 0
        var stopScanningCallCount = 0

        override fun startScanning() {
            startScanningCallCount++
            _isScanning.value = true
        }

        override fun stopScanning() {
            stopScanningCallCount++
            _isScanning.value = false
        }

        fun emitSensors(sensors: List<DiscoveredSensor>) {
            _discoveredSensors.value = sensors
        }

        fun emitError(message: String) {
            onError?.invoke(message)
        }
    }

    @Test
    fun testIsValidBluetoothMacAddress_validFormats() {
        assertTrue(isValidBluetoothMacAddress("00:11:22:33:44:55"))
        assertTrue(isValidBluetoothMacAddress("AA:BB:CC:DD:EE:FF"))
        assertTrue(isValidBluetoothMacAddress("a1:b2:c3:d4:e5:f6"))
        assertTrue(isValidBluetoothMacAddress("D4:36:39:84:B2:C1"))
        assertTrue(isValidBluetoothMacAddress("F1:22:33:44:55:66"))
    }

    @Test
    fun testIsValidBluetoothMacAddress_invalidFormats() {
        assertFalse(isValidBluetoothMacAddress(null))
        assertFalse(isValidBluetoothMacAddress(""))
        assertFalse(isValidBluetoothMacAddress("   "))
        assertFalse(isValidBluetoothMacAddress("invalid-mac"))
        assertFalse(isValidBluetoothMacAddress("00:11:22:33:44"))
        assertFalse(isValidBluetoothMacAddress("00:11:22:33:44:55:66"))
        assertFalse(isValidBluetoothMacAddress("00-11-22-33-44-55"))
        assertFalse(isValidBluetoothMacAddress("00:11:22:33:44:GG"))
        assertFalse(isValidBluetoothMacAddress("00:11:22:33:44:5z"))
        assertFalse(isValidBluetoothMacAddress("Decathlon Dual SPD/CAD"))
    }

    @Test
    fun testConnectDevice_invalidMacDoesNotFlipConnectedFlags() {
        val manager = BleSensorManager(context = null)
        var reportedError: String? = null
        manager.onError = { reportedError = it }

        assertFalse(manager.isSpeedConnected.value)
        assertFalse(manager.isCadenceConnected.value)
        assertFalse(manager.isPowerConnected.value)
        assertFalse(manager.isHeartRateConnected.value)

        manager.connectDevice(
            address = "invalid-mac-address",
            name = "Fake Device"
        )

        assertFalse("Speed connection flag must remain false", manager.isSpeedConnected.value)
        assertFalse("Cadence connection flag must remain false", manager.isCadenceConnected.value)
        assertFalse("Power connection flag must remain false", manager.isPowerConnected.value)
        assertFalse("Heart rate connection flag must remain false", manager.isHeartRateConnected.value)

        assertNotNull("Expected onError callback for invalid MAC address", reportedError)
        assertEquals("Invalid Bluetooth MAC address: invalid-mac-address", reportedError)
    }

    @Test
    fun testConnectDevice_emptyAddressFailsGracefully() {
        val manager = BleSensorManager(context = null)
        var reportedError: String? = null
        manager.onError = { reportedError = it }

        manager.connectDevice(
            address = "",
            name = "Empty Address Device"
        )

        assertFalse(manager.isSpeedConnected.value)
        assertFalse(manager.isCadenceConnected.value)
        assertFalse(manager.isPowerConnected.value)
        assertFalse(manager.isHeartRateConnected.value)
        assertEquals("Invalid Bluetooth MAC address: ", reportedError)
    }

    @Test
    fun testStartScanning_delegatesToProductionScannerWhenMockDisabled(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val prodScanner = TestScanner()
            val mockScanner = TestScanner()

            val manager = BleSensorManager(
                context = null,
                productionScanner = prodScanner,
                mockScanner = mockScanner,
                scope = scope
            )

            manager.startScanning(isMockEnabled = false)
            delay(50L)

            assertEquals(1, prodScanner.startScanningCallCount)
            assertEquals(0, mockScanner.startScanningCallCount)
            assertTrue(manager.isScanning.value)

            val sampleSensors = listOf(
                DiscoveredSensor("Real Sensor", "00:11:22:33:44:55", -60, setOf(SensorDataType.SPEED))
            )
            prodScanner.emitSensors(sampleSensors)
            delay(50L)

            assertEquals(sampleSensors, manager.discoveredSensors.value)

            manager.stopScanning()
            delay(50L)

            assertFalse(manager.isScanning.value)
            assertTrue(prodScanner.stopScanningCallCount >= 1)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun testStartScanning_delegatesToMockScannerWhenMockEnabled(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val prodScanner = TestScanner()
            val mockScanner = TestScanner()

            val manager = BleSensorManager(
                context = null,
                productionScanner = prodScanner,
                mockScanner = mockScanner,
                scope = scope
            )

            manager.startScanning(isMockEnabled = true)
            delay(50L)

            assertEquals(0, prodScanner.startScanningCallCount)
            assertEquals(1, mockScanner.startScanningCallCount)
            assertTrue(manager.isScanning.value)

            val mockSensors = MockBleScanner.DEFAULT_MOCK_SENSORS
            mockScanner.emitSensors(mockSensors)
            delay(50L)

            assertEquals(mockSensors, manager.discoveredSensors.value)

            manager.stopScanning()
            delay(50L)

            assertFalse(manager.isScanning.value)
            assertTrue(mockScanner.stopScanningCallCount >= 1)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun testScannerError_propagatesToBleSensorManagerOnError(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val prodScanner = TestScanner()
            val mockScanner = TestScanner()

            val manager = BleSensorManager(
                context = null,
                productionScanner = prodScanner,
                mockScanner = mockScanner,
                scope = scope
            )

            var reportedError: String? = null
            manager.onError = { reportedError = it }

            manager.startScanning(isMockEnabled = false)
            delay(50L)

            prodScanner.emitError("Bluetooth scan failed (error code 1)")
            assertEquals("Bluetooth scan failed (error code 1)", reportedError)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun testNormalizeBluetoothAddress_trimsAndUppercases() {
        assertEquals("AA:BB:CC:DD:EE:FF", normalizeBluetoothAddress("  aa:bb:cc:dd:ee:ff "))
        assertEquals("00:11:22:33:44:55", normalizeBluetoothAddress("00:11:22:33:44:55"))
    }

    @Test
    fun testConnectedDeviceAddresses_defaultsEmptyAndInvalidConnectDoesNotTrackDesired() {
        val manager = BleSensorManager(context = null)
        assertTrue(manager.connectedDeviceAddresses.value.isEmpty())
        assertTrue(manager.desiredDeviceAddresses.isEmpty())
        assertFalse(manager.isReconnectMonitoringActive)

        manager.connectDevice("not-a-mac", "Bad Sensor")
        assertTrue(manager.desiredDeviceAddresses.isEmpty())
        assertTrue(manager.connectedDeviceAddresses.value.isEmpty())
        assertFalse(manager.isReconnectMonitoringActive)

        manager.retryDisconnectedDevices()
        assertFalse(manager.isReconnectMonitoringActive)

        manager.disconnectDevice("aa:bb:cc:dd:ee:ff")
        manager.disconnectAll()
        assertTrue(manager.desiredDeviceAddresses.isEmpty())
        assertTrue(manager.connectedDeviceAddresses.value.isEmpty())
    }
}
