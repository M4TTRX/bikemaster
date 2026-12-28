package com.velo.app.sensors

import android.location.Location
import com.google.android.gms.location.Priority
import com.velo.app.data.DefaultRideRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class BatteryOptimizationTest {

    @Test
    fun bleReconnectUsesExponentialBackoffThenPassiveAutoConnect() {
        assertEquals(2500L, SingleSensorBleManager.computeReconnectDelayMs(0))
        assertEquals(5000L, SingleSensorBleManager.computeReconnectDelayMs(1))
        assertEquals(10_000L, SingleSensorBleManager.computeReconnectDelayMs(2))
        assertEquals(10_000L, SingleSensorBleManager.computeReconnectDelayMs(5))

        assertFalse(SingleSensorBleManager.shouldUsePassiveAutoConnect(0))
        assertFalse(SingleSensorBleManager.shouldUsePassiveAutoConnect(1))
        assertFalse(SingleSensorBleManager.shouldUsePassiveAutoConnect(2))
        assertTrue(SingleSensorBleManager.shouldUsePassiveAutoConnect(3))
        assertTrue(SingleSensorBleManager.shouldUsePassiveAutoConnect(10))
    }

    @Test
    fun locationModesPreserveRecordingAccuracyAndLowerIdlePower() {
        assertEquals(Priority.PRIORITY_HIGH_ACCURACY, LocationMode.RECORDING_HIGH_ACCURACY.priority)
        assertEquals(1500L, LocationMode.RECORDING_HIGH_ACCURACY.intervalMs)
        assertEquals(1000L, LocationMode.RECORDING_HIGH_ACCURACY.minUpdateIntervalMs)
        assertEquals(1.5f, LocationMode.RECORDING_HIGH_ACCURACY.minUpdateDistanceMeters)

        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, LocationMode.AUTO_PAUSE_MONITOR.priority)
        assertTrue(LocationMode.AUTO_PAUSE_MONITOR.intervalMs > LocationMode.RECORDING_HIGH_ACCURACY.intervalMs)

        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, LocationMode.PRE_RIDE_BALANCED.priority)
        assertTrue(LocationMode.PRE_RIDE_BALANCED.intervalMs > LocationMode.AUTO_PAUSE_MONITOR.intervalMs)
    }

    @Test
    fun manualPauseStopsGpsAndResumeRestartsHighAccuracyMode() {
        val requestedModes = CopyOnWriteArrayList<LocationMode>()
        val activeCollectors = AtomicInteger(0)
        val firstStartLatch = CountDownLatch(1)
        val pauseCancelLatch = CountDownLatch(1)
        val resumeStartLatch = CountDownLatch(1)

        val fakeTracker = object : LocationTracker() {
            override fun getLocationFlow(mode: LocationMode): Flow<Location> = callbackFlow {
                requestedModes.add(mode)
                val count = activeCollectors.incrementAndGet()
                if (requestedModes.size == 1 && count == 1) {
                    firstStartLatch.countDown()
                } else if (requestedModes.size == 2 && count == 1) {
                    resumeStartLatch.countDown()
                }
                awaitClose {
                    if (activeCollectors.decrementAndGet() == 0) {
                        pauseCancelLatch.countDown()
                    }
                }
            }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repo = DefaultRideRepository(
            locationTracker = fakeTracker,
            bleSensorManager = BleSensorManager(scope = scope),
            wearOsManager = WearOsManager(scope = scope),
            scope = scope
        )

        try {
            repo.startRide(useSimulator = false)
            assertTrue("Expected initial GPS collector to start", firstStartLatch.await(3, TimeUnit.SECONDS))
            assertEquals(listOf(LocationMode.RECORDING_HIGH_ACCURACY), requestedModes.toList())
            assertEquals(1, activeCollectors.get())

            repo.pauseRide()
            assertTrue("Expected GPS collector to cancel on manual pause", pauseCancelLatch.await(3, TimeUnit.SECONDS))
            assertEquals(0, activeCollectors.get())

            repo.resumeRide(useSimulator = false)
            assertTrue("Expected GPS collector to restart on resume", resumeStartLatch.await(3, TimeUnit.SECONDS))
            assertEquals(
                listOf(LocationMode.RECORDING_HIGH_ACCURACY, LocationMode.RECORDING_HIGH_ACCURACY),
                requestedModes.toList()
            )
            assertEquals(1, activeCollectors.get())
        } finally {
            repo.resetRide()
            scope.cancel()
        }
    }
}
