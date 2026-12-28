package com.velo.app.sensors

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.NodeClient
import com.google.android.gms.wearable.Wearable
import com.velo.app.model.RideStatus
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import com.velo.shared.WearProtocol
import com.velo.shared.WearTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

@Suppress("TooManyFunctions", "LongParameterList")
class WearOsManager internal constructor(
    private val context: Context? = null,
    private val messageClientLazy: Lazy<MessageClient?>,
    private val nodeClientLazy: Lazy<NodeClient?>,
    private val capabilityClientLazy: Lazy<CapabilityClient?>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val heartbeatTimeoutMs: Long = DEFAULT_HEARTBEAT_TIMEOUT_MS,
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) : MessageClient.OnMessageReceivedListener, Closeable {

    private val messageClient: MessageClient? get() = messageClientLazy.value
    private val nodeClient: NodeClient? get() = nodeClientLazy.value
    private val capabilityClient: CapabilityClient? get() = capabilityClientLazy.value

    @Suppress("LongParameterList")
    internal constructor(
        context: Context? = null,
        messageClient: MessageClient? = null,
        nodeClient: NodeClient? = null,
        capabilityClient: CapabilityClient? = null,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        heartbeatTimeoutMs: Long = DEFAULT_HEARTBEAT_TIMEOUT_MS,
        telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
    ) : this(
        context = context,
        messageClientLazy = lazyOf(messageClient),
        nodeClientLazy = lazyOf(nodeClient),
        capabilityClientLazy = lazyOf(capabilityClient),
        scope = scope,
        heartbeatTimeoutMs = heartbeatTimeoutMs,
        telemetryLogger = telemetryLogger
    )

    companion object {
        private const val TAG = "WearOsManager"
        const val CAPABILITY_WEAR_APP = WearProtocol.CAPABILITY_WEAR_APP
        const val PATH_HEART_RATE = WearProtocol.PATH_HEART_RATE
        const val PATH_RIDE_STATUS = WearProtocol.PATH_RIDE_STATUS
        const val PATH_STATUS_REQUEST = WearProtocol.PATH_STATUS_REQUEST
        const val PATH_OPEN_COMPANION = WearProtocol.PATH_OPEN_COMPANION
        const val PATH_TELEMETRY = WearProtocol.PATH_TELEMETRY
        const val DEFAULT_HEARTBEAT_TIMEOUT_MS = 5000L
        const val MIN_HEART_RATE_BPM = WearProtocol.MIN_HEART_RATE_BPM
        const val MAX_HEART_RATE_BPM = WearProtocol.MAX_HEART_RATE_BPM

        internal fun parseAndValidateHeartRate(data: ByteArray?): Int? {
            val parsed = WearProtocol.decodeHeartRate(data)
            if (parsed == null) {
                Log.w(TAG, "Rejected heart rate payload (size=${data?.size})")
            }
            return parsed
        }
    }

    @JvmOverloads
    constructor(
        context: Context,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        heartbeatTimeoutMs: Long = DEFAULT_HEARTBEAT_TIMEOUT_MS,
        telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
    ) : this(
        context = context,
        messageClientLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { Wearable.getMessageClient(context) },
        nodeClientLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { Wearable.getNodeClient(context) },
        capabilityClientLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { Wearable.getCapabilityClient(context) },
        scope = scope,
        heartbeatTimeoutMs = heartbeatTimeoutMs,
        telemetryLogger = telemetryLogger
    )

    private val _wearOsHeartRate = MutableStateFlow(0)
    val wearOsHeartRate: StateFlow<Int> = _wearOsHeartRate.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _isCompanionInstalled = MutableStateFlow(false)
    val isCompanionInstalled: StateFlow<Boolean> = _isCompanionInstalled.asStateFlow()

    @Volatile
    private var currentRideStatus: RideStatus = RideStatus.IDLE

    @Volatile
    private var latestTelemetry: WearTelemetry = WearTelemetry()

    private val isListening = AtomicBoolean(false)
    private var heartbeatJob: Job? = null
    private val heartbeatLock = Any()

    @get:VisibleForTesting
    internal val isListeningState: Boolean
        get() = isListening.get()

    @get:VisibleForTesting
    internal var registeredCapabilityListenerCount: Int = 0
        private set

    @get:VisibleForTesting
    internal val isHeartbeatActive: Boolean
        get() = synchronized(heartbeatLock) { heartbeatJob?.isActive == true }

    @get:VisibleForTesting
    internal val lastSentRideStatus: RideStatus
        get() = currentRideStatus

    @get:VisibleForTesting
    internal val lastSentTelemetry: WearTelemetry
        get() = latestTelemetry

    internal val capabilityListener: CapabilityClient.OnCapabilityChangedListener =
        CapabilityClient.OnCapabilityChangedListener { capabilityInfo ->
            onCapabilityInfoChanged(capabilityInfo)
        }

    fun startListening() {
        if (isListening.compareAndSet(false, true)) {
            messageClient?.addListener(this)
            capabilityClient?.addListener(capabilityListener, CAPABILITY_WEAR_APP)
            registeredCapabilityListenerCount++
            Log.d(TAG, "startListening: registered message and capability listeners")
        }
        refreshState()
    }

    fun stopListening() {
        if (isListening.compareAndSet(true, false)) {
            messageClient?.removeListener(this)
            capabilityClient?.removeListener(capabilityListener)
            registeredCapabilityListenerCount = 0
            synchronized(heartbeatLock) {
                heartbeatJob?.cancel()
                heartbeatJob = null
            }
            _isConnected.value = false
            _wearOsHeartRate.value = 0
            Log.d(TAG, "stopListening: removed message and capability listeners")
        }
    }

    fun refreshState() {
        nodeClient?.connectedNodes?.addOnSuccessListener { nodes ->
            Log.d(TAG, "refreshState: connectedNodes count=${nodes.size}")
            if (nodes.isEmpty()) {
                _isConnected.value = false
                _wearOsHeartRate.value = 0
                synchronized(heartbeatLock) {
                    heartbeatJob?.cancel()
                    heartbeatJob = null
                }
            }
        }?.addOnFailureListener { e ->
            Log.e(TAG, "refreshState: failed to query connectedNodes", e)
            telemetryLogger.logError(TAG, "Failed to query Wear OS connectedNodes", e)
        }

        capabilityClient?.getCapability(CAPABILITY_WEAR_APP, CapabilityClient.FILTER_REACHABLE)
            ?.addOnSuccessListener { capabilityInfo ->
                onCapabilityInfoChanged(capabilityInfo)
            }
            ?.addOnFailureListener { e ->
                Log.e(TAG, "refreshState: failed to get reachable capability $CAPABILITY_WEAR_APP", e)
                telemetryLogger.logError(TAG, "Failed to get reachable Wear OS capability", e)
            }

        capabilityClient?.getCapability(CAPABILITY_WEAR_APP, CapabilityClient.FILTER_ALL)
            ?.addOnSuccessListener { capabilityInfo ->
                if (capabilityInfo.nodes.isNotEmpty()) {
                    _isCompanionInstalled.value = true
                }
            }
            ?.addOnFailureListener { e ->
                Log.e(TAG, "refreshState: failed to get all capability $CAPABILITY_WEAR_APP", e)
                telemetryLogger.logError(TAG, "Failed to get all Wear OS capability", e)
            }
    }

    internal fun onCapabilityInfoChanged(capabilityInfo: CapabilityInfo) {
        val reachableNodes = capabilityInfo.nodes
        Log.d(TAG, "onCapabilityChanged: reachableNodes count=${reachableNodes.size}")
        if (reachableNodes.isNotEmpty()) {
            _isCompanionInstalled.value = true
            _isConnected.value = true
        } else {
            _isConnected.value = false
            _wearOsHeartRate.value = 0
            synchronized(heartbeatLock) {
                heartbeatJob?.cancel()
                heartbeatJob = null
            }
        }
    }

    private fun restartHeartbeatTimeout() {
        synchronized(heartbeatLock) {
            heartbeatJob?.cancel()
            heartbeatJob = scope.launch {
                delay(heartbeatTimeoutMs)
                Log.d(TAG, "Heartbeat timeout: no HR message received within ${heartbeatTimeoutMs}ms")
                _isConnected.value = false
                _wearOsHeartRate.value = 0
            }
        }
    }

    fun installCompanionApp() {
        val ctx = context ?: return
        val marketUri = Uri.parse("market://details?id=com.velo.app")
        val webUri = Uri.parse("https://play.google.com/store/apps/details?id=com.velo.app")
        val watchIntent = Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setData(marketUri)

        // 1. Try launching Play Store remotely on connected watch node
        nodeClient?.connectedNodes?.addOnSuccessListener { nodes ->
            if (nodes.isNotEmpty()) {
                for (node in nodes) {
                    try {
                        val helper = RemoteActivityHelper(ctx)
                        helper.startRemoteActivity(watchIntent, node.id)
                        Log.d(TAG, "installCompanionApp: sent remote activity to node ${node.displayName}")
                    } catch (e: SecurityException) {
                        Log.e(TAG, "SecurityException sending remote activity to node ${node.id}", e)
                    } catch (e: IllegalStateException) {
                        Log.e(TAG, "IllegalStateException sending remote activity to node ${node.id}", e)
                    } catch (e: ActivityNotFoundException) {
                        Log.e(TAG, "ActivityNotFoundException sending remote activity to node ${node.id}", e)
                    } catch (e: IllegalArgumentException) {
                        Log.e(TAG, "IllegalArgumentException sending remote activity to node ${node.id}", e)
                    }
                }
            }
        }

        // 2. Also open Play Store on phone (which lets user choose to install on connected watch)
        try {
            val phoneIntent = Intent(Intent.ACTION_VIEW, marketUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(phoneIntent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Play Store app not found, opening web URL fallback: $webUri", e)
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(fallbackIntent)
            } catch (fallbackEx: ActivityNotFoundException) {
                Log.e(TAG, "No browser available to open web URL: $webUri", fallbackEx)
            } catch (fallbackEx: SecurityException) {
                Log.e(TAG, "SecurityException opening web URL: $webUri", fallbackEx)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException opening Play Store for companion app", e)
        }
    }

    fun openCompanionApp() {
        val bytes = byteArrayOf(WearProtocol.COMMAND_FLAG_BYTE)
        nodeClient?.connectedNodes?.addOnSuccessListener { nodes ->
            Log.d(TAG, "openCompanionApp: sending OPEN_COMPANION to ${nodes.size} nodes")
            for (node in nodes) {
                messageClient?.sendMessage(node.id, PATH_OPEN_COMPANION, bytes)
            }
        }
    }

    fun sendRideStatus(status: RideStatus) {
        currentRideStatus = status
        val bytes = WearProtocol.encodeRideStatus(status)
        nodeClient?.connectedNodes?.addOnSuccessListener { nodes ->
            Log.d(TAG, "sendRideStatus: sending status=$status to ${nodes.size} nodes")
            for (node in nodes) {
                messageClient?.sendMessage(node.id, PATH_RIDE_STATUS, bytes)
            }
        }
    }

    fun sendTelemetry(telemetry: WearTelemetry) {
        latestTelemetry = telemetry
        if (!_isConnected.value) return
        val bytes = WearProtocol.encodeTelemetry(telemetry)
        nodeClient?.connectedNodes?.addOnSuccessListener { nodes ->
            for (node in nodes) {
                messageClient?.sendMessage(node.id, PATH_TELEMETRY, bytes)
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            PATH_HEART_RATE -> {
                val hr = parseAndValidateHeartRate(messageEvent.data) ?: return
                _isConnected.value = true
                _isCompanionInstalled.value = true
                _wearOsHeartRate.value = hr
                restartHeartbeatTimeout()
            }
            PATH_STATUS_REQUEST -> {
                _isConnected.value = true
                _isCompanionInstalled.value = true
                val statusBytes = WearProtocol.encodeRideStatus(currentRideStatus)
                val telemetryBytes = WearProtocol.encodeTelemetry(latestTelemetry)
                messageClient?.sendMessage(messageEvent.sourceNodeId, PATH_RIDE_STATUS, statusBytes)
                messageClient?.sendMessage(messageEvent.sourceNodeId, PATH_TELEMETRY, telemetryBytes)
                Log.d(TAG, "Received STATUS_REQUEST from ${messageEvent.sourceNodeId}, replied with $currentRideStatus")
            }
        }
    }

    override fun close() {
        stopListening()
        scope.cancel()
    }
}
