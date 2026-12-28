package com.velo.wear.communication

import com.velo.shared.WearProtocol
import com.velo.shared.WearTelemetry
import com.velo.wear.data.WatchRideStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearCopilotManagerTest {

    @Test
    fun testPollingIntervalConstant() {
        assertEquals(3000L, WearCopilotManager.POLLING_INTERVAL_MS)
        assertEquals("/velo/status_request", WearCopilotManager.PATH_STATUS_REQUEST)
        assertEquals("/velo/status", WearCopilotManager.PATH_RIDE_STATUS)
        assertEquals("/velo/heart_rate", WearCopilotManager.PATH_HEART_RATE)
        assertEquals("/velo/telemetry", WearCopilotManager.PATH_TELEMETRY)
    }

    @Test
    fun testAdaptivePollingIntervals() {
        assertEquals(
            WearCopilotManager.POLLING_INTERVAL_DISCONNECTED_MS,
            WearCopilotManager.computePollingIntervalMs(WatchRideStatus.NOT_CONNECTED)
        )
        assertEquals(
            WearCopilotManager.POLLING_INTERVAL_CONNECTED_MS,
            WearCopilotManager.computePollingIntervalMs(WatchRideStatus.CONNECTED)
        )
        assertEquals(
            WearCopilotManager.POLLING_INTERVAL_CONNECTED_MS,
            WearCopilotManager.computePollingIntervalMs(WatchRideStatus.PAUSED)
        )
        assertTrue(
            WearCopilotManager.POLLING_INTERVAL_CONNECTED_MS >
                WearCopilotManager.POLLING_INTERVAL_DISCONNECTED_MS
        )
    }

    @Test
    fun testStartAndStopLifecycle_pollingJobCancelledOnStopScopeRemainsActive() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        assertFalse(manager.isListeningState)
        assertFalse(manager.isPolling)
        assertTrue(manager.isScopeActive)
        assertEquals(WatchRideStatus.NOT_CONNECTED, manager.status.value)

        // Start polling
        manager.start()
        assertTrue(manager.isListeningState)
        assertTrue(manager.isPolling)
        assertTrue(manager.isScopeActive)

        // Stop polling (e.g. screen off / onStop)
        manager.stop()
        assertFalse(manager.isListeningState)
        assertFalse(manager.isPolling)
        assertTrue(
            "Scope must remain active after stop() so future starts can launch coroutines",
            manager.isScopeActive
        )

        manager.destroy()
        assertFalse(manager.isScopeActive)
    }

    @Test
    fun testRestartAfterStop_resumesPollingSuccessfully() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        // Initial start
        manager.start()
        assertTrue("Polling should be active on first start", manager.isPolling)

        // Activity goes to background (screen turns off) -> onStop()
        manager.stop()
        assertFalse("Polling should be stopped after stop()", manager.isPolling)
        assertTrue("Scope must NOT be cancelled on stop()", manager.isScopeActive)

        // Activity returns to foreground (screen turns on) -> onStart()
        manager.start()
        assertTrue(
            "Polling coroutine MUST resume when start() is called after stop()",
            manager.isPolling
        )
        assertTrue(manager.isListeningState)

        manager.destroy()
        assertFalse(manager.isPolling)
        assertFalse(manager.isScopeActive)
    }

    @Test
    fun testDestroy_cancelsScopeAndStopsPolling() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        manager.start()
        assertTrue(manager.isPolling)

        // Destroy manager (e.g. Activity onDestroy)
        manager.destroy()
        assertFalse("Polling must be stopped after destroy()", manager.isPolling)
        assertFalse("Scope must be cancelled after destroy() to prevent coroutine leaks", manager.isScopeActive)
        assertFalse(manager.isListeningState)

        // Calling start after destroy should be a no-op
        manager.start()
        assertFalse(manager.isListeningState)
        assertFalse(manager.isPolling)
    }

    @Test
    fun testClose_delegatesToDestroy() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        manager.start()
        assertTrue(manager.isPolling)

        manager.close()
        assertFalse(manager.isPolling)
        assertFalse(manager.isScopeActive)
    }

    @Test
    fun testMultipleStartCalls_idempotent() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        manager.start()
        assertTrue(manager.isPolling)

        // Duplicate start
        manager.start()
        assertTrue(manager.isPolling)

        manager.destroy()
    }

    @Test
    fun testMultipleStopCalls_idempotent() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        manager.stop()
        assertFalse(manager.isListeningState)
        assertFalse(manager.isPolling)

        manager.stop()
        assertFalse(manager.isListeningState)
        assertFalse(manager.isPolling)

        manager.destroy()
    }

    @Test
    fun testUpdateStatusFromString() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        assertEquals(WatchRideStatus.NOT_CONNECTED, manager.status.value)

        manager.updateStatusFromString("RECORDING")
        assertEquals(WatchRideStatus.CONNECTED, manager.status.value)

        manager.updateStatusFromString("PAUSED")
        assertEquals(WatchRideStatus.PAUSED, manager.status.value)

        manager.updateStatusFromString("NOT_CONNECTED")
        assertEquals(WatchRideStatus.NOT_CONNECTED, manager.status.value)

        manager.destroy()
    }

    @Test
    fun testUnrecognizedStatus_retainsCurrentStateWithoutUnexpectedTransition() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        // 1. Initial NOT_CONNECTED state: receiving unknown string retains NOT_CONNECTED
        assertEquals(WatchRideStatus.NOT_CONNECTED, manager.status.value)
        manager.updateStatusFromString("UNKNOWN_STATUS_CODE")
        assertEquals(WatchRideStatus.NOT_CONNECTED, manager.status.value)

        // 2. Set to CONNECTED: receiving unknown string retains CONNECTED
        manager.updateStatusFromString("RECORDING")
        assertEquals(WatchRideStatus.CONNECTED, manager.status.value)
        manager.updateStatusFromString("BOGUS_STATUS")
        assertEquals(WatchRideStatus.CONNECTED, manager.status.value)

        // 3. Set to PAUSED: receiving unknown string retains PAUSED
        manager.updateStatusFromString("PAUSED")
        assertEquals(WatchRideStatus.PAUSED, manager.status.value)
        manager.updateStatusFromString("MALFORMED_1234")
        assertEquals(WatchRideStatus.PAUSED, manager.status.value)

        // 4. Test via onMessageReceived
        val dummyMessage = object : com.google.android.gms.wearable.MessageEvent {
            override fun getRequestId(): Int = 99
            override fun getPath(): String = WearCopilotManager.PATH_RIDE_STATUS
            override fun getData(): ByteArray = "SOME_CORRUPTED_PAYLOAD".toByteArray(Charsets.UTF_8)
            override fun getSourceNodeId(): String = "phone-node"
        }
        manager.onMessageReceived(dummyMessage)
        assertEquals(WatchRideStatus.PAUSED, manager.status.value)

        manager.destroy()
    }

    @Test
    fun testTelemetryMessage_updatesStateAndIgnoresMalformedPayloads() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = WearCopilotManager(
            scope = testScope,
            messageClient = null,
            nodeClient = null,
            sensorManager = null
        )

        assertEquals(WearTelemetry(), manager.telemetry.value)

        val expected = WearTelemetry(
            speedKmh = 31.5f,
            distanceMeters = 18_400.0,
            elapsedTimeSeconds = 2_415L,
            heartRateBpm = 152,
            isImperial = false
        )
        val validMessage = object : com.google.android.gms.wearable.MessageEvent {
            override fun getRequestId(): Int = 100
            override fun getPath(): String = WearCopilotManager.PATH_TELEMETRY
            override fun getData(): ByteArray = WearProtocol.encodeTelemetry(expected)
            override fun getSourceNodeId(): String = "phone-node"
        }
        manager.onMessageReceived(validMessage)
        assertEquals(expected, manager.telemetry.value)

        val malformedMessage = object : com.google.android.gms.wearable.MessageEvent {
            override fun getRequestId(): Int = 101
            override fun getPath(): String = WearCopilotManager.PATH_TELEMETRY
            override fun getData(): ByteArray = byteArrayOf(1, 2, 3)
            override fun getSourceNodeId(): String = "phone-node"
        }
        manager.onMessageReceived(malformedMessage)
        assertEquals(expected, manager.telemetry.value)

        manager.destroy()
    }
}
