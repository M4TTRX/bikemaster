package com.velo.app.sensors

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.velo.app.model.SensorDataType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "ProductionBleScanner"
private const val MAC_SUFFIX_LENGTH = 5

/**
 * Production implementation of [BleScanner] operating directly on Android
 * Bluetooth LE hardware. Contains zero mock devices or hardcoded addresses.
 */
class ProductionBleScanner(
    private val context: Context? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    private val bluetoothManager: BluetoothManager? =
        context?.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
) : BleScanner {

    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _discoveredSensors = MutableStateFlow<List<DiscoveredSensor>>(emptyList())
    override val discoveredSensors: StateFlow<List<DiscoveredSensor>> = _discoveredSensors.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    override var onError: ((String) -> Unit)? = null

    private val scanLock = Any()
    private var scanCallback: ScanCallback? = null
    private var scanTimeoutJob: Job? = null

    companion object {
        private val EXCLUDED_DEVICE_KEYWORDS = listOf(
            // Audio / Headphones / Earbuds / Speakers
            "headphone", "headset", "earbud", "buds", "speaker", "sound", "soundbar",
            "bose", "jbl", "sony", "quietcomfort", "wh-", "wf-", "airpod", "earphone",
            "soundcore", "pixel buds", "freebuds", "galaxy buds", "echo", "audio", "beats",
            "marshall", "anker", "jabra", "sennheiser", "skullcandy",
            // TVs / Monitors / Streaming devices
            "tv", "television", "smart tv", "bravia", "samsung tv", "lg webos", "roku",
            "fire tv", "firestick", "chromecast", "apple tv", "shield", "homepod",
            // Printers / Scanners
            "printer", "hp print", "epson", "canon", "brother",
            // Automotive
            "carplay", "android auto", "uconnect", "my car", "sync", "mmi"
        )

        private val CYCLING_BRAND_WHITELIST = listOf(
            // Decathlon cycling brands
            "decathlon", "btwin", "b'twin", "van rysel", "vanrysel", "triban", "elops",
            "rockrider", "geonaute", "domyos", "kiprun",
            // Common cycling & fitness sensor brands
            "speed", "cadence", "csc", "magene", "wahoo", "garmin", "coospo", "cycplus",
            "xoss", "igpsport", "bryton", "stages", "4iiii", "duotrap", "santos", "giant",
            "trek", "bontrager", "specialized", "shimano", "sram", "polar", "tickr", "whoop",
            "h10", "h9", "h7", "scosche", "power", "assioma", "quarq", "rotor", "favero",
            "srm", "inpeak", "look", "lezyne", "cateye", "moofit", "powr labs",
            // Sensor models & signatures
            "s3+", "c406", "bk467", "c50", "hrm808", "hrm-pro", "hrm dual", "kickr", "tacx"
        )

        private val HRM_KEYWORDS = listOf(
            "heart", "hrm", "polar", "tickr", "whoop", "h10", "h9", "h7",
            "moofit", "coospo h", "hrm808", "hrm-pro", "hrm dual"
        )

        private val CSC_KEYWORDS = listOf(
            "speed", "cadence", "csc", "magene", "duotrap", "s3+", "c406", "bk467", "c50",
            "decathlon", "btwin", "b'twin", "van rysel", "vanrysel", "triban", "elops",
            "rockrider", "geonaute"
        )

        private val POWER_KEYWORDS = listOf(
            "power", "stages", "assioma", "4iiii", "quarq", "rotor", "favero", "inpeak", "srm"
        )
    }

    private fun isExcluded(lowerName: String): Boolean {
        return EXCLUDED_DEVICE_KEYWORDS.any { lowerName.contains(it) }
    }

    private fun hasHeartRate(lowerName: String, serviceUuids: List<UUID>): Boolean {
        return serviceUuids.contains(SingleSensorBleManager.HRM_SERVICE_UUID) ||
            HRM_KEYWORDS.any { lowerName.contains(it) }
    }

    private fun detectPower(lowerName: String, serviceUuids: List<UUID>): Set<SensorDataType> {
        val matches = serviceUuids.contains(SingleSensorBleManager.CYCLING_POWER_SERVICE_UUID) ||
            POWER_KEYWORDS.any { lowerName.contains(it) }
        return if (matches) {
            setOf(SensorDataType.POWER, SensorDataType.CADENCE)
        } else {
            emptySet()
        }
    }

    private fun detectSpeedCadence(lowerName: String, serviceUuids: List<UUID>): Set<SensorDataType> {
        val matches = serviceUuids.contains(SingleSensorBleManager.CSC_SERVICE_UUID) ||
            CSC_KEYWORDS.any { lowerName.contains(it) }
        if (!matches) return emptySet()

        val hasSpeedHint = lowerName.contains("speed") || lowerName.contains("spd")
        val hasCadenceHint = lowerName.contains("cadence") || lowerName.contains("cad")
        return when {
            hasSpeedHint && !hasCadenceHint -> setOf(SensorDataType.SPEED)
            hasCadenceHint && !hasSpeedHint -> setOf(SensorDataType.CADENCE)
            else -> setOf(SensorDataType.SPEED, SensorDataType.CADENCE)
        }
    }

    private fun detectCapabilities(
        lowerName: String,
        serviceUuids: List<UUID>
    ): Set<SensorDataType> {
        val detected = mutableSetOf<SensorDataType>()
        if (hasHeartRate(lowerName, serviceUuids)) {
            detected.add(SensorDataType.HEART_RATE)
        }
        detected.addAll(detectSpeedCadence(lowerName, serviceUuids))
        detected.addAll(detectPower(lowerName, serviceUuids))

        val isCyclingBrand = CYCLING_BRAND_WHITELIST.any { lowerName.contains(it) }
        if (isCyclingBrand && detected.isEmpty()) {
            detected.add(SensorDataType.SPEED)
            detected.add(SensorDataType.CADENCE)
        }
        return detected
    }

    private fun createScanCallback(): ScanCallback {
        return object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val rawName = try {
                    if (hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) device.name else null
                } catch (e: SecurityException) {
                    Log.w(TAG, "SecurityException reading device.name for ${device.address}", e)
                    null
                } ?: result.scanRecord?.deviceName

                val address = device.address
                val rssi = result.rssi
                val serviceUuids = result.scanRecord?.serviceUuids?.map { it.uuid } ?: emptyList()
                val lowerName = rawName?.lowercase() ?: ""

                if (isExcluded(lowerName)) return

                val detectedCapabilities = detectCapabilities(lowerName, serviceUuids)

                val hasName = rawName?.isNotBlank() == true
                val hasServices = serviceUuids.isNotEmpty()
                if (!hasName && !hasServices) return

                val cleanName = rawName?.takeIf { it.isNotBlank() }
                    ?: "BLE Sensor (${address.takeLast(MAC_SUFFIX_LENGTH)})"
                val discovered = DiscoveredSensor(cleanName, address, rssi, detectedCapabilities)

                _discoveredSensors.update { list ->
                    val existingIndex = list.indexOfFirst { it.address == address }
                    if (existingIndex >= 0) {
                        val existing = list[existingIndex]
                        val mergedCaps = existing.detectedCapabilities + detectedCapabilities
                        list.toMutableList().apply {
                            set(existingIndex, discovered.copy(detectedCapabilities = mergedCaps))
                        }
                    } else {
                        list + discovered
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.e(TAG, "BLE scan failed with error code $errorCode")
                _isScanning.value = false
                onError?.invoke("Bluetooth scan failed (error code $errorCode)")
            }
        }
    }

    override fun startScanning() {
        stopScanning()
        _discoveredSensors.value = emptyList()
        _isScanning.value = true

        val adapter = bluetoothAdapter
        val isPermitted = hasPermission(Manifest.permission.BLUETOOTH_SCAN)
        val scanner = if (adapter?.isEnabled == true && isPermitted) adapter.bluetoothLeScanner else null

        if (scanner != null) {
            val callback = createScanCallback()
            scanCallback = callback
            if (!BleScanFilters.startLowLatencyScan(scanner, callback, onError)) {
                _isScanning.value = false
            }
        } else {
            val error = BleScanFilters.getScanPreconditionError(adapter, isPermitted)
            Log.w(TAG, error)
            onError?.invoke(error)
            _isScanning.value = false
        }

        scanTimeoutJob = scope.launch {
            delay(BleScanFilters.SCAN_FILTERED_INITIAL_DURATION_MS)
            synchronized(scanLock) {
                BleScanFilters.transitionToBalancedScan(
                    scanner = scanner,
                    activeCallback = scanCallback,
                    isScanning = _isScanning.value,
                    hasPermission = hasPermission(Manifest.permission.BLUETOOTH_SCAN),
                    hasDiscoveredSensors = _discoveredSensors.value.isNotEmpty()
                )
            }

            delay(BleScanFilters.SCAN_TOTAL_TIMEOUT_MS - BleScanFilters.SCAN_FILTERED_INITIAL_DURATION_MS)
            stopScanning()
        }
    }

    override fun stopScanning() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        synchronized(scanLock) {
            scanCallback?.let { callback ->
                try {
                    if (hasPermission(Manifest.permission.BLUETOOTH_SCAN)) {
                        bluetoothAdapter?.bluetoothLeScanner?.stopScan(callback)
                    }
                } catch (e: SecurityException) {
                    Log.w(TAG, "SecurityException stopping BLE scan", e)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "IllegalStateException stopping BLE scan", e)
                }
                scanCallback = null
            }
            _isScanning.value = false
        }
    }

    private fun hasPermission(permission: String): Boolean {
        val ctx = context ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
        } else if (permission == Manifest.permission.BLUETOOTH_SCAN) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
