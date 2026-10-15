package com.velo.app.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class BleScanFiltersTest {

    @Test
    fun testCyclingServiceUuids_containsRequiredBluetoothSigUuids() {
        val cscUuid = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
        val hrmUuid = UUID.fromString("0000180D-0000-1000-8000-00805f9b34fb")
        val powerUuid = UUID.fromString("00001818-0000-1000-8000-00805f9b34fb")

        val expected = listOf(cscUuid, hrmUuid, powerUuid)
        assertEquals(3, BleScanFilters.CYCLING_SERVICE_UUIDS.size)
        assertEquals(expected, BleScanFilters.CYCLING_SERVICE_UUIDS)
        assertTrue(BleScanFilters.CYCLING_SERVICE_UUIDS.contains(SingleSensorBleManager.CSC_SERVICE_UUID))
        assertTrue(BleScanFilters.CYCLING_SERVICE_UUIDS.contains(SingleSensorBleManager.HRM_SERVICE_UUID))
        assertTrue(BleScanFilters.CYCLING_SERVICE_UUIDS.contains(SingleSensorBleManager.CYCLING_POWER_SERVICE_UUID))
    }

    @Test
    fun testScanTimingConstants() {
        assertEquals(5000L, BleScanFilters.SCAN_FILTERED_INITIAL_DURATION_MS)
        assertEquals(15000L, BleScanFilters.SCAN_TOTAL_TIMEOUT_MS)
    }

    @Test
    fun testTransitionToBalancedScan_guardsAgainstInvalidState() {
        // Transition should safely return without exceptions if not scanning or permissions are missing
        BleScanFilters.transitionToBalancedScan(
            scanner = null,
            activeCallback = null,
            isScanning = false,
            hasPermission = false,
            hasDiscoveredSensors = false
        )

        BleScanFilters.transitionToBalancedScan(
            scanner = null,
            activeCallback = null,
            isScanning = true,
            hasPermission = false,
            hasDiscoveredSensors = false
        )

        BleScanFilters.transitionToBalancedScan(
            scanner = null,
            activeCallback = null,
            isScanning = true,
            hasPermission = true,
            hasDiscoveredSensors = true
        )
    }
}
