package com.velo.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.velo.app.model.MetricType
import com.velo.app.model.SensorDataType
import com.velo.app.model.SpeedSource
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.DiscoveredSensor
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList

class RideRepositorySensorReconnectTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var fakeBle: FakeBleSensorManager
    private lateinit var wearOsManager: WearOsManager
    private lateinit var locationTracker: LocationTracker
    private lateinit var repository: DefaultRideRepository

    class FakeBleSensorManager : BleSensorManager() {
        val connectedDevices = CopyOnWriteArrayList<ConnectedCall>()
        val disconnectedDevices = CopyOnWriteArrayList<String>()
        val updatedTypeDevices = CopyOnWriteArrayList<UpdatedTypeCall>()
        var retryDisconnectedCalls = 0

        data class ConnectedCall(
            val address: String,
            val name: String,
            val enabledDataTypes: Set<SensorDataType>
        )

        data class UpdatedTypeCall(
            val address: String,
            val enabledDataTypes: Set<SensorDataType>
        )

        override fun connectDevice(
            address: String,
            name: String,
            enabledDataTypes: Set<SensorDataType>
        ) {
            connectedDevices.add(ConnectedCall(address, name, enabledDataTypes))
        }

        override fun disconnectDevice(address: String) {
            disconnectedDevices.add(address)
        }

        override fun updateSensorEnabledTypes(address: String, enabledTypes: Set<SensorDataType>) {
            updatedTypeDevices.add(UpdatedTypeCall(address, enabledTypes))
        }

        override fun retryDisconnectedDevices() {
            retryDisconnectedCalls++
        }

        fun clearCalls() {
            connectedDevices.clear()
            disconnectedDevices.clear()
            updatedTypeDevices.clear()
            retryDisconnectedCalls = 0
        }
    }

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings_${System.nanoTime()}.preferences_pb") }
        )
        settingsRepository = SettingsRepository(dataStore)
        fakeBle = FakeBleSensorManager()
        wearOsManager = WearOsManager(scope = testScope)
        locationTracker = LocationTracker()
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    private fun createRepository(): DefaultRideRepository {
        return DefaultRideRepository(
            locationTracker = locationTracker,
            bleSensorManager = fakeBle,
            wearOsManager = wearOsManager,
            settingsRepository = settingsRepository,
            scope = testScope
        )
    }

    @Test
    fun testInitialPairedSensorsConnectOnStartup() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Speed Sensor",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        val deviceB = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:02",
            name = "Cadence Sensor",
            detectedCapabilities = setOf(SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.CADENCE)
        )
        settingsRepository.savePairedDevice(deviceA)
        settingsRepository.savePairedDevice(deviceB)

        repository = createRepository()

        // Allow flow collection to run
        delay(200)

        val connectedAddresses = fakeBle.connectedDevices.map { it.address }
        assertEquals(2, connectedAddresses.size)
        assertTrue(connectedAddresses.contains("AA:BB:CC:DD:EE:01"))
        assertTrue(connectedAddresses.contains("AA:BB:CC:DD:EE:02"))
    }

    @Test
    fun testSettingsChangeDoesNotCallConnectDevice() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Heart Rate Monitor",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )
        settingsRepository.savePairedDevice(deviceA)

        repository = createRepository()
        delay(200)

        assertEquals(1, fakeBle.connectedDevices.size)
        fakeBle.clearCalls()

        // Mutate unrelated settings
        settingsRepository.setThemeMode(ThemeMode.LIGHT)
        settingsRepository.setUnitSystem(UnitSystem.IMPERIAL)
        settingsRepository.setSpeedSource(SpeedSource.SPEED_SENSOR)
        settingsRepository.setWheelCircumference(2150)
        settingsRepository.setMockSimulatorEnabled(true)
        settingsRepository.setKeepScreenOnEnabled(false)
        settingsRepository.setCockpitTile(0, MetricType.POWER)
        settingsRepository.setCockpitTileSource(0, "some_source")

        delay(300)

        // Neither connectDevice nor disconnectDevice should be called on settings change
        assertTrue(
            "Expected no connectDevice calls on settings change, found: ${fakeBle.connectedDevices}",
            fakeBle.connectedDevices.isEmpty()
        )
        assertTrue(
            "Expected no disconnectDevice calls on settings change, found: ${fakeBle.disconnectedDevices}",
            fakeBle.disconnectedDevices.isEmpty()
        )
    }

    @Test
    fun testUserDisconnectedSensorStaysDisconnectedAcrossSettingsChanges() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor A",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        val deviceB = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:02",
            name = "Sensor B",
            detectedCapabilities = setOf(SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.CADENCE)
        )
        settingsRepository.savePairedDevice(deviceA)
        settingsRepository.savePairedDevice(deviceB)

        repository = createRepository()
        delay(200)

        fakeBle.clearCalls()

        // Disconnect sensor A
        repository.disconnectSensor("AA:BB:CC:DD:EE:01")
        assertEquals(listOf("AA:BB:CC:DD:EE:01"), fakeBle.disconnectedDevices)
        fakeBle.clearCalls()

        // Mutate settings
        settingsRepository.setThemeMode(ThemeMode.LIGHT)
        settingsRepository.setUnitSystem(UnitSystem.IMPERIAL)
        delay(200)

        // Sensor A must NOT reconnect
        assertTrue(fakeBle.connectedDevices.isEmpty())

        // Pair a new device C
        val deviceC = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:03",
            name = "Sensor C",
            detectedCapabilities = setOf(SensorDataType.POWER),
            enabledDataTypes = setOf(SensorDataType.POWER)
        )
        settingsRepository.savePairedDevice(deviceC)
        delay(200)

        // Only device C should connect; sensor A must stay disconnected!
        val reconnectedAddresses = fakeBle.connectedDevices.map { it.address }
        assertEquals(listOf("AA:BB:CC:DD:EE:03"), reconnectedAddresses)
        assertFalse(reconnectedAddresses.contains("AA:BB:CC:DD:EE:01"))
    }

    @Test
    fun testExplicitConnectSensorReconnectsUserDisconnectedSensor() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor A",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        settingsRepository.savePairedDevice(deviceA)

        repository = createRepository()
        delay(200)

        // Disconnect sensor A
        repository.disconnectSensor("AA:BB:CC:DD:EE:01")
        fakeBle.clearCalls()

        // Explicitly reconnect sensor A
        repository.connectSensor("AA:BB:CC:DD:EE:01")

        assertEquals(1, fakeBle.connectedDevices.size)
        assertEquals("AA:BB:CC:DD:EE:01", fakeBle.connectedDevices[0].address)
        assertEquals(setOf(SensorDataType.SPEED), fakeBle.connectedDevices[0].enabledDataTypes)

        fakeBle.clearCalls()

        // Changing settings now should not cause any reconnect or disconnect
        settingsRepository.setThemeMode(ThemeMode.LIGHT)
        delay(200)
        assertTrue(fakeBle.connectedDevices.isEmpty())
    }

    @Test
    fun testExplicitPairSensorReconnectsUserDisconnectedSensor() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor A",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        settingsRepository.savePairedDevice(deviceA)

        repository = createRepository()
        delay(200)

        repository.disconnectSensor("AA:BB:CC:DD:EE:01")
        fakeBle.clearCalls()

        // Re-pair via pairSensor
        val discovered = DiscoveredSensor(
            name = "Sensor A",
            address = "AA:BB:CC:DD:EE:01",
            rssi = -60,
            detectedCapabilities = setOf(SensorDataType.SPEED)
        )
        repository.pairSensor(discovered)
        delay(200)

        val connected = fakeBle.connectedDevices.map { it.address }
        assertTrue(connected.contains("AA:BB:CC:DD:EE:01"))
    }

    @Test
    fun testDiffUnpairsAndDisconnectsSensor() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor A",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        val deviceB = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:02",
            name = "Sensor B",
            detectedCapabilities = setOf(SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.CADENCE)
        )
        settingsRepository.savePairedDevice(deviceA)
        settingsRepository.savePairedDevice(deviceB)

        repository = createRepository()
        delay(200)

        fakeBle.clearCalls()

        // Unpair sensor A
        repository.unpairSensor("AA:BB:CC:DD:EE:01")
        delay(200)

        assertTrue(fakeBle.disconnectedDevices.contains("AA:BB:CC:DD:EE:01"))
        assertFalse(fakeBle.disconnectedDevices.contains("AA:BB:CC:DD:EE:02"))
        assertTrue(fakeBle.connectedDevices.isEmpty())
    }

    @Test
    fun testDiffUpdatesEnabledDataTypesWithoutReconnecting() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Dual Sensor",
            detectedCapabilities = setOf(SensorDataType.SPEED, SensorDataType.CADENCE),
            enabledDataTypes = setOf(SensorDataType.SPEED, SensorDataType.CADENCE)
        )
        settingsRepository.savePairedDevice(deviceA)

        repository = createRepository()
        delay(200)
        fakeBle.clearCalls()

        // Update enabled types in settings
        settingsRepository.updateSensorEnabledTypes("AA:BB:CC:DD:EE:01", setOf(SensorDataType.SPEED))
        delay(200)

        // updateSensorEnabledTypes must be called, but NOT connectDevice!
        assertTrue(fakeBle.connectedDevices.isEmpty())
        assertEquals(1, fakeBle.updatedTypeDevices.size)
        assertEquals("AA:BB:CC:DD:EE:01", fakeBle.updatedTypeDevices[0].address)
        assertEquals(setOf(SensorDataType.SPEED), fakeBle.updatedTypeDevices[0].enabledDataTypes)
    }

    @Test
    fun testBleSensorManagerOnErrorPropagatesToRepositoryErrorMessage(): Unit = runBlocking {
        repository = createRepository()
        assertNull(repository.errorMessage.value)

        fakeBle.onError?.invoke("Bluetooth is turned off")
        assertEquals("Bluetooth is turned off", repository.errorMessage.value)

        repository.clearError()
        assertNull(repository.errorMessage.value)
    }

    @Test
    fun testReconnectPairedSensorsSkipsUserDisconnectedAndRetriesManager() = runBlocking {
        val deviceA = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:01",
            name = "Sensor A",
            detectedCapabilities = setOf(SensorDataType.SPEED),
            enabledDataTypes = setOf(SensorDataType.SPEED)
        )
        val deviceB = PairedBleDevice(
            address = "AA:BB:CC:DD:EE:02",
            name = "Sensor B",
            detectedCapabilities = setOf(SensorDataType.HEART_RATE),
            enabledDataTypes = setOf(SensorDataType.HEART_RATE)
        )
        settingsRepository.savePairedDevice(deviceA)
        settingsRepository.savePairedDevice(deviceB)

        repository = createRepository()
        delay(200)

        repository.disconnectSensor("AA:BB:CC:DD:EE:01")
        fakeBle.clearCalls()

        repository.reconnectPairedSensors()

        val reconnected = fakeBle.connectedDevices.map { it.address }
        assertEquals(listOf("AA:BB:CC:DD:EE:02"), reconnected)
        assertFalse(reconnected.contains("AA:BB:CC:DD:EE:01"))
        assertEquals(1, fakeBle.retryDisconnectedCalls)
    }
}
