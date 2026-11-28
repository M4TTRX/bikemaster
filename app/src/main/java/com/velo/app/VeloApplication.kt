package com.velo.app

import android.app.Application
import com.velo.app.data.DefaultRideRepository
import com.velo.app.data.RideRepository
import com.velo.app.data.SettingsRepository
import com.velo.app.data.export.RideStorageManager
import com.velo.app.data.gpx.RouteRepository
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VeloApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        internal set

    lateinit var rideRepository: RideRepository
        internal set

    lateinit var routeRepository: RouteRepository
        internal set

    lateinit var rideStorageManager: RideStorageManager
        internal set

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        org.maplibre.android.MapLibre.getInstance(this)
        settingsRepository = SettingsRepository(this)
        rideStorageManager = RideStorageManager(this)
        applicationScope.launch {
            settingsRepository.migratePairedDevicesIfNeeded()
            rideStorageManager.refreshRides()
        }
        val locationTracker = LocationTracker(this)
        val bleSensorManager = BleSensorManager(this)
        val wearOsManager = WearOsManager(this)

        val routesDir = java.io.File(filesDir, "routes")
        val routeSource = com.velo.app.data.gpx.LocalUriGpxRouteSource(contentResolver)
        routeRepository = com.velo.app.data.gpx.DefaultRouteRepository(routesDir, routeSource)

        rideRepository = DefaultRideRepository(
            locationTracker = locationTracker,
            bleSensorManager = bleSensorManager,
            wearOsManager = wearOsManager,
            settingsRepository = settingsRepository
        ).apply {
            attachRouteRepository(routeRepository)
        }
    }
}
