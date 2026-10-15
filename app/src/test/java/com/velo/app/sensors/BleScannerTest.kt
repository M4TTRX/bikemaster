package com.velo.app.sensors

import com.velo.app.model.SensorDataType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleScannerTest {

    @Test
    fun testMockBleScanner_defaultSensorsDiscovered(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val mockScanner = MockBleScanner(
                scope = scope,
                simulatedScanDelayMs = 50L
            )

            assertFalse(mockScanner.isScanning.value)
            assertTrue(mockScanner.discoveredSensors.value.isEmpty())

            mockScanner.startScanning()
            assertTrue(mockScanner.isScanning.value)

            delay(150L)

            assertFalse(mockScanner.isScanning.value)
            val sensors = mockScanner.discoveredSensors.value
            assertEquals(4, sensors.size)
            assertEquals(MockBleScanner.DEFAULT_MOCK_SENSORS, sensors)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun testMockBleScanner_stopScanningCancelsScan(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val mockScanner = MockBleScanner(
                scope = scope,
                simulatedScanDelayMs = 500L
            )

            mockScanner.startScanning()
            assertTrue(mockScanner.isScanning.value)

            mockScanner.stopScanning()
            assertFalse(mockScanner.isScanning.value)

            delay(100L)
            assertTrue(mockScanner.discoveredSensors.value.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun testMockBleScanner_customMockSensors(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val customSensors = listOf(
                DiscoveredSensor(
                    name = "Test Cadence Sensor",
                    address = "11:22:33:44:55:66",
                    rssi = -50,
                    detectedCapabilities = setOf(SensorDataType.CADENCE)
                )
            )

            val mockScanner = MockBleScanner(
                scope = scope,
                mockSensors = customSensors,
                simulatedScanDelayMs = 0L
            )

            mockScanner.startScanning()
            delay(50L)

            assertFalse(mockScanner.isScanning.value)
            assertEquals(customSensors, mockScanner.discoveredSensors.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun testProductionBleScanner_containsZeroMockDevicesOrAddresses() {
        val scanner = ProductionBleScanner(context = null)
        assertTrue(scanner.discoveredSensors.value.isEmpty())

        for (mockSensor in MockBleScanner.DEFAULT_MOCK_SENSORS) {
            assertFalse(scanner.discoveredSensors.value.contains(mockSensor))
        }
    }

    @Test
    fun testProductionBleScanner_reportsPreconditionErrorWhenAdapterUnavailable(): Unit = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val scanner = ProductionBleScanner(
                context = null,
                scope = scope,
                bluetoothManager = null
            )

            var reportedError: String? = null
            scanner.onError = { reportedError = it }

            scanner.startScanning()

            assertEquals("Bluetooth not supported on this device", reportedError)
            assertFalse(scanner.isScanning.value)
            assertTrue(scanner.discoveredSensors.value.isEmpty())
        } finally {
            scope.cancel()
        }
    }
}
