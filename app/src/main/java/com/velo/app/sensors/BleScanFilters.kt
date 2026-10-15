package com.velo.app.sensors

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import java.util.UUID

object BleScanFilters {
    const val SCAN_FILTERED_INITIAL_DURATION_MS = 5000L
    const val SCAN_TOTAL_TIMEOUT_MS = 15000L

    val CYCLING_SERVICE_UUIDS: List<UUID> = listOf(
        SingleSensorBleManager.CSC_SERVICE_UUID,
        SingleSensorBleManager.HRM_SERVICE_UUID,
        SingleSensorBleManager.CYCLING_POWER_SERVICE_UUID
    )

    fun createCyclingScanFilters(): List<ScanFilter> = CYCLING_SERVICE_UUIDS.map { uuid ->
        ScanFilter.Builder().setServiceUuid(ParcelUuid(uuid)).build()
    }

    fun transitionToBalancedScan(
        scanner: BluetoothLeScanner?,
        activeCallback: ScanCallback?,
        isScanning: Boolean,
        hasPermission: Boolean,
        hasDiscoveredSensors: Boolean
    ) {
        if (!isScanning || !hasPermission) {
            return
        }
        if (scanner == null || activeCallback == null) {
            return
        }
        val nextFilters = if (hasDiscoveredSensors) {
            createCyclingScanFilters()
        } else {
            null
        }
        val balancedSettings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .build()
        try {
            scanner.stopScan(activeCallback)
            scanner.startScan(nextFilters, balancedSettings, activeCallback)
        } catch (ignored: SecurityException) {
            // Scanner transition security exception ignored
        } catch (ignored: IllegalStateException) {
            // Bluetooth state changed or adapter off
        }
    }
}
