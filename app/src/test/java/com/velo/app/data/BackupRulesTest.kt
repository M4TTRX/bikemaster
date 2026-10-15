package com.velo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.velo.app.model.MetricType
import com.velo.app.model.SensorDataType
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BackupRulesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    private fun findProjectFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app", relativePath),
            File("../app", relativePath),
            File("..", relativePath)
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not find file at relative path: $relativePath")
    }

    private fun parseXml(file: File): Element {
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        return builder.parse(file).documentElement
    }

    @Test
    fun testAndroidManifestDeclaresBackupAndDataExtractionRules() {
        val manifestFile = findProjectFile("src/main/AndroidManifest.xml")
        val root = parseXml(manifestFile)
        val appNodes = root.getElementsByTagName("application")
        assertTrue("Manifest must have <application> tag", appNodes.length > 0)
        val app = appNodes.item(0) as Element

        assertEquals("true", app.getAttribute("android:allowBackup"))
        assertEquals("@xml/data_extraction_rules", app.getAttribute("android:dataExtractionRules"))
        assertEquals("@xml/backup_rules", app.getAttribute("android:fullBackupContent"))
    }

    @Test
    fun testDataExtractionRulesFormatAndExclusions() {
        val xmlFile = findProjectFile("src/main/res/xml/data_extraction_rules.xml")
        val root = parseXml(xmlFile)
        assertEquals("data-extraction-rules", root.tagName)

        val cloudBackupNodes = root.getElementsByTagName("cloud-backup")
        assertEquals(1, cloudBackupNodes.length)
        assertDataStoreRules(cloudBackupNodes.item(0) as Element)

        val deviceTransferNodes = root.getElementsByTagName("device-transfer")
        assertEquals(1, deviceTransferNodes.length)
        assertDataStoreRules(deviceTransferNodes.item(0) as Element)
    }

    @Test
    fun testBackupRulesFormatAndExclusions() {
        val xmlFile = findProjectFile("src/main/res/xml/backup_rules.xml")
        val root = parseXml(xmlFile)
        assertEquals("full-backup-content", root.tagName)
        assertDataStoreRules(root)
    }

    private fun assertDataStoreRules(parent: Element) {
        val includeNodes: NodeList = parent.getElementsByTagName("include")
        val excludeNodes: NodeList = parent.getElementsByTagName("exclude")

        var hasDatastoreInclude = false
        for (i in 0 until includeNodes.length) {
            val node = includeNodes.item(i) as Element
            if (node.getAttribute("domain") == "file" && node.getAttribute("path") == "datastore") {
                hasDatastoreInclude = true
            }
        }
        assertTrue("Expected <include domain=\"file\" path=\"datastore\" />", hasDatastoreInclude)

        var hasPairedDevicesExclude = false
        val expectedExcludePath = "datastore/${SettingsRepository.PAIRED_DEVICES_DATASTORE_NAME}.preferences_pb"
        for (i in 0 until excludeNodes.length) {
            val node = excludeNodes.item(i) as Element
            if (node.getAttribute("domain") == "file" && node.getAttribute("path") == expectedExcludePath) {
                hasPairedDevicesExclude = true
            }
        }
        assertTrue(
            "Expected <exclude domain=\"file\" path=\"$expectedExcludePath\" />",
            hasPairedDevicesExclude
        )
    }

    @Test
    fun testSettingsAndPairedDevicesAreIsolatedInSeparateDataStores() = runBlocking {
        val settingsFile = tempFolder.newFile("test_settings.preferences_pb")
        val pairedDevicesFile = tempFolder.newFile("test_paired_devices.preferences_pb")

        val settingsStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { settingsFile }
        )
        val pairedDevicesStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { pairedDevicesFile }
        )

        val repository = SettingsRepository(
            dataStore = settingsStore,
            pairedDevicesDataStore = pairedDevicesStore
        )

        // 1. Save user preferences
        repository.setThemeMode(ThemeMode.LIGHT)
        repository.setUnitSystem(UnitSystem.IMPERIAL)
        repository.setCockpitTile(0, MetricType.HEART_RATE)

        // Verify user preferences saved in settingsStore, not pairedDevicesStore
        assertEquals(ThemeMode.LIGHT, repository.themeModeFlow.first())
        assertEquals(UnitSystem.IMPERIAL, repository.unitSystemFlow.first())
        val settingsPrefs = settingsStore.data.first()
        val pairedPrefs = pairedDevicesStore.data.first()
        assertNotNull(settingsPrefs[SettingsRepository.KEY_THEME_MODE])
        assertNull(pairedPrefs[SettingsRepository.KEY_THEME_MODE])

        // 2. Save paired hardware BLE device
        val sensor = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:11",
            name = "Heart Rate Monitor",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )
        repository.savePairedDevice(sensor)

        // Verify paired device is persisted in pairedDevicesStore and NOT in settingsStore
        val devices = repository.pairedBleDevicesFlow.first()
        assertEquals(1, devices.size)
        assertEquals("AA:BB:CC:DD:EE:11", devices[0].address)

        val updatedPairedPrefs = pairedDevicesStore.data.first()
        val updatedSettingsPrefs = settingsStore.data.first()

        assertNotNull(updatedPairedPrefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES])
        assertEquals(1, updatedPairedPrefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES]?.size)
        assertNull(
            "Settings store must not contain paired hardware addresses",
            updatedSettingsPrefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES]
        )

        // 3. Remove paired device
        repository.removePairedDevice("AA:BB:CC:DD:EE:11")
        val devicesAfterRemove = repository.pairedBleDevicesFlow.first()
        assertTrue(devicesAfterRemove.isEmpty())
        assertNull(
            "Settings store must remain clean after device removal",
            settingsStore.data.first()[SettingsRepository.KEY_PAIRED_BLE_DEVICES]
        )
    }

    @Test
    fun testLegacyPairedDevicesMigratedFromSettingsToPairedDevicesStore() = runBlocking {
        val settingsFile = tempFolder.newFile("test_migration_settings.preferences_pb")
        val pairedDevicesFile = tempFolder.newFile("test_migration_paired.preferences_pb")

        val settingsStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { settingsFile }
        )
        val pairedDevicesStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { pairedDevicesFile }
        )

        // Seed settingsStore with legacy device
        val legacyDevice = PairedBleDevice(
            address = "11:22:33:44:55:66",
            name = "Speed Sensor",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        val serialized = PairedBleDeviceStorage.serialize(legacyDevice)
        settingsStore.edit { prefs ->
            prefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES] = setOf(serialized)
        }

        val repository = SettingsRepository(
            dataStore = settingsStore,
            pairedDevicesDataStore = pairedDevicesStore
        )

        // Before explicit migration, flow should still transparently read legacy devices
        val beforeMigration = repository.pairedBleDevicesFlow.first()
        assertEquals(1, beforeMigration.size)
        assertEquals("11:22:33:44:55:66", beforeMigration[0].address)

        // Perform migration
        repository.migratePairedDevicesIfNeeded()

        // After migration: pairedDevicesStore contains the device, and settingsStore has it purged
        val pairedPrefs = pairedDevicesStore.data.first()
        val settingsPrefs = settingsStore.data.first()

        assertNotNull(pairedPrefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES])
        assertEquals(1, pairedPrefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES]?.size)
        assertNull(
            "Legacy paired devices must be purged from settings DataStore after migration",
            settingsPrefs[SettingsRepository.KEY_PAIRED_BLE_DEVICES]
        )

        // Verify flow still reads correctly from pairedDevicesStore
        val afterMigration = repository.pairedBleDevicesFlow.first()
        assertEquals(1, afterMigration.size)
        assertEquals("11:22:33:44:55:66", afterMigration[0].address)
    }
}
