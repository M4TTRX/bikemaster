package com.velo.app

import android.app.Application
import android.os.SystemClock
import com.velo.app.data.DefaultRideRepository
import com.velo.app.data.RideRepository
import com.velo.app.data.SettingsRepository
import com.velo.app.data.export.RideStorageManager
import com.velo.app.data.gpx.DefaultRouteRepository
import com.velo.app.data.gpx.LocalUriGpxRouteSource
import com.velo.app.data.gpx.RouteRepository
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import com.velo.app.telemetry.DatadogTelemetryLogger
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class VeloApplication : Application() {

    var appOnCreateStartMs: Long = 0L
        internal set

    var appOnCreateDurationMs: Long = 0L
        internal set

    lateinit var telemetryLogger: TelemetryLogger
        internal set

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
        appOnCreateStartMs = SystemClock.elapsedRealtime()
        super.onCreate()

        telemetryLogger = if (BuildConfig.DATADOG_CLIENT_TOKEN.isNotBlank()) {
            DatadogTelemetryLogger(
                context = this,
                clientToken = BuildConfig.DATADOG_CLIENT_TOKEN,
                env = BuildConfig.DATADOG_ENV,
                site = BuildConfig.DATADOG_SITE,
                scope = applicationScope
            )
        } else {
            NoOpTelemetryLogger
        }
        telemetryLogger.initialize()

        settingsRepository = SettingsRepository(this)
        rideStorageManager = RideStorageManager(this, telemetryLogger = telemetryLogger)
        applicationScope.launch {
            settingsRepository.migratePairedDevicesIfNeeded()
            rideStorageManager.refreshRides()
        }
        val locationTracker = LocationTracker(this, telemetryLogger = telemetryLogger)
        val bleSensorManager = BleSensorManager(this, telemetryLogger = telemetryLogger)
        val wearOsManager = WearOsManager(this, telemetryLogger = telemetryLogger)

        val routesDir = File(filesDir, "routes")
        val routeSource = LocalUriGpxRouteSource(contentResolver)
        routeRepository = DefaultRouteRepository(routesDir, routeSource, telemetryLogger = telemetryLogger)

        rideRepository = DefaultRideRepository(
            locationTracker = locationTracker,
            bleSensorManager = bleSensorManager,
            wearOsManager = wearOsManager,
            settingsRepository = settingsRepository,
            telemetryLogger = telemetryLogger
        ).apply {
            attachRouteRepository(routeRepository)
        }

        appOnCreateDurationMs = (SystemClock.elapsedRealtime() - appOnCreateStartMs).coerceAtLeast(0L)
    }
}
