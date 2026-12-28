package com.velo.app.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.util.Log
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private const val TAG = "LocationTracker"

enum class LocationMode(
    val priority: Int,
    val intervalMs: Long,
    val minUpdateIntervalMs: Long,
    val minUpdateDistanceMeters: Float
) {
    RECORDING_HIGH_ACCURACY(
        priority = Priority.PRIORITY_HIGH_ACCURACY,
        intervalMs = 1500L,
        minUpdateIntervalMs = 1000L,
        minUpdateDistanceMeters = 1.5f
    ),
    AUTO_PAUSE_MONITOR(
        priority = Priority.PRIORITY_BALANCED_POWER_ACCURACY,
        intervalMs = 4000L,
        minUpdateIntervalMs = 2500L,
        minUpdateDistanceMeters = 3.0f
    ),
    PRE_RIDE_BALANCED(
        priority = Priority.PRIORITY_BALANCED_POWER_ACCURACY,
        intervalMs = 5000L,
        minUpdateIntervalMs = 3000L,
        minUpdateDistanceMeters = 5.0f
    )
}

open class LocationTracker internal constructor(
    private val context: Context? = null,
    private val fusedLocationClientLazy: Lazy<FusedLocationProviderClient?>,
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) {

    internal constructor(
        context: Context? = null,
        fusedLocationClient: FusedLocationProviderClient? = null,
        telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
    ) : this(
        context = context,
        fusedLocationClientLazy = lazyOf(fusedLocationClient),
        telemetryLogger = telemetryLogger
    )

    @JvmOverloads
    constructor(
        context: Context,
        telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
    ) : this(
        context = context,
        fusedLocationClientLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            LocationServices.getFusedLocationProviderClient(context)
        },
        telemetryLogger = telemetryLogger
    )

    open fun getLocationFlow(): Flow<Location> = getLocationFlow(LocationMode.RECORDING_HIGH_ACCURACY)

    @SuppressLint("MissingPermission")
    open fun getLocationFlow(mode: LocationMode): Flow<Location> = callbackFlow {
        val client = fusedLocationClientLazy.value
        if (client == null) {
            close()
            return@callbackFlow
        }
        val locationRequest = buildLocationRequest(mode)

        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    trySend(location)
                }
            }
        }

        try {
            client.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException requesting location updates", e)
            telemetryLogger.logError(
                component = TAG,
                message = "SecurityException requesting location updates",
                throwable = e,
                attributes = mapOf("mode" to mode.name)
            )
            close(e)
        }

        awaitClose {
            client.removeLocationUpdates(locationCallback)
        }
    }

    companion object {
        internal fun buildLocationRequest(mode: LocationMode): LocationRequest {
            return LocationRequest.Builder(mode.priority, mode.intervalMs)
                .setMinUpdateIntervalMillis(mode.minUpdateIntervalMs)
                .setMinUpdateDistanceMeters(mode.minUpdateDistanceMeters)
                .build()
        }
    }
}
