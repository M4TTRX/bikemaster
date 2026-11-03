package com.velo.app.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.velo.app.model.HealthConnectConfig
import com.velo.app.model.MetricType
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SettingsRepository.SETTINGS_DATASTORE_NAME
)
val Context.pairedDevicesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SettingsRepository.PAIRED_DEVICES_DATASTORE_NAME
)

val Context.dataStore: DataStore<Preferences>
    get() = settingsDataStore

@Suppress("TooManyFunctions")
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val pairedDevicesDataStore: DataStore<Preferences> = dataStore
) {

    constructor(context: Context) : this(context.settingsDataStore, context.pairedDevicesDataStore)

    companion object {
        private const val TAG = "SettingsRepository"
        const val SETTINGS_DATASTORE_NAME = "velo_settings"
        const val PAIRED_DEVICES_DATASTORE_NAME = "velo_paired_devices"
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val KEY_MOCK_SIMULATOR = booleanPreferencesKey("mock_simulator_enabled")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_AUTO_PAUSE_ENABLED = booleanPreferencesKey("auto_pause_enabled")
        val KEY_PAIRED_BLE_DEVICES = stringSetPreferencesKey("paired_ble_devices")
        val KEY_SPEED_SOURCE = stringPreferencesKey("speed_source")
        val KEY_WHEEL_CIRCUMFERENCE_MM = intPreferencesKey("wheel_circumference_mm")
        val KEY_COCKPIT_TILES = stringPreferencesKey("cockpit_tiles")
        val KEY_COCKPIT_TILE_SOURCES = stringPreferencesKey("cockpit_tile_sources")
        val KEY_HC_SYNC_ENABLED = booleanPreferencesKey("hc_sync_enabled")
        val KEY_HC_DISMISSED_INVITE = booleanPreferencesKey("hc_dismissed_invite")
        val KEY_HC_SYNC_ROUTE = booleanPreferencesKey("hc_sync_route")
        val KEY_HC_SYNC_SPEED_DISTANCE = booleanPreferencesKey("hc_sync_speed_distance")
        val KEY_HC_SYNC_HEART_RATE = booleanPreferencesKey("hc_sync_heart_rate")
        val KEY_HC_SYNC_POWER = booleanPreferencesKey("hc_sync_power")
        val KEY_HC_SYNC_CADENCE = booleanPreferencesKey("hc_sync_cadence")

        val DEFAULT_TILES = listOf(
            MetricType.DISTANCE,
            MetricType.ELAPSED_TIME,
            MetricType.CADENCE,
            MetricType.POWER,
            MetricType.HEART_RATE,
            MetricType.MAX_SPEED
        )

        const val DEFAULT_WHEEL_CIRCUMFERENCE_MM = com.velo.app.model.DEFAULT_WHEEL_CIRCUMFERENCE_MM

        fun parseTileSources(raw: String?): Map<Int, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            return raw.split(";").mapNotNull { entry ->
                val parts = entry.split("=")
                if (parts.size == 2) {
                    val idx = parts[0].toIntOrNull()
                    if (idx != null) idx to parts[1] else null
                } else null
            }.toMap()
        }

        fun formatTileSources(sources: Map<Int, String>): String {
            return sources.entries.joinToString(";") { "${it.key}=${it.value}" }
        }

        /**
         * Determines the device default unit system using Android ICU LocaleData if available,
         * falling back to country code detection (US/LR/MM/GB -> IMPERIAL), and defaulting to METRIC.
         */
        fun getDefaultDeviceUnitSystem(): UnitSystem {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                try {
                    val uLocale = android.icu.util.ULocale.getDefault()
                    val measurementSystem = android.icu.util.LocaleData.getMeasurementSystem(uLocale)
                    if (measurementSystem == android.icu.util.LocaleData.MeasurementSystem.US ||
                        measurementSystem == android.icu.util.LocaleData.MeasurementSystem.UK
                    ) {
                        return UnitSystem.IMPERIAL
                    } else {
                        return UnitSystem.METRIC
                    }
                } catch (e: UnsupportedOperationException) {
                    Log.w(TAG, "Measurement system not supported, falling back to country detection", e)
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "Invalid locale for measurement system, falling back to country detection", e)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Illegal state determining measurement system, falling back to country detection", e)
                }
            }
            val country = java.util.Locale.getDefault().country.uppercase(java.util.Locale.US)
            return if (country in listOf("US", "LR", "MM", "GB")) {
                UnitSystem.IMPERIAL
            } else {
                UnitSystem.METRIC
            }
        }
    }

    val defaultUnitSystem: UnitSystem = getDefaultDeviceUnitSystem()

    val themeModeFlow: Flow<ThemeMode> = dataStore.data.map { preferences ->
        val name = preferences[KEY_THEME_MODE] ?: ThemeMode.DARK.name
        try {
            ThemeMode.valueOf(name)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Unknown theme mode '$name', defaulting to DARK", e)
            ThemeMode.DARK
        }
    }.distinctUntilChanged()

    val speedSourceFlow: Flow<SpeedSource> = dataStore.data.map { preferences ->
        val name = preferences[KEY_SPEED_SOURCE] ?: SpeedSource.AUTO.name
        try {
            SpeedSource.valueOf(name)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Unknown speed source '$name', defaulting to AUTO", e)
            SpeedSource.AUTO
        }
    }.distinctUntilChanged()

    val wheelCircumferenceFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[KEY_WHEEL_CIRCUMFERENCE_MM] ?: DEFAULT_WHEEL_CIRCUMFERENCE_MM
    }.distinctUntilChanged()

    val unitSystemFlow: Flow<UnitSystem> = dataStore.data.map { preferences ->
        val name = preferences[KEY_UNIT_SYSTEM] ?: defaultUnitSystem.name
        try {
            UnitSystem.valueOf(name)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Unknown unit system '$name', defaulting to $defaultUnitSystem", e)
            defaultUnitSystem
        }
    }.distinctUntilChanged()

    val isMockSimulatorEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[KEY_MOCK_SIMULATOR] ?: false
    }.distinctUntilChanged()

    val isKeepScreenOnEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[KEY_KEEP_SCREEN_ON] ?: true
    }.distinctUntilChanged()

    val isAutoPauseEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[KEY_AUTO_PAUSE_ENABLED] ?: true
    }.distinctUntilChanged()

    val pairedBleDevicesFlow: Flow<List<PairedBleDevice>> = if (pairedDevicesDataStore === dataStore) {
        dataStore.data.map { preferences ->
            val rawSet = preferences[KEY_PAIRED_BLE_DEVICES] ?: emptySet()
            rawSet.mapNotNull { encoded ->
                PairedBleDeviceStorage.deserialize(encoded)
            }.sortedBy { it.address }
        }.distinctUntilChanged()
    } else {
        combine(pairedDevicesDataStore.data, dataStore.data) { pairedPrefs, settingsPrefs ->
            val paired = pairedPrefs[KEY_PAIRED_BLE_DEVICES]
            val effectiveSet = if (paired != null) {
                paired
            } else {
                settingsPrefs[KEY_PAIRED_BLE_DEVICES] ?: emptySet()
            }
            effectiveSet.mapNotNull { encoded ->
                PairedBleDeviceStorage.deserialize(encoded)
            }.sortedBy { it.address }
        }.distinctUntilChanged()
    }

    val cockpitTilesFlow: Flow<List<MetricType>> = dataStore.data.map { preferences ->
        val raw = preferences[KEY_COCKPIT_TILES]
        if (raw.isNullOrBlank()) {
            DEFAULT_TILES
        } else {
            val list = raw.split(",").mapNotNull {
                val trimmed = it.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                try {
                    MetricType.valueOf(trimmed)
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "Unknown cockpit tile metric '$trimmed', ignoring", e)
                    null
                }
            }
            if (list.size >= 6) list.take(6) else DEFAULT_TILES
        }
    }.distinctUntilChanged()

    val cockpitTileSourcesFlow: Flow<Map<Int, String>> = dataStore.data.map { preferences ->
        parseTileSources(preferences[KEY_COCKPIT_TILE_SOURCES])
    }.distinctUntilChanged()

    val healthConnectConfigFlow: Flow<HealthConnectConfig> = dataStore.data.map { preferences ->
        readHealthConnectConfig(preferences)
    }.distinctUntilChanged()

    private fun readHealthConnectConfig(preferences: Preferences): HealthConnectConfig {
        return HealthConnectConfig(
            isSyncEnabled = preferences[KEY_HC_SYNC_ENABLED] ?: true,
            hasDismissedInvite = preferences[KEY_HC_DISMISSED_INVITE] ?: false,
            syncExerciseRoute = preferences[KEY_HC_SYNC_ROUTE] ?: true,
            syncSpeedAndDistance = preferences[KEY_HC_SYNC_SPEED_DISTANCE] ?: true,
            syncHeartRate = preferences[KEY_HC_SYNC_HEART_RATE] ?: true,
            syncPower = preferences[KEY_HC_SYNC_POWER] ?: true,
            syncCadence = preferences[KEY_HC_SYNC_CADENCE] ?: true
        )
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = themeMode.name
        }
    }

    suspend fun setUnitSystem(unitSystem: UnitSystem) {
        dataStore.edit { preferences ->
            preferences[KEY_UNIT_SYSTEM] = unitSystem.name
        }
    }

    suspend fun setSpeedSource(speedSource: SpeedSource) {
        dataStore.edit { preferences ->
            preferences[KEY_SPEED_SOURCE] = speedSource.name
        }
    }

    suspend fun setWheelCircumference(circumferenceMm: Int) {
        dataStore.edit { preferences ->
            preferences[KEY_WHEEL_CIRCUMFERENCE_MM] = circumferenceMm
        }
    }

    suspend fun setMockSimulatorEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_MOCK_SIMULATOR] = enabled
        }
    }

    suspend fun setKeepScreenOnEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_KEEP_SCREEN_ON] = enabled
        }
    }

    suspend fun setAutoPauseEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_AUTO_PAUSE_ENABLED] = enabled
        }
    }

    suspend fun migratePairedDevicesIfNeeded() {
        if (pairedDevicesDataStore === dataStore) return
        val settingsPrefs = dataStore.data.first()
        val legacyDevices = settingsPrefs[KEY_PAIRED_BLE_DEVICES]
        if (!legacyDevices.isNullOrEmpty()) {
            pairedDevicesDataStore.edit { pairedPrefs ->
                val current = pairedPrefs[KEY_PAIRED_BLE_DEVICES] ?: emptySet()
                pairedPrefs[KEY_PAIRED_BLE_DEVICES] = current + legacyDevices
            }
            dataStore.edit { preferences ->
                preferences.remove(KEY_PAIRED_BLE_DEVICES)
            }
        }
    }

    private suspend fun getInitialPairedDeviceRecords(preferences: Preferences): Set<String> {
        val current = preferences[KEY_PAIRED_BLE_DEVICES]
        if (current != null) return current
        return if (pairedDevicesDataStore !== dataStore) {
            dataStore.data.first()[KEY_PAIRED_BLE_DEVICES] ?: emptySet()
        } else {
            emptySet()
        }
    }

    suspend fun savePairedDevice(device: PairedBleDevice) {
        val sanitized = PairedBleDeviceStorage.sanitizeDevice(device)
        pairedDevicesDataStore.edit { preferences ->
            val current = getInitialPairedDeviceRecords(preferences)
            val currentDevices = current.mapNotNull { PairedBleDeviceStorage.deserialize(it) }
            val updated = currentDevices.filterNot {
                it.address.equals(sanitized.address, ignoreCase = true)
            } + sanitized
            preferences[KEY_PAIRED_BLE_DEVICES] = updated.map { PairedBleDeviceStorage.serialize(it) }.toSet()
        }
        if (pairedDevicesDataStore !== dataStore) {
            dataStore.edit { preferences ->
                preferences.remove(KEY_PAIRED_BLE_DEVICES)
            }
        }
    }

    suspend fun updateSensorEnabledTypes(address: String, enabledTypes: Set<SensorDataType>) {
        val targetAddress = address.trim()
        pairedDevicesDataStore.edit { preferences ->
            val current = getInitialPairedDeviceRecords(preferences)
            val currentDevices = current.mapNotNull { PairedBleDeviceStorage.deserialize(it) }
            val updated = currentDevices.map { dev ->
                if (dev.address.equals(targetAddress, ignoreCase = true)) {
                    dev.copy(enabledDataTypes = enabledTypes)
                } else {
                    dev
                }
            }
            preferences[KEY_PAIRED_BLE_DEVICES] = updated.map { PairedBleDeviceStorage.serialize(it) }.toSet()
        }
        if (pairedDevicesDataStore !== dataStore) {
            dataStore.edit { preferences ->
                preferences.remove(KEY_PAIRED_BLE_DEVICES)
            }
        }
    }

    suspend fun updateSensorCapabilities(
        address: String,
        detectedCapabilities: Set<SensorDataType>,
        enabledTypes: Set<SensorDataType>
    ) {
        val targetAddress = address.trim()
        pairedDevicesDataStore.edit { preferences ->
            val current = getInitialPairedDeviceRecords(preferences)
            val currentDevices = current.mapNotNull { PairedBleDeviceStorage.deserialize(it) }
            val updated = currentDevices.map { dev ->
                if (dev.address.equals(targetAddress, ignoreCase = true)) {
                    dev.copy(detectedCapabilities = detectedCapabilities, enabledDataTypes = enabledTypes)
                } else {
                    dev
                }
            }
            preferences[KEY_PAIRED_BLE_DEVICES] = updated.map { PairedBleDeviceStorage.serialize(it) }.toSet()
        }
        if (pairedDevicesDataStore !== dataStore) {
            dataStore.edit { preferences ->
                preferences.remove(KEY_PAIRED_BLE_DEVICES)
            }
        }
    }

    suspend fun removePairedDevice(address: String) {
        val targetAddress = address.trim()
        pairedDevicesDataStore.edit { preferences ->
            val current = getInitialPairedDeviceRecords(preferences)
            val currentDevices = current.mapNotNull { PairedBleDeviceStorage.deserialize(it) }
            val remaining = currentDevices.filterNot {
                it.address.equals(targetAddress, ignoreCase = true)
            }
            preferences[KEY_PAIRED_BLE_DEVICES] = remaining.map { PairedBleDeviceStorage.serialize(it) }.toSet()
        }
        if (pairedDevicesDataStore !== dataStore) {
            dataStore.edit { preferences ->
                preferences.remove(KEY_PAIRED_BLE_DEVICES)
            }
        }
    }

    suspend fun setCockpitTile(slotIndex: Int, metricType: MetricType, sourceId: String? = null) {
        dataStore.edit { preferences ->
            val raw = preferences[KEY_COCKPIT_TILES]
            val currentList = if (raw.isNullOrBlank()) {
                DEFAULT_TILES.toMutableList()
            } else {
                raw.split(",").mapNotNull {
                    val trimmed = it.trim()
                    if (trimmed.isEmpty()) return@mapNotNull null
                    try {
                        MetricType.valueOf(trimmed)
                    } catch (e: IllegalArgumentException) {
                        Log.w(TAG, "Unknown cockpit tile metric '$trimmed', ignoring", e)
                        null
                    }
                }.toMutableList()
            }
            while (currentList.size < 6) {
                currentList.add(DEFAULT_TILES.getOrElse(currentList.size) { MetricType.DISTANCE })
            }
            if (slotIndex in 0 until currentList.size) {
                currentList[slotIndex] = metricType
                preferences[KEY_COCKPIT_TILES] = currentList.joinToString(",") { it.name }
            }

            if (sourceId != null) {
                val currentSources = parseTileSources(preferences[KEY_COCKPIT_TILE_SOURCES]).toMutableMap()
                currentSources[slotIndex] = sourceId
                preferences[KEY_COCKPIT_TILE_SOURCES] = formatTileSources(currentSources)
            }
        }
    }

    suspend fun setCockpitTileSource(slotIndex: Int, sourceId: String) {
        dataStore.edit { preferences ->
            val currentSources = parseTileSources(preferences[KEY_COCKPIT_TILE_SOURCES]).toMutableMap()
            currentSources[slotIndex] = sourceId
            preferences[KEY_COCKPIT_TILE_SOURCES] = formatTileSources(currentSources)
        }
    }

    suspend fun updateHealthConnectConfig(transform: (HealthConnectConfig) -> HealthConnectConfig) {
        dataStore.edit { preferences ->
            val current = readHealthConnectConfig(preferences)
            val transformed = transform(current)
            val updated = if (transformed.isSyncEnabled && !current.isSyncEnabled) {
                transformed.copy(hasDismissedInvite = false)
            } else {
                transformed
            }
            preferences[KEY_HC_SYNC_ENABLED] = updated.isSyncEnabled
            preferences[KEY_HC_DISMISSED_INVITE] = updated.hasDismissedInvite
            preferences[KEY_HC_SYNC_ROUTE] = updated.syncExerciseRoute
            preferences[KEY_HC_SYNC_SPEED_DISTANCE] = updated.syncSpeedAndDistance
            preferences[KEY_HC_SYNC_HEART_RATE] = updated.syncHeartRate
            preferences[KEY_HC_SYNC_POWER] = updated.syncPower
            preferences[KEY_HC_SYNC_CADENCE] = updated.syncCadence
        }
    }
}
