package com.velo.wear.communication

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.NodeClient
import com.google.android.gms.wearable.Wearable
import com.velo.wear.data.WatchRideStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.Closeable
import java.nio.ByteBuffer

class WearCopilotManager internal constructor(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val messageClient: MessageClient? = null,
    private val nodeClient: NodeClient? = null,
    private val sensorManager: SensorManager? = null
) : MessageClient.OnMessageReceivedListener, SensorEventListener, Closeable {

    companion object {
        private const val TAG = "WearCopilotManager"
        const val PATH_HEART_RATE = "/velo/heart_rate"
        const val PATH_RIDE_STATUS = "/velo/status"
        const val PATH_STATUS_REQUEST = "/velo/status_request"
        const val POLLING_INTERVAL_MS = 3000L
        const val POLLING_INTERVAL_DISCONNECTED_MS = 5000L
        const val POLLING_INTERVAL_CONNECTED_MS = 30_000L

        internal fun computePollingIntervalMs(status: WatchRideStatus): Long {
            return when (status) {
                WatchRideStatus.NOT_CONNECTED -> POLLING_INTERVAL_DISCONNECTED_MS
                WatchRideStatus.CONNECTED, WatchRideStatus.PAUSED -> POLLING_INTERVAL_CONNECTED_MS
            }
        }
    }

    @JvmOverloads
    constructor(
        context: Context,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    ) : this(
        scope = scope,
        messageClient = Wearable.getMessageClient(context),
        nodeClient = Wearable.getNodeClient(context),
        sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    )

    private val hrSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_HEART_RATE)

    private val _status = MutableStateFlow(WatchRideStatus.NOT_CONNECTED)
    val status: StateFlow<WatchRideStatus> = _status.asStateFlow()

    private var isListening = false
    private var isSensorRegistered = false
    private var pollingJob: Job? = null

    @Volatile
    private var connectedNodeIds: List<String> = emptyList()

    internal val isPolling: Boolean
        get() = pollingJob?.isActive == true

    internal val isListeningState: Boolean
        get() = isListening

    internal val isScopeActive: Boolean
        get() = scope.isActive

    fun start() {
        if (!scope.isActive) return
        if (isListening) return
        isListening = true

        messageClient?.addListener(this)
        registerHeartRateSensor()

        // Periodically verify connection and request status using adaptive polling interval
        pollingJob?.cancel()
        pollingJob = scope.launch {
            while (isActive) {
                checkConnectionAndRequestStatus()
                delay(computePollingIntervalMs(_status.value))
            }
        }
    }

    fun registerHeartRateSensor() {
        if (isSensorRegistered) return
        hrSensor?.let { sensor ->
            try {
                val registered = sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                isSensorRegistered = (registered == true)
                Log.d(TAG, "Registered HR sensor listener: $registered")
            } catch (e: SecurityException) {
                Log.w(TAG, "Permission denied registering HR sensor listener", e)
                isSensorRegistered = false
            } catch (e: IllegalStateException) {
                Log.w(TAG, "IllegalStateException registering HR sensor listener", e)
                isSensorRegistered = false
            }
        }
    }

    fun stop() {
        if (!isListening) return
        isListening = false

        messageClient?.removeListener(this)
        sensorManager?.unregisterListener(this)
        isSensorRegistered = false
        pollingJob?.cancel()
        pollingJob = null
    }

    fun destroy() {
        stop()
        scope.cancel()
    }

    override fun close() {
        destroy()
    }

    internal fun updateStatusFromString(statusString: String?) {
        _status.value = WatchRideStatus.fromRideStatusString(statusString, _status.value)
    }

    internal fun checkConnectionAndRequestStatus() {
        val nc = nodeClient ?: return
        val mc = messageClient ?: return
        nc.connectedNodes.addOnSuccessListener { nodes ->
            connectedNodeIds = nodes.map { it.id }
            if (nodes.isEmpty()) {
                _status.value = WatchRideStatus.NOT_CONNECTED
            } else {
                if (_status.value == WatchRideStatus.NOT_CONNECTED) {
                    _status.value = WatchRideStatus.CONNECTED
                }
                // Connected to phone, request current ride status
                val bytes = byteArrayOf(1)
                for (node in nodes) {
                    mc.sendMessage(node.id, PATH_STATUS_REQUEST, bytes)
                }
            }
        }.addOnFailureListener {
            connectedNodeIds = emptyList()
            _status.value = WatchRideStatus.NOT_CONNECTED
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path == PATH_RIDE_STATUS) {
            val statusString = String(messageEvent.data, Charsets.UTF_8)
            updateStatusFromString(statusString)
            Log.d(TAG, "Received ride status: $statusString -> ${_status.value}")
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_HEART_RATE && event.values.isNotEmpty()) {
            val bpm = event.values[0].toInt()
            if (bpm > 0) {
                broadcastHeartRate(bpm)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun broadcastHeartRate(bpm: Int) {
        val nc = nodeClient ?: return
        val mc = messageClient ?: return
        val bytes = ByteBuffer.allocate(4).putInt(bpm).array()
        val cachedIds = connectedNodeIds
        if (cachedIds.isNotEmpty()) {
            for (nodeId in cachedIds) {
                mc.sendMessage(nodeId, PATH_HEART_RATE, bytes)
            }
        } else {
            nc.connectedNodes.addOnSuccessListener { nodes ->
                connectedNodeIds = nodes.map { it.id }
                for (node in nodes) {
                    mc.sendMessage(node.id, PATH_HEART_RATE, bytes)
                }
            }
        }
    }
}
