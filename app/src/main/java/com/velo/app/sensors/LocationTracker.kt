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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private const val TAG = "LocationTracker"

open class LocationTracker internal constructor(
    private val context: Context? = null,
    private val fusedLocationClient: FusedLocationProviderClient? = null
) {

    constructor(context: Context) : this(
        context = context,
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
    )

    @SuppressLint("MissingPermission")
    open fun getLocationFlow(): Flow<Location> = callbackFlow {
        val client = fusedLocationClient
        if (client == null) {
            close()
            return@callbackFlow
        }
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(1000L)
            .setMinUpdateDistanceMeters(1.5f)
            .build()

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
            close(e)
        }

        awaitClose {
            client.removeLocationUpdates(locationCallback)
        }
    }
}
