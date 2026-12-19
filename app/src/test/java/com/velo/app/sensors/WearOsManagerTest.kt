package com.velo.app.sensors

import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Node
import com.velo.shared.WearTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer

class WearOsManagerTest {

    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.Default + Job())
    }

    @After
    fun tearDown() {
        testScope.run {
            if (isActive) {
                (coroutineContext[Job])?.cancel()
            }
        }
    }

    private fun createHeartRateMessage(bpm: Int): MessageEvent {
        val data = ByteBuffer.allocate(4).putInt(bpm).array()
        return object : MessageEvent {
            override fun getRequestId(): Int = 1
            override fun getPath(): String = WearOsManager.PATH_HEART_RATE
            override fun getData(): ByteArray = data
            override fun getSourceNodeId(): String = "watch-node-1"
        }
    }

    private fun createStatusRequestMessage(): MessageEvent {
        return object : MessageEvent {
            override fun getRequestId(): Int = 2
            override fun getPath(): String = WearOsManager.PATH_STATUS_REQUEST
            override fun getData(): ByteArray = byteArrayOf(1)
            override fun getSourceNodeId(): String = "watch-node-1"
        }
    }

    private fun createRawMessage(path: String, data: ByteArray): MessageEvent {
        return object : MessageEvent {
            override fun getRequestId(): Int = 3
            override fun getPath(): String = path
            override fun getData(): ByteArray = data
            override fun getSourceNodeId(): String = "watch-node-1"
        }
    }

    private fun createNode(id: String = "watch-node-1", name: String = "Pixel Watch"): Node {
        return object : Node {
            override fun getId(): String = id
            override fun getDisplayName(): String = name
            override fun isNearby(): Boolean = true
        }
    }

    private fun createCapabilityInfo(nodes: Set<Node>): CapabilityInfo {
        return object : CapabilityInfo {
            override fun getName(): String = WearOsManager.CAPABILITY_WEAR_APP
            override fun getNodes(): Set<Node> = nodes
        }
    }

    @Test
    fun testCallingStartListeningTenTimes_registersCapabilityListenerExactlyOnce() {
        val manager = WearOsManager(scope = testScope)

        // Simulate 10 start/resume/reset invocations
        repeat(10) {
            manager.startListening()
        }

        assertTrue("Manager must be in listening state", manager.isListeningState)
        assertEquals(
            "Exactly one capability listener must be registered after 10 start calls",
            1,
            manager.registeredCapabilityListenerCount
        )

        manager.close()
    }

    @Test
    fun testStopListening_unregistersCapabilityListenerAndResetsState() {
        val manager = WearOsManager(scope = testScope)

        manager.startListening()
        manager.onMessageReceived(createHeartRateMessage(145))
        assertTrue(manager.isConnected.value)
        assertEquals(145, manager.wearOsHeartRate.value)
        assertEquals(1, manager.registeredCapabilityListenerCount)

        // Stop listening
        manager.stopListening()

        assertFalse("Manager must not be listening after stopListening", manager.isListeningState)
        assertEquals("Registered capability listener count must be 0", 0, manager.registeredCapabilityListenerCount)
        assertFalse("isConnected must be reset to false", manager.isConnected.value)
        assertEquals("wearOsHeartRate must be reset to 0", 0, manager.wearOsHeartRate.value)
        assertFalse("Heartbeat job must be cancelled", manager.isHeartbeatActive)

        manager.close()
    }

    @Test
    fun testHeartbeatTimeout_flipsConnectedToFalseAndResetsHeartRateToZero() {
        val timeoutMs = 80L
        val manager = WearOsManager(
            scope = testScope,
            heartbeatTimeoutMs = timeoutMs
        )

        manager.startListening()
        manager.onMessageReceived(createHeartRateMessage(155))

        assertTrue("Connected after receiving HR message", manager.isConnected.value)
        assertEquals(155, manager.wearOsHeartRate.value)
        assertTrue("Heartbeat timer must be active", manager.isHeartbeatActive)

        // Wait past timeout (80ms + margin)
        Thread.sleep(150L)

        assertFalse(
            "Turning watch off / no HR must flip isConnected to false within timeout",
            manager.isConnected.value
        )
        assertEquals("Heart rate must reset to 0 upon timeout", 0, manager.wearOsHeartRate.value)
        assertFalse("Heartbeat job must no longer be active", manager.isHeartbeatActive)

        manager.close()
    }

    @Test
    fun testHeartbeatTimeout_restartsWhenSubsequentHeartRateArrives() {
        val timeoutMs = 120L
        val manager = WearOsManager(
            scope = testScope,
            heartbeatTimeoutMs = timeoutMs
        )

        manager.startListening()
        manager.onMessageReceived(createHeartRateMessage(140))
        assertTrue(manager.isConnected.value)

        // Wait 70ms (< 120ms timeout) and send a second HR
        Thread.sleep(70L)
        assertTrue("Must still be connected before timeout", manager.isConnected.value)
        manager.onMessageReceived(createHeartRateMessage(142))
        assertEquals(142, manager.wearOsHeartRate.value)

        // Wait another 70ms (total 140ms from first message, but only 70ms from second)
        Thread.sleep(70L)
        assertTrue("Timer should have reset: must still be connected", manager.isConnected.value)
        assertEquals(142, manager.wearOsHeartRate.value)

        // Wait remaining time past the second message's timeout (total 90ms more -> 160ms from second)
        Thread.sleep(90L)
        assertFalse("Timeout must expire after inactivity past second message", manager.isConnected.value)
        assertEquals(0, manager.wearOsHeartRate.value)

        manager.close()
    }

    @Test
    fun testCapabilityChanged_emptyReachableNodesFlipsConnectedToFalse() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        // Companion initially connected
        manager.onCapabilityInfoChanged(createCapabilityInfo(setOf(createNode())))
        assertTrue(manager.isConnected.value)
        assertTrue(manager.isCompanionInstalled.value)

        manager.onMessageReceived(createHeartRateMessage(130))
        assertEquals(130, manager.wearOsHeartRate.value)

        // Turning watch Bluetooth off triggers capability change with empty nodes
        manager.onCapabilityInfoChanged(createCapabilityInfo(emptySet()))

        assertFalse("isWearOsConnected must flip to false when reachable nodes is empty", manager.isConnected.value)
        assertEquals("wearOsHeartRate must reset to 0 when disconnected", 0, manager.wearOsHeartRate.value)
        assertFalse("Heartbeat timer must be cancelled", manager.isHeartbeatActive)

        manager.close()
    }

    @Test
    fun testHeartRateTelemetryFallback_whenWatchDisconnectsWithAndWithoutBleHr() = runBlocking {
        val timeoutMs = 80L
        val manager = WearOsManager(
            scope = testScope,
            heartbeatTimeoutMs = timeoutMs
        )
        manager.startListening()

        val bleHeartRateFlow = MutableStateFlow(0)
        val fusedHeartRateFlow = combine(bleHeartRateFlow, manager.wearOsHeartRate) { bleHr, wearHr ->
            if (bleHr > 0) bleHr else wearHr
        }

        // Case 1: Optical HR from watch, no BLE sensor connected
        manager.onMessageReceived(createHeartRateMessage(138))
        assertEquals(138, fusedHeartRateFlow.first())

        // Watch disconnects (timeout) -> falls back to 0
        Thread.sleep(150L)
        assertFalse(manager.isConnected.value)
        assertEquals(0, manager.wearOsHeartRate.value)
        assertEquals(
            "HR must fall back to 0 when watch disconnects and no BLE sensor is present",
            0,
            fusedHeartRateFlow.first()
        )

        // Case 2: Watch reconnects, then BLE chest strap also connects
        manager.onMessageReceived(createHeartRateMessage(142))
        assertEquals(142, fusedHeartRateFlow.first())

        // BLE chest strap connects and streams 150 bpm (chest strap takes priority)
        bleHeartRateFlow.value = 150
        assertEquals(150, fusedHeartRateFlow.first())

        // Watch Bluetooth turned off -> watch times out
        Thread.sleep(150L)
        assertFalse(manager.isConnected.value)
        assertEquals(0, manager.wearOsHeartRate.value)
        assertEquals(
            "HR must fall back to BLE HR (150 bpm) when watch disconnects",
            150,
            fusedHeartRateFlow.first()
        )

        manager.close()
    }

    @Test
    fun testStatusRequest_setsConnectedAndInstalled() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        assertFalse(manager.isConnected.value)
        assertFalse(manager.isCompanionInstalled.value)

        manager.onMessageReceived(createStatusRequestMessage())

        assertTrue("Receiving status request confirms watch connection", manager.isConnected.value)
        assertTrue("Receiving status request confirms watch companion installed", manager.isCompanionInstalled.value)

        manager.close()
    }

    @Test
    fun testRefreshState_callableMultipleTimesWithoutAlteringListenerCount() {
        val manager = WearOsManager(scope = testScope)

        manager.startListening()
        assertEquals(1, manager.registeredCapabilityListenerCount)

        // Multiple refreshState calls do not re-register listeners
        repeat(5) {
            manager.refreshState()
        }

        assertEquals(1, manager.registeredCapabilityListenerCount)

        manager.close()
    }

    @Test
    fun testClose_cancelsScopeAndStopsListening() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()
        assertTrue(manager.isListeningState)

        manager.close()
        assertFalse(manager.isListeningState)
        assertFalse("Scope must be cancelled after close()", testScope.isActive)
    }

    @Test
    fun testHeartRatePayloadValidation_rejectsNegativeBpm() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        // Negative values are rejected
        manager.onMessageReceived(createHeartRateMessage(-1))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        manager.onMessageReceived(createHeartRateMessage(-100))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        // Existing valid reading is preserved if subsequent negative reading arrives
        manager.onMessageReceived(createHeartRateMessage(140))
        assertEquals(140, manager.wearOsHeartRate.value)
        assertTrue(manager.isConnected.value)

        manager.onMessageReceived(createHeartRateMessage(-5))
        assertEquals("Value must remain 140 after negative reading rejected", 140, manager.wearOsHeartRate.value)

        manager.close()
    }

    @Test
    fun testHeartRatePayloadValidation_rejectsExcessiveBpm() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        // Values above 250 BPM are rejected
        manager.onMessageReceived(createHeartRateMessage(251))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        manager.onMessageReceived(createHeartRateMessage(5000))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        // Existing valid reading is preserved if subsequent excessive reading arrives
        manager.onMessageReceived(createHeartRateMessage(150))
        assertEquals(150, manager.wearOsHeartRate.value)

        manager.onMessageReceived(createHeartRateMessage(300))
        assertEquals("Value must remain 150 after excessive reading rejected", 150, manager.wearOsHeartRate.value)

        manager.close()
    }

    @Test
    fun testHeartRatePayloadValidation_rejectsZeroAndSubMinimumBpm() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        manager.onMessageReceived(createHeartRateMessage(0))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        manager.onMessageReceived(createHeartRateMessage(24))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        manager.close()
    }

    @Test
    fun testHeartRatePayloadValidation_acceptsValidBpmAtBoundaries() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        // Minimum boundary: 25 BPM
        manager.onMessageReceived(createHeartRateMessage(WearOsManager.MIN_HEART_RATE_BPM))
        assertEquals(25, manager.wearOsHeartRate.value)
        assertTrue(manager.isConnected.value)

        // Maximum boundary: 250 BPM
        manager.onMessageReceived(createHeartRateMessage(WearOsManager.MAX_HEART_RATE_BPM))
        assertEquals(250, manager.wearOsHeartRate.value)
        assertTrue(manager.isConnected.value)

        manager.close()
    }

    @Test
    fun testHeartRatePayloadValidation_rejectsInvalidByteSizes() {
        val manager = WearOsManager(scope = testScope)
        manager.startListening()

        // 0 bytes
        manager.onMessageReceived(createRawMessage(WearOsManager.PATH_HEART_RATE, ByteArray(0)))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        // 3 bytes
        manager.onMessageReceived(createRawMessage(WearOsManager.PATH_HEART_RATE, byteArrayOf(1, 2, 3)))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        // 5 bytes
        manager.onMessageReceived(createRawMessage(WearOsManager.PATH_HEART_RATE, byteArrayOf(1, 2, 3, 4, 5)))
        assertEquals(0, manager.wearOsHeartRate.value)
        assertFalse(manager.isConnected.value)

        manager.close()
    }

    @Test
    fun testParseAndValidateHeartRate_directUnitTests() {
        assertNull(WearOsManager.parseAndValidateHeartRate(null))
        assertNull(WearOsManager.parseAndValidateHeartRate(ByteArray(0)))
        assertNull(WearOsManager.parseAndValidateHeartRate(byteArrayOf(1, 2)))
        assertNull(WearOsManager.parseAndValidateHeartRate(byteArrayOf(1, 2, 3)))
        assertNull(WearOsManager.parseAndValidateHeartRate(byteArrayOf(1, 2, 3, 4, 5)))

        assertNull(WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(-10).array()))
        assertNull(WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(-1).array()))
        assertNull(WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(0).array()))
        assertNull(WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(24).array()))

        assertEquals(25, WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(25).array()))
        assertEquals(135, WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(135).array()))
        assertEquals(250, WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(250).array()))

        assertNull(WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(251).array()))
        assertNull(WearOsManager.parseAndValidateHeartRate(ByteBuffer.allocate(4).putInt(5000).array()))
    }

    @Test
    fun testSendTelemetry_cachesLatestSnapshotAndConstantsMatch() {
        assertEquals("/velo/telemetry", WearOsManager.PATH_TELEMETRY)
        val manager = WearOsManager(scope = testScope)
        assertEquals(WearTelemetry(), manager.lastSentTelemetry)

        val snapshot = WearTelemetry(
            speedKmh = 32.4f,
            distanceMeters = 24_800.0,
            elapsedTimeSeconds = 4_365L,
            heartRateBpm = 148,
            isImperial = true
        )
        manager.sendTelemetry(snapshot)
        assertEquals(snapshot, manager.lastSentTelemetry)

        manager.onMessageReceived(createStatusRequestMessage())
        assertTrue(manager.isConnected.value)
        assertTrue(manager.isCompanionInstalled.value)
        assertEquals(snapshot, manager.lastSentTelemetry)

        manager.close()
    }
}
