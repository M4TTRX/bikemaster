package com.velo.app.data

import com.velo.app.model.RideStatus
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Replays state transitions modeled in `docs/formal/RideLifecycle.tla` against
 * [DefaultRideRepository] and checks every TLA+ invariant on the real implementation.
 */
class RideLifecycleModelTest {

    private lateinit var testScope: CoroutineScope
    private lateinit var wearOsManager: WearOsManager
    private lateinit var repository: DefaultRideRepository

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.Default + Job())
        wearOsManager = WearOsManager(scope = testScope)
        repository = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(),
            wearOsManager = wearOsManager,
            scope = testScope
        )
    }

    @After
    fun tearDown() {
        repository.resetRide()
        testScope.cancel()
    }

    private suspend fun assertModelInvariants() {
        val status = repository.rideStatus.value
        val expectedAutoPaused = repository.isAutoPaused
        // AutoPauseOnlyWhilePaused
        if (expectedAutoPaused) {
            assertEquals("Auto-pause must only be active while PAUSED", RideStatus.PAUSED, status)
        }
        val syncedTelemetry = withTimeout(1000L) {
            repository.telemetry.first { it.isAutoPaused == expectedAutoPaused }
        }
        assertEquals(expectedAutoPaused, syncedTelemetry.isAutoPaused)
        // CompletedSavedOnlyWhenFinished
        if (status == RideStatus.FINISHED) {
            assertNotNull("Finished ride must expose lastCompletedRide", repository.lastCompletedRide.value)
        } else {
            assertNull("Non-finished ride must not carry stale lastCompletedRide", repository.lastCompletedRide.value)
        }
        // TrackingStoppedWhenIdleOrFinished
        if (status == RideStatus.IDLE || status == RideStatus.FINISHED) {
            assertFalse("Tracking jobs must stop when $status", repository.isTrackingActive)
        }
        // WearStatusMatchesRide
        assertEquals(
            "Wear companion status must match repository ride status",
            status,
            wearOsManager.lastSentRideStatus
        )
    }

    @Test
    fun tlcLifecycleTraceMatchesRepositoryInvariants() = runBlocking {
        assertModelInvariants()
        assertEquals(RideStatus.IDLE, repository.rideStatus.value)

        // StartRideFromIdle
        repository.startRide(useSimulator = false)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)
        assertModelInvariants()

        // StartRideWhileRecording (idempotent)
        repository.startRide(useSimulator = false)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)
        assertModelInvariants()

        // AutoPause (via 6s stationary clock ticks)
        repeat(6) { repository.handleClockTick(1_000L * (it + 1)) }
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        assertFalse("Manual pause is false; auto-pause is active", !repository.isAutoPaused)
        assertModelInvariants()

        // StartRideFromPaused must clear auto-pause just like resumeRide
        repository.startRide(useSimulator = false)
        assertEquals(RideStatus.RECORDING, repository.rideStatus.value)
        assertFalse("Auto-pause must clear when resuming via startRide", repository.isAutoPaused)
        assertModelInvariants()

        // ManualPause -> FinishRide
        repository.pauseRide()
        assertEquals(RideStatus.PAUSED, repository.rideStatus.value)
        assertFalse(repository.isAutoPaused)
        assertModelInvariants()

        repository.finishRide()
        assertEquals(RideStatus.FINISHED, repository.rideStatus.value)
        assertModelInvariants()

        // Calling startRide while FINISHED must be ignored until resetRide()
        repository.startRide(useSimulator = false)
        assertEquals(RideStatus.FINISHED, repository.rideStatus.value)
        assertModelInvariants()

        // ResetRide
        repository.resetRide()
        assertEquals(RideStatus.IDLE, repository.rideStatus.value)
        assertModelInvariants()
    }
}
