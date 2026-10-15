package com.velo.app.sensors

import kotlinx.coroutines.flow.StateFlow

/**
 * Interface abstracting Bluetooth Low Energy scanning operations.
 *
 * Allows isolating hardware BLE discovery ([ProductionBleScanner]) from mock/demo
 * sensor generation ([MockBleScanner]) used during development and testing.
 */
interface BleScanner {
    val discoveredSensors: StateFlow<List<DiscoveredSensor>>
    val isScanning: StateFlow<Boolean>
    var onError: ((String) -> Unit)?

    fun startScanning()
    fun stopScanning()
}
