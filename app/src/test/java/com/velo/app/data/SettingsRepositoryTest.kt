package com.velo.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.velo.app.model.MetricType
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings_${System.nanoTime()}.preferences_pb") }
        )
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    // --- Cockpit Tiles Serialization & Deserialization ---

    @Test
    fun testDefaultCockpitTilesWhenUnset() = runBlocking {
        val tiles = repository.cockpitTilesFlow.first()
        assertEquals(SettingsRepository.DEFAULT_TILES, tiles)
        assertEquals(6, tiles.size)
    }

    @Test
    fun testSetAndReadCockpitTiles() = runBlocking {
        repository.setCockpitTile(0, MetricType.HEART_RATE)
        repository.setCockpitTile(1, MetricType.POWER)
        repository.setCockpitTile(2, MetricType.SPEED)
        repository.setCockpitTile(3, MetricType.AVG_SPEED)
        repository.setCockpitTile(4, MetricType.CADENCE)
        repository.setCockpitTile(5, MetricType.DISTANCE)

        val tiles = repository.cockpitTilesFlow.first()
        assertEquals(
            listOf(
                MetricType.HEART_RATE,
                MetricType.POWER,
                MetricType.SPEED,
                MetricType.AVG_SPEED,
                MetricType.CADENCE,
                MetricType.DISTANCE
            ),
            tiles
        )
    }

    @Test
    fun testCockpitTilesFallbackOnCorruptedPreferences() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_COCKPIT_TILES] = "CORRUPTED_VALUE,NOT_AN_ENUM,DISTANCE"
        }

        // Only 1 valid enum parsed, which is < 6, so must fall back to DEFAULT_TILES
        val tiles = repository.cockpitTilesFlow.first()
        assertEquals(SettingsRepository.DEFAULT_TILES, tiles)
    }

    @Test
    fun testCockpitTileSourcesSerializationAndParsing() = runBlocking {
        // Initially empty
        val initialSources = repository.cockpitTileSourcesFlow.first()
        assertTrue(initialSources.isEmpty())

        // Set tile with sourceId
        repository.setCockpitTile(0, MetricType.HEART_RATE, sourceId = "AA:BB:CC:DD:EE:01")
        repository.setCockpitTileSource(2, "AA:BB:CC:DD:EE:02")

        val sources = repository.cockpitTileSourcesFlow.first()
        assertEquals("AA:BB:CC:DD:EE:01", sources[0])
        assertEquals("AA:BB:CC:DD:EE:02", sources[2])

        // Overwrite source
        repository.setCockpitTileSource(0, "AA:BB:CC:DD:EE:99")
        val sourcesAfterUpdate = repository.cockpitTileSourcesFlow.first()
        assertEquals("AA:BB:CC:DD:EE:99", sourcesAfterUpdate[0])
        assertEquals("AA:BB:CC:DD:EE:02", sourcesAfterUpdate[2])
    }

    @Test
    fun testCockpitTileSourcesCorruptedPreferencesIgnored() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_COCKPIT_TILE_SOURCES] = "malformed;not_kv=foo=bar;invalid_idx=abc;1=valid_mac"
        }

        val sources = repository.cockpitTileSourcesFlow.first()
        assertEquals(1, sources.size)
        assertEquals("valid_mac", sources[1])
    }

    @Test
    fun testParseAndFormatTileSourcesHelpers() {
        assertTrue(SettingsRepository.parseTileSources(null).isEmpty())
        assertTrue(SettingsRepository.parseTileSources("").isEmpty())
        assertTrue(SettingsRepository.parseTileSources("   ").isEmpty())

        val parsed = SettingsRepository.parseTileSources("0=dev1;invalid;2=dev2;abc=foo")
        assertEquals(mapOf(0 to "dev1", 2 to "dev2"), parsed)

        val formatted = SettingsRepository.formatTileSources(mapOf(0 to "dev1", 2 to "dev2"))
        assertEquals("0=dev1;2=dev2", formatted)
    }

    // --- Paired Devices Persistence via Repository ---

    @Test
    fun testSaveAndRetrievePairedDevice() = runBlocking {
        val device = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:FF",
            name = "Test HRM",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )

        repository.savePairedDevice(device)
        val devices = repository.pairedBleDevicesFlow.first()
        assertEquals(1, devices.size)
        assertEquals(device, devices[0])

        // Update capabilities
        repository.updateSensorCapabilities(
            address = "AA:BB:CC:DD:EE:FF",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE, SensorDataType.SPEED),
            enabledTypes = setOf(SensorDataType.SPEED)
        )
        val updatedDevices = repository.pairedBleDevicesFlow.first()
        assertEquals(1, updatedDevices.size)
        assertEquals(setOf(SensorDataType.HEART_RATE, SensorDataType.SPEED), updatedDevices[0].detectedCapabilities)
        assertEquals(setOf(SensorDataType.SPEED), updatedDevices[0].enabledDataTypes)

        // Remove device
        repository.removePairedDevice("AA:BB:CC:DD:EE:FF")
        val remaining = repository.pairedBleDevicesFlow.first()
        assertTrue(remaining.isEmpty())
    }

    // --- Settings Enums Fallback on Corruption ---

    @Test
    fun testThemeModeFallbackOnCorruptValue() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_THEME_MODE] = "INVALID_THEME"
        }
        val theme = repository.themeModeFlow.first()
        assertEquals(ThemeMode.DARK, theme)

        repository.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, repository.themeModeFlow.first())
    }

    @Test
    fun testSpeedSourceFallbackOnCorruptValue() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_SPEED_SOURCE] = "NON_EXISTENT_SOURCE"
        }
        val source = repository.speedSourceFlow.first()
        assertEquals(SpeedSource.AUTO, source)

        repository.setSpeedSource(SpeedSource.SPEED_SENSOR)
        assertEquals(SpeedSource.SPEED_SENSOR, repository.speedSourceFlow.first())
    }

    @Test
    fun testUnitSystemFallbackOnCorruptValue() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_UNIT_SYSTEM] = "UNKNOWN_UNITS"
        }
        val units = repository.unitSystemFlow.first()
        assertEquals(repository.defaultUnitSystem, units)

        repository.setUnitSystem(UnitSystem.IMPERIAL)
        assertEquals(UnitSystem.IMPERIAL, repository.unitSystemFlow.first())
    }

    @Test
    fun testWheelCircumferencePersistence() = runBlocking {
        assertEquals(SettingsRepository.DEFAULT_WHEEL_CIRCUMFERENCE_MM, repository.wheelCircumferenceFlow.first())

        repository.setWheelCircumference(2125)
        assertEquals(2125, repository.wheelCircumferenceFlow.first())
    }

    @Test
    fun testBooleanTogglesPersistence() = runBlocking {
        assertFalse(repository.isMockSimulatorEnabled.first())
        repository.setMockSimulatorEnabled(true)
        assertTrue(repository.isMockSimulatorEnabled.first())

        assertTrue(repository.isKeepScreenOnEnabled.first())
        repository.setKeepScreenOnEnabled(false)
        assertFalse(repository.isKeepScreenOnEnabled.first())
    }

    @Test
    fun testDistinctUntilChangedFlowsSuppressUnchangedEmissions() = runBlocking {
        val pairedEmissions = mutableListOf<List<PairedBleDevice>>()
        val unitEmissions = mutableListOf<UnitSystem>()

        val job1 = testScope.launch {
            repository.pairedBleDevicesFlow.collect { pairedEmissions.add(it) }
        }
        val job2 = testScope.launch {
            repository.unitSystemFlow.collect { unitEmissions.add(it) }
        }

        // Wait for initial emissions
        delay(100)
        assertEquals(1, pairedEmissions.size)
        assertEquals(1, unitEmissions.size)

        // Mutate unrelated settings (theme, mock, screen on, wheel circumference)
        repository.setThemeMode(ThemeMode.LIGHT)
        repository.setMockSimulatorEnabled(true)
        repository.setKeepScreenOnEnabled(false)
        repository.setWheelCircumference(2150)
        delay(150)

        // Unrelated flows must NOT have emitted additional values
        assertEquals(1, pairedEmissions.size)
        assertEquals(1, unitEmissions.size)

        job1.cancel()
        job2.cancel()
    }

    @Test
    fun testCorruptThemeModeDefaultsToDark() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_THEME_MODE] = "INVALID_THEME"
        }
        assertEquals(ThemeMode.DARK, repository.themeModeFlow.first())
    }

    @Test
    fun testCorruptSpeedSourceDefaultsToAuto() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_SPEED_SOURCE] = "NON_EXISTENT_SOURCE"
        }
        assertEquals(SpeedSource.AUTO, repository.speedSourceFlow.first())
    }

    @Test
    fun testCorruptUnitSystemDefaultsToDeviceDefault() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_UNIT_SYSTEM] = "UNKNOWN_UNITS"
        }
        assertEquals(repository.defaultUnitSystem, repository.unitSystemFlow.first())
    }

    @Test
    fun testCorruptCockpitTilesFilterInvalidEntries() = runBlocking {
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_COCKPIT_TILES] =
                "SPEED,INVALID_METRIC,POWER,HEART_RATE,DISTANCE,ELAPSED_TIME,CADENCE"
        }
        val tiles = repository.cockpitTilesFlow.first()
        assertEquals(6, tiles.size)
        assertEquals(MetricType.SPEED, tiles[0])
        assertEquals(MetricType.POWER, tiles[1])
    }

    @Test
    fun testAutoPauseEnabledDefaultIsTrue() = runBlocking {
        val isEnabled = repository.isAutoPauseEnabled.first()
        assertTrue("Auto-pause must be enabled by default", isEnabled)
    }

    @Test
    fun testSetAutoPauseEnabled() = runBlocking {
        repository.setAutoPauseEnabled(false)
        assertFalse(repository.isAutoPauseEnabled.first())

        repository.setAutoPauseEnabled(true)
        assertTrue(repository.isAutoPauseEnabled.first())
    }

    // --- Health Connect Config Persistence ---

    @Test
    fun testDefaultHealthConnectConfigWhenUnset() = runBlocking {
        val config = repository.healthConnectConfigFlow.first()
        assertTrue(config.isSyncEnabled)
        assertFalse(config.hasDismissedInvite)
        assertTrue(config.syncExerciseRoute)
        assertTrue(config.syncSpeedAndDistance)
        assertTrue(config.syncHeartRate)
        assertTrue(config.syncPower)
        assertTrue(config.syncCadence)
    }

    @Test
    fun testUpdateAndReadHealthConnectConfig() = runBlocking {
        repository.updateHealthConnectConfig {
            it.copy(
                isSyncEnabled = false,
                hasDismissedInvite = true,
                syncExerciseRoute = false,
                syncPower = false
            )
        }

        val updated = repository.healthConnectConfigFlow.first()
        assertFalse(updated.isSyncEnabled)
        assertTrue(updated.hasDismissedInvite)
        assertFalse(updated.syncExerciseRoute)
        assertTrue(updated.syncSpeedAndDistance)
        assertTrue(updated.syncHeartRate)
        assertFalse(updated.syncPower)
        assertTrue(updated.syncCadence)
    }

    @Test
    fun testReenablingSyncResetsDismissedInvite() = runBlocking {
        repository.updateHealthConnectConfig {
            it.copy(isSyncEnabled = false, hasDismissedInvite = true)
        }
        val disabled = repository.healthConnectConfigFlow.first()
        assertFalse(disabled.isSyncEnabled)
        assertTrue(disabled.hasDismissedInvite)

        repository.updateHealthConnectConfig {
            it.copy(isSyncEnabled = true)
        }
        val reenabled = repository.healthConnectConfigFlow.first()
        assertTrue(reenabled.isSyncEnabled)
        assertFalse(reenabled.hasDismissedInvite)
    }
}
