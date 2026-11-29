package com.velo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.velo.app.model.RideStatus
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompletedRideTrackingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var bleSensorManager: BleSensorManager
    private lateinit var wearOsManager: WearOsManager
    private lateinit var locationTracker: LocationTracker
    private lateinit var repository: DefaultRideRepository

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings_${System.nanoTime()}.preferences_pb") }
        )
        settingsRepository = SettingsRepository(dataStore)
        bleSensorManager = BleSensorManager()
        wearOsManager = WearOsManager(scope = testScope)
        locationTracker = LocationTracker()
        repository = DefaultRideRepository(
            locationTracker = locationTracker,
            bleSensorManager = bleSensorManager,
            wearOsManager = wearOsManager,
            settingsRepository = settingsRepository,
            scope = testScope
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun testFinishRideGeneratesCompletedRide() {
        assertNull("Initially lastCompletedRide is null", repository.lastCompletedRide.value)

        // Start ride with simulator
        repository.startRide(useSimulator = true)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)

        // Trigger clock ticks to accumulate data
        val baseTime = 1700000000000L
        for (i in 1..5) {
            repository.handleClockTick(currentTimeMs = baseTime + i * 1000L)
        }

        // Finish ride
        repository.finishRide()
        assertEquals(RideStatus.FINISHED, repository.rideStatus.value)

        val completed = repository.lastCompletedRide.value
        assertNotNull("lastCompletedRide should be populated after finishRide", completed)

        completed?.let { ride ->
            assertTrue("Duration should be >= 0", ride.durationSeconds >= 0)
            assertTrue("Location points should be recorded in simulator mode", ride.locationPoints.isNotEmpty())
            assertTrue("Speed samples should be recorded", ride.speedSamples.isNotEmpty())
            assertTrue("Cadence samples should be recorded", ride.cadenceSamples.isNotEmpty())
            assertTrue("Power samples should be recorded", ride.powerSamples.isNotEmpty())
            assertTrue("Heart rate samples should be recorded", ride.heartRateSamples.isNotEmpty())
            assertTrue("HR zone distribution should be tracked", ride.heartRateZoneDurationsSeconds.isNotEmpty())
        }

        // Reset ride
        repository.resetRide()
        assertEquals(RideStatus.IDLE, repository.rideStatus.value)
        assertNull("lastCompletedRide should be reset to null after resetRide", repository.lastCompletedRide.value)
    }

    @Test
    fun testImmediateFinishInSimulatorStillRecordsGpxTrackPoints() {
        repository.startRide(useSimulator = true)
        repository.finishRide()

        val completed = repository.lastCompletedRide.value
        assertNotNull(completed)
        assertTrue(
            "Simulated ride should always record at least 2 location points for GPX/mini-map",
            (completed?.locationPoints?.size ?: 0) >= 2
        )
    }
}
