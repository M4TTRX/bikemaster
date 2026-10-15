package com.velo.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.sensors.BleSensorManager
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RideRepositoryAutoPauseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var bleSensorManager: BleSensorManager
    private lateinit var wearOsManager: WearOsManager
    private lateinit var locationTracker: LocationTracker
    private lateinit var repository: DefaultRideRepository

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
        dataStore = PreferenceDataStoreFactory.create(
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

    private suspend fun awaitTelemetry(condition: (RideTelemetry) -> Boolean): RideTelemetry {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 1000) {
            val current = repository.telemetry.value
            if (condition(current)) return current
            delay(10)
        }
        return repository.telemetry.value
    }

    @Test
    fun testAutoPauseTriggersAfter6SecondsOfNoMovement() = runBlocking {
        repository.startRide(useSimulator = false)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)
        assertFalse(repository.isAutoPaused)

        var simulatedTime = 1000000L

        // Ticks 1 to 5: stationary (< 1.0 km/h) -> should stay RECORDING
        for (i in 1..5) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
            assertEquals("Tick $i should still be RECORDING", RideStatus.RECORDING, repository.rideStatus.value)
            assertFalse(repository.isAutoPaused)
        }

        // Tick 6: 6th second stationary -> should trigger auto-pause!
        simulatedTime += 1000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        assertEquals("Tick 6 should trigger PAUSED", RideStatus.PAUSED, repository.rideStatus.value)
        assertTrue(repository.isAutoPaused)
        assertEquals(simulatedTime, repository.pauseStartTime)

        val telemetry = awaitTelemetry { it.pauseStartTime == simulatedTime && it.isAutoPaused }
        assertEquals(simulatedTime, telemetry.pauseStartTime)
        assertTrue(telemetry.isAutoPaused)
    }

    @Test
    fun testMovementBefore6SecondsResetsStationaryCounter() = runBlocking {
        repository.startRide(useSimulator = false)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)

        var simulatedTime = 1000000L

        // Stationary for 5 seconds
        for (i in 1..5) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
            assertEquals(RideStatus.RECORDING, repository.rideStatus.value)
        }

        // Brief movement on second 6 (e.g. 15 km/h)
        simulatedTime += 1000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 15.0f, currentTimeMs = simulatedTime)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)

        // Stationary again for 4 seconds -> still should not pause because counter reset
        for (i in 1..4) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
            assertEquals(RideStatus.RECORDING, repository.rideStatus.value)
        }
    }

    @Test
    fun testAutoResumeTriggersAfter3SecondsOfMovement() = runBlocking {
        repository.startRide(useSimulator = false)
        var simulatedTime = 1000000L

        // Trigger auto-pause by being stationary for 6s
        for (i in 1..6) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        }
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        assertTrue(repository.isAutoPaused)

        // Seconds 1 and 2 moving (>= 1.0 km/h) -> should stay PAUSED
        for (i in 1..2) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 18.5f, currentTimeMs = simulatedTime)
            assertEquals("Second $i of moving should stay PAUSED", RideStatus.PAUSED, repository.rideStatus.value)
        }

        // Second 3 moving -> should auto-resume!
        simulatedTime += 1000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 18.5f, currentTimeMs = simulatedTime)
        assertEquals("Second 3 of moving should resume to RECORDING", RideStatus.RECORDING, repository.rideStatus.value)
        assertFalse(repository.isAutoPaused)
        assertNull(repository.pauseStartTime)

        val telemetry = awaitTelemetry { !it.isAutoPaused && it.pauseStartTime == null }
        assertNull(telemetry.pauseStartTime)
        assertFalse(telemetry.isAutoPaused)
    }

    @Test
    fun testStoppingBefore3SecondsResetsMovingCounter() = runBlocking {
        repository.startRide(useSimulator = false)
        var simulatedTime = 1000000L

        // Auto-pause after 6s stationary
        for (i in 1..6) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        }
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)

        // Move for 2 seconds
        for (i in 1..2) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 20.0f, currentTimeMs = simulatedTime)
            assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        }

        // Stop for 1 second -> resets moving counter
        simulatedTime += 1000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)

        // Move for another 2 seconds -> should still be PAUSED
        for (i in 1..2) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 20.0f, currentTimeMs = simulatedTime)
            assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        }
    }

    @Test
    fun testAutoPauseDisabledDoesNotPauseOrResume() = runBlocking {
        settingsRepository.setAutoPauseEnabled(false)

        val repo = DefaultRideRepository(
            locationTracker = locationTracker,
            bleSensorManager = bleSensorManager,
            wearOsManager = wearOsManager,
            settingsRepository = settingsRepository,
            scope = testScope
        )

        // Allow settings flow collection to update repo
        kotlinx.coroutines.delay(200)
        assertFalse(repo.isAutoPauseEnabled.value)

        repo.startRide(useSimulator = false)
        var simulatedTime = 1000000L

        // Stationary for 10 seconds -> should NOT auto-pause
        for (i in 1..10) {
            simulatedTime += 1000L
            repo.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
            assertEquals(RideStatus.RECORDING, repo.rideStatus.value)
        }

        // Manually pause
        repo.pauseRide()
        assertEquals(RideStatus.PAUSED, repo.rideStatus.value)

        // Moving for 10 seconds -> should NOT auto-resume when auto-pause is disabled
        for (i in 1..10) {
            simulatedTime += 1000L
            repo.checkAutoPauseAndReminders(currentSpeedKmh = 25.0f, currentTimeMs = simulatedTime)
            assertEquals(RideStatus.PAUSED, repo.rideStatus.value)
        }
    }

    @Test
    fun testHourlyPauseReminderTriggersEvery3600Seconds() = runBlocking {
        repository.startRide(useSimulator = false)
        var simulatedTime = 1000000L

        val remindedHours = mutableListOf<Int>()
        repository.onPauseReminder = { hours ->
            remindedHours.add(hours)
        }

        // Trigger auto-pause at T0 + 6000
        for (i in 1..6) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        }
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        val pauseStartTime = simulatedTime
        assertEquals(pauseStartTime, repository.pauseStartTime)

        // Advance 3599 seconds of pause -> no reminder yet
        simulatedTime = pauseStartTime + 3599_000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        assertTrue(remindedHours.isEmpty())

        // Advance to 3600 seconds (1 hour) -> reminder 1 fires!
        simulatedTime = pauseStartTime + 3600_000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        assertEquals(listOf(1), remindedHours)

        // Advance to 3601 seconds -> does not fire duplicate for hour 1
        simulatedTime = pauseStartTime + 3601_000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        assertEquals(listOf(1), remindedHours)

        // Advance to 7200 seconds (2 hours) -> reminder 2 fires!
        simulatedTime = pauseStartTime + 7200_000L
        repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        assertEquals(listOf(1, 2), remindedHours)
    }

    @Test
    fun testFinishRideWhilePausedLogsEndAtStartOfPause() = runBlocking {
        repository.startRide(useSimulator = false)
        val startTime = repository.rideStartTime
        assertNotNull(startTime)

        var simulatedTime = startTime!!

        // Auto-pause after 6s
        for (i in 1..6) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        }
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        val pauseStartTime = repository.pauseStartTime
        assertNotNull(pauseStartTime)
        assertEquals(simulatedTime, pauseStartTime)

        // User leaves ride paused for 1 hour (3600 seconds)
        simulatedTime += 3600_000L

        // User finishes ride after 1 hour of pause
        repository.finishRide()

        assertEquals(RideStatus.FINISHED, repository.rideStatus.value)
        // Ride end must be logged at the start of the pause, NOT when the user clicked finish 1 hour later!
        assertEquals("Ride end time must be logged at the start of pause", pauseStartTime, repository.rideEndTime)
        assertFalse(repository.isAutoPaused)

        val telemetry = awaitTelemetry { it.rideEndTime == pauseStartTime && !it.isAutoPaused }
        assertEquals(pauseStartTime, telemetry.rideEndTime)
        assertFalse(telemetry.isAutoPaused)
    }

    @Test
    fun testFinishRideWhileRecordingLogsEndAtCurrentTime() = runBlocking {
        repository.startRide(useSimulator = false)
        val startTime = repository.rideStartTime
        assertNotNull(startTime)

        repository.finishRide()
        assertEquals(RideStatus.FINISHED, repository.rideStatus.value)
        assertNotNull(repository.rideEndTime)
        assertTrue(repository.rideEndTime!! >= startTime!!)

        val telemetry = awaitTelemetry { it.rideEndTime == repository.rideEndTime }
        assertEquals(repository.rideEndTime, telemetry.rideEndTime)
    }

    @Test
    fun testResetRideClearsAllTimestampsAndAutoPauseState() = runBlocking {
        repository.startRide(useSimulator = false)
        var simulatedTime = 1000000L

        for (i in 1..6) {
            simulatedTime += 1000L
            repository.checkAutoPauseAndReminders(currentSpeedKmh = 0.0f, currentTimeMs = simulatedTime)
        }
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        assertTrue(repository.isAutoPaused)
        assertNotNull(repository.pauseStartTime)

        repository.resetRide()
        assertEquals(RideStatus.IDLE, repository.rideStatus.value)
        assertNull(repository.rideStartTime)
        assertNull(repository.rideEndTime)
        assertNull(repository.pauseStartTime)
        assertFalse(repository.isAutoPaused)

        val telemetry = awaitTelemetry {
            it.rideStartTime == null && it.rideEndTime == null && it.pauseStartTime == null && !it.isAutoPaused
        }
        assertNull(telemetry.rideStartTime)
        assertNull(telemetry.rideEndTime)
        assertNull(telemetry.pauseStartTime)
        assertFalse(telemetry.isAutoPaused)
    }
}
