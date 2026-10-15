package com.velo.app.sensors

import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID

object BleScanFilters {
    private const val TAG = "BleScanFilters"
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

    fun startLowLatencyScan(
        scanner: BluetoothLeScanner,
        callback: ScanCallback,
        onError: ((String) -> Unit)?
    ): Boolean {
        return try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(createCyclingScanFilters(), settings, callback)
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting BLE scan", e)
            val msg = e.localizedMessage ?: "Missing permissions"
            onError?.invoke("Bluetooth scan permission denied: $msg")
            false
        } catch (e: IllegalStateException) {
            Log.e(TAG, "IllegalStateException starting BLE scan (adapter may be disabled)", e)
            onError?.invoke("Bluetooth scan failed: adapter not ready")
            false
        }
    }

    fun getScanPreconditionError(adapter: BluetoothAdapter?, hasPermission: Boolean): String {
        return when {
            adapter == null -> "Bluetooth not supported on this device"
            !adapter.isEnabled -> "Bluetooth is turned off"
            !hasPermission -> "Bluetooth scan permission required"
            else -> "Bluetooth scanner unavailable"
        }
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
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException during BLE scan filter transition", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "IllegalStateException during BLE scan filter transition (adapter off or invalid state)", e)
        }
    }
}
