package com.velo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.velo.app.model.SensorDataType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PairedBleDeviceStorageTest {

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

    // --- Serialization & Deserialization ---

    @Test
    fun testSerializationToJson() {
        val device = PairedBleDevice(
            address = "D4:36:39:84:B2:C1",
            name = "Decathlon Dual SPD/CAD",
            detectedCapabilities = setOf(SensorDataType.SPEED, SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.CADENCE)
        )
        val json = PairedBleDeviceStorage.serialize(device)
        assertTrue(json.startsWith("{"))
        assertTrue(json.contains("\"address\":\"D4:36:39:84:B2:C1\""))
        assertTrue(json.contains("\"name\":\"Decathlon Dual SPD/CAD\""))

        val decoded = PairedBleDeviceStorage.deserialize(json)
        assertNotNull(decoded)
        assertEquals(device, decoded)
    }

    @Test
    fun testDeserializationNormalizesMacAddress() {
        val json = """{"address":"aa:bb:cc:dd:ee:ff","name":"My Sensor","detectedCapabilities":["SPEED"],"enabledDataTypes":["SPEED"]}"""
        val decoded = PairedBleDeviceStorage.deserialize(json)
        assertNotNull(decoded)
        assertEquals("AA:BB:CC:DD:EE:FF", decoded?.address)
    }

    // Acceptance criterion 1:
    // Device named Sensor|Hacked,Evil saves, loads, and unpairs cleanly without breaking DataStore parsing.
    @Test
    fun testDeviceNamedWithPipesAndCommasSavesAndLoadsCleanly() {
        val evilName = "Sensor|Hacked,Evil"
        val device = PairedBleDevice(
            address = "11:22:33:44:55:66",
            name = evilName,
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        val serialized = PairedBleDeviceStorage.serialize(device)
        val deserialized = PairedBleDeviceStorage.deserialize(serialized)

        assertNotNull(deserialized)
        assertEquals("11:22:33:44:55:66", deserialized?.address)
        assertEquals(evilName, deserialized?.name)
        assertEquals(setOf(SensorDataType.SPEED), deserialized?.detectedCapabilities)
        assertEquals(setOf(SensorDataType.SPEED), deserialized?.enabledDataTypes)
    }

    @Test
    fun testDeviceNamedWithQuotesAndBackslashes() {
        val trickyName = "Sensor \"Pro\" \\ 123"
        val device = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:FF",
            name = trickyName,
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )
        val serialized = PairedBleDeviceStorage.serialize(device)
        val deserialized = PairedBleDeviceStorage.deserialize(serialized)
        assertNotNull(deserialized)
        assertEquals(trickyName, deserialized?.name)
    }

    // --- Sanitization & Validation ---

    @Test
    fun testMacAddressValidation() {
        assertTrue(PairedBleDeviceStorage.isValidMacAddress("00:11:22:33:44:55"))
        assertTrue(PairedBleDeviceStorage.isValidMacAddress("AA:BB:CC:DD:EE:FF"))
        assertTrue(PairedBleDeviceStorage.isValidMacAddress("aa:bb:cc:dd:ee:ff"))
        assertTrue(PairedBleDeviceStorage.isValidMacAddress("a1:B2:c3:D4:e5:F6"))
        assertTrue(PairedBleDeviceStorage.isValidMacAddress(" AA:BB:CC:DD:EE:FF "))

        assertFalse(PairedBleDeviceStorage.isValidMacAddress(null))
        assertFalse(PairedBleDeviceStorage.isValidMacAddress(""))
        assertFalse(PairedBleDeviceStorage.isValidMacAddress("AA:BB:CC:DD:EE"))
        assertFalse(PairedBleDeviceStorage.isValidMacAddress("AA:BB:CC:DD:EE:FF:00"))
        assertFalse(PairedBleDeviceStorage.isValidMacAddress("AA-BB-CC-DD-EE-FF"))
        assertFalse(PairedBleDeviceStorage.isValidMacAddress("GG:BB:CC:DD:EE:FF"))
        assertFalse(PairedBleDeviceStorage.isValidMacAddress("Sensor|Hacked,Evil"))
    }

    @Test
    fun testSanitizeDeviceRejectsInvalidMac() {
        val invalidDevice = PairedBleDevice(
            address = "not-a-mac",
            name = "Test Sensor"
        )
        try {
            PairedBleDeviceStorage.sanitizeDevice(invalidDevice)
            fail("Expected IllegalArgumentException for invalid MAC address")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("Invalid Bluetooth MAC address") == true)
        }
    }

    @Test
    fun testNameTruncationTo32Chars() {
        val longName = "A".repeat(50)
        val sanitized = PairedBleDeviceStorage.sanitizeName(longName)
        assertEquals(32, sanitized.length)
        assertEquals("A".repeat(32), sanitized)
    }

    @Test
    fun testControlCharactersStrippedFromName() {
        val rawName = "Sensor\u0000\u001b[31m\tName\r\n"
        val sanitized = PairedBleDeviceStorage.sanitizeName(rawName)
        assertEquals("Sensor[31mName", sanitized)
        assertFalse(sanitized.any { it.isISOControl() })
    }

    @Test
    fun testAccentedCharactersAndUnicodePreserved() {
        val unicodeName = "Vélo Speed & Cadence 🚴"
        val sanitized = PairedBleDeviceStorage.sanitizeName(unicodeName)
        assertEquals(unicodeName, sanitized)
    }

    @Test
    fun testBlankNameFallback() {
        val fallback = PairedBleDeviceStorage.sanitizeName("   ", "AA:BB:CC:DD:EE:FF")
        assertEquals("BLE Sensor (EE:FF)", fallback)

        val emptyFallback = PairedBleDeviceStorage.sanitizeName("", "")
        assertEquals("Unknown Sensor", emptyFallback)
    }

    // --- Legacy Migration ---

    @Test
    fun testMigrationFromLegacyFourPartPipeFormat() {
        val legacy = "D4:36:39:84:B2:C1|Decathlon Dual SPD/CAD|SPEED,CADENCE|CADENCE"
        val decoded = PairedBleDeviceStorage.deserialize(legacy)
        assertNotNull(decoded)
        assertEquals("D4:36:39:84:B2:C1", decoded?.address)
        assertEquals("Decathlon Dual SPD/CAD", decoded?.name)
        assertEquals(setOf(SensorDataType.SPEED, SensorDataType.CADENCE), decoded?.detectedCapabilities)
        assertEquals(setOf(SensorDataType.CADENCE), decoded?.enabledDataTypes)
    }

    @Test
    fun testMigrationFromLegacyThreePartPipeFormat() {
        val hrLegacy = "HEART_RATE|AA:BB:CC:DD:EE:01|Polar H10"
        val hrDevice = PairedBleDeviceStorage.deserialize(hrLegacy)
        assertNotNull(hrDevice)
        assertEquals("AA:BB:CC:DD:EE:01", hrDevice?.address)
        assertEquals("Polar H10", hrDevice?.name)
        assertEquals(setOf(SensorDataType.HEART_RATE), hrDevice?.detectedCapabilities)
        assertEquals(setOf(SensorDataType.HEART_RATE), hrDevice?.enabledDataTypes)

        val powerLegacy = "POWER|AA:BB:CC:DD:EE:02|Stages L"
        val powerDevice = PairedBleDeviceStorage.deserialize(powerLegacy)
        assertNotNull(powerDevice)
        assertEquals(setOf(SensorDataType.POWER, SensorDataType.CADENCE), powerDevice?.detectedCapabilities)

        val fallbackLegacy = "OTHER|AA:BB:CC:DD:EE:03|Unknown Brand"
        val fallbackDevice = PairedBleDeviceStorage.deserialize(fallbackLegacy)
        assertNotNull(fallbackDevice)
        assertEquals(setOf(SensorDataType.SPEED, SensorDataType.CADENCE), fallbackDevice?.detectedCapabilities)
    }

    @Test
    fun testMalformedStringsReturnNull() {
        assertNull(PairedBleDeviceStorage.deserialize(null))
        assertNull(PairedBleDeviceStorage.deserialize(""))
        assertNull(PairedBleDeviceStorage.deserialize("   "))
        assertNull(PairedBleDeviceStorage.deserialize("only_one_part"))
        assertNull(PairedBleDeviceStorage.deserialize("two|parts"))
        assertNull(PairedBleDeviceStorage.deserialize("NOT_MAC|Name|SPEED|SPEED"))
        assertNull(PairedBleDeviceStorage.deserialize("{broken json"))
    }

    // --- Integration with SettingsRepository & DataStore ---

    @Test
    fun testSettingsRepositorySaveLoadAndUnpairEvilDevice() = runBlocking {
        val dataStoreFile = tempFolder.newFile("settings_evil_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { dataStoreFile }
        )
        val repository = SettingsRepository(dataStore)

        val evilDevice = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor|Hacked,Evil",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )

        // Save
        repository.savePairedDevice(evilDevice)

        // Load
        val loaded = repository.pairedBleDevicesFlow.first()
        assertEquals(1, loaded.size)
        assertEquals(evilDevice.address, loaded[0].address)
        assertEquals("Sensor|Hacked,Evil", loaded[0].name)
        assertEquals(evilDevice.detectedCapabilities, loaded[0].detectedCapabilities)

        // Unpair
        repository.removePairedDevice(evilDevice.address)
        val afterUnpair = repository.pairedBleDevicesFlow.first()
        assertTrue(afterUnpair.isEmpty())
    }

    // Acceptance criterion 2:
    // Two devices where one address is a substring of another's name do not conflict on removal.
    @Test
    fun testTwoDevicesWhereAddressIsSubstringOfNameDoNotConflictOnRemoval() = runBlocking {
        val dataStoreFile = tempFolder.newFile("settings_substring_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { dataStoreFile }
        )
        val repository = SettingsRepository(dataStore)

        val device1 = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor A",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )
        // Device 2's name contains Device 1's MAC address as a substring
        val device2 = PairedBleDevice(
            address = "11:22:33:44:55:66",
            name = "Cadence AA:BB:CC:DD:EE:01",
            detectedCapabilities = setOf(SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.CADENCE)
        )

        repository.savePairedDevice(device1)
        repository.savePairedDevice(device2)

        val initialDevices = repository.pairedBleDevicesFlow.first()
        assertEquals(2, initialDevices.size)

        // Remove Device 1
        repository.removePairedDevice(device1.address)

        val remainingDevices = repository.pairedBleDevicesFlow.first()
        assertEquals(1, remainingDevices.size)
        assertEquals("11:22:33:44:55:66", remainingDevices[0].address)
        assertEquals("Cadence AA:BB:CC:DD:EE:01", remainingDevices[0].name)
    }

    @Test
    fun testLegacyRecordsInPreferencesMigrateToJsonOnSave() = runBlocking {
        val dataStoreFile = tempFolder.newFile("settings_migration_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { dataStoreFile }
        )
        val repository = SettingsRepository(dataStore)

        // Seed with legacy records directly into DataStore
        val legacy4Part = "D4:36:39:84:B2:C1|Decathlon Dual|SPEED,CADENCE|SPEED"
        val legacy3Part = "HEART_RATE|AA:BB:CC:DD:EE:02|Polar H10"
        dataStore.edit { preferences ->
            preferences[SettingsRepository.KEY_PAIRED_BLE_DEVICES] = setOf(legacy4Part, legacy3Part)
        }

        // Verify flow reads both legacy records correctly
        val readList = repository.pairedBleDevicesFlow.first()
        assertEquals(2, readList.size)
        assertTrue(readList.any { it.address == "D4:36:39:84:B2:C1" && it.name == "Decathlon Dual" })
        assertTrue(readList.any { it.address == "AA:BB:CC:DD:EE:02" && it.name == "Polar H10" })

        // Save a new device -> triggers re-serialization of all devices as JSON
        val newDevice = PairedBleDevice(
            address = "99:88:77:66:55:44",
            name = "Power Meter",
            detectedCapabilities = setOf(SensorDataType.POWER),
            enabledDataTypes = setOf(SensorDataType.POWER)
        )
        repository.savePairedDevice(newDevice)

        // Verify raw DataStore entries are now all valid JSON
        val rawPrefs = dataStore.data.first()[SettingsRepository.KEY_PAIRED_BLE_DEVICES] ?: emptySet()
        assertEquals(3, rawPrefs.size)
        assertTrue(rawPrefs.all { it.startsWith("{") && it.endsWith("}") })

        // Verify all 3 devices read back perfectly
        val finalList = repository.pairedBleDevicesFlow.first()
        assertEquals(3, finalList.size)
    }

    @Test
    fun testDeserializeMalformedJsonReturnsNull() {
        val malformedJson = "{\"address\":\"AA:BB:CC:DD:EE:FF\",\"name\":12345"
        val result = PairedBleDeviceStorage.deserialize(malformedJson)
        assertNull(result)
    }

    @Test
    fun testDeserializeLegacyWithInvalidCapabilitySkipsUnknown() {
        val legacy = "AA:BB:CC:DD:EE:FF|My Sensor|SPEED,BOGUS_TYPE,CADENCE|CADENCE"
        val result = PairedBleDeviceStorage.deserialize(legacy)
        assertNotNull(result)
        assertEquals(setOf(SensorDataType.SPEED, SensorDataType.CADENCE), result?.detectedCapabilities)
        assertEquals(setOf(SensorDataType.CADENCE), result?.enabledDataTypes)
    }
}
