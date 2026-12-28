package com.velo.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.velo.app.MainActivity
import com.velo.app.VeloApplication
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.UnitSystem
import com.velo.app.model.kmhToDisplaySpeed
import com.velo.app.model.metersToDisplayDistance
import com.velo.app.util.isRunningOnEmulator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class RideTrackingService : Service() {

    companion object {
        private const val TAG = "RideTrackingService"
        const val CHANNEL_ID = "velo_ride_tracking"
        const val NOTIFICATION_ID = 1001

        const val REMINDER_CHANNEL_ID = "velo_ride_reminders"
        const val REMINDER_NOTIFICATION_ID = 1002

        const val ACTION_START = "ACTION_START"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val ACTION_STOP = "ACTION_STOP"

        fun resolveForegroundServiceType(
            hasLocationPermission: Boolean,
            hasBtPermission: Boolean,
            sdkInt: Int = Build.VERSION.SDK_INT
        ): Int {
            if (sdkInt < Build.VERSION_CODES.Q) return 0
            var type = 0
            if (hasLocationPermission) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            if (hasBtPermission) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            }
            return type
        }

        const val NOTIFICATION_UPDATE_RECORDING_MS = 2000L
        const val NOTIFICATION_UPDATE_PAUSED_MS = 5000L

        private const val REQUEST_CODE_REMINDER_ACTIVITY = 10
        private const val REQUEST_CODE_REMINDER_RESUME = 11
        private const val REQUEST_CODE_REMINDER_STOP = 12

        fun formatPauseReminderContent(hoursPaused: Int): Pair<String, String> {
            val hourText = if (hoursPaused == 1) "1 hour" else "$hoursPaused hours"
            val title = "Ride Still in Progress"
            val text = "Your ride has been paused for $hourText. Did you forget to resume or finish?"
            return Pair(title, text)
        }

        fun buildPauseReminderNotification(
            context: Context,
            hoursPaused: Int
        ): Notification {
            val (title, contentText) = formatPauseReminderContent(hoursPaused)

            val pendingIntent = PendingIntent.getActivity(
                context,
                REQUEST_CODE_REMINDER_ACTIVITY,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val resumeIntent = Intent(context, RideTrackingService::class.java).apply {
                action = ACTION_RESUME
            }
            val resumePendingIntent = PendingIntent.getService(
                context,
                REQUEST_CODE_REMINDER_RESUME,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val stopIntent = Intent(context, RideTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPendingIntent = PendingIntent.getService(
                context,
                REQUEST_CODE_REMINDER_STOP,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .addAction(
                    android.R.drawable.ic_media_play,
                    "Resume",
                    resumePendingIntent
                )
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "End Ride",
                    stopPendingIntent
                )
                .build()
        }

        fun showPauseReminderNotification(context: Context, hoursPaused: Int) {
            val notification = buildPauseReminderNotification(context, hoursPaused)
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.notify(REMINDER_NOTIFICATION_ID, notification)
        }

        fun cancelPauseReminderNotification(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.cancel(REMINDER_NOTIFICATION_ID)
        }

        fun formatNotificationContent(
            telemetry: RideTelemetry?,
            isPaused: Boolean,
            unitSystem: UnitSystem
        ): Pair<String, String> {
            val isAuto = telemetry?.isAutoPaused == true
            val title = if (isPaused) {
                if (isAuto) "Ride Auto-Paused" else "Ride Paused"
            } else {
                "Recording Ride"
            }
            if (telemetry == null) {
                val text = if (isPaused) "Tap to resume" else "Speed: 0.0 km/h"
                return Pair(title, text)
            }

            val isMetric = unitSystem == UnitSystem.METRIC
            val speed = kmhToDisplaySpeed(telemetry.speedKmh, unitSystem)
            val speedUnit = if (isMetric) "km/h" else "mph"
            val dist = metersToDisplayDistance(telemetry.distanceMeters, unitSystem)
            val distUnit = if (isMetric) "km" else "mi"
            val hours = telemetry.elapsedTimeSeconds / 3600
            val minutes = (telemetry.elapsedTimeSeconds % 3600) / 60
            val seconds = telemetry.elapsedTimeSeconds % 60
            val timeStr = if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }

            val contentText = if (isPaused) {
                String.format(Locale.US, "Paused • %.1f %s • %s", dist, distUnit, timeStr)
            } else {
                String.format(Locale.US, "Speed: %.1f %s • %.1f %s • %s", speed, speedUnit, dist, distUnit, timeStr)
            }
            return Pair(title, contentText)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var telemetryJob: Job? = null
    private var lastNotificationUpdateTime = 0L
    private var lastNotifiedContent: Triple<String, String, Boolean>? = null
    private var currentUnitSystem: UnitSystem = UnitSystem.METRIC
    private var isMockSimulatorEnabled: Boolean = false

    private val openAppPendingIntent: PendingIntent by lazy {
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
    private val pausePendingIntent: PendingIntent by lazy {
        PendingIntent.getService(
            this,
            1,
            Intent(this, RideTrackingService::class.java).apply { action = ACTION_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
    private val resumePendingIntent: PendingIntent by lazy {
        PendingIntent.getService(
            this,
            2,
            Intent(this, RideTrackingService::class.java).apply { action = ACTION_RESUME },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
    private val stopPendingIntent: PendingIntent by lazy {
        PendingIntent.getService(
            this,
            3,
            Intent(this, RideTrackingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        val app = application as? VeloApplication
        if (app != null) {
            currentUnitSystem = app.settingsRepository.defaultUnitSystem
            serviceScope.launch {
                app.settingsRepository.unitSystemFlow.collect { currentUnitSystem = it }
            }
            serviceScope.launch {
                app.settingsRepository.isMockSimulatorEnabled.collect { isMockSimulatorEnabled = it }
            }
            app.rideRepository.onPauseReminder = { hoursPaused ->
                showPauseReminderNotification(this, hoursPaused)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_START -> {
                val hasLocation = hasLocationPermission()
                val hasBt = hasBtPermission()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasLocation && !hasBt) {
                    Log.e(TAG, "Cannot start foreground service: missing required permissions (location and bluetooth)")
                    val app = application as? VeloApplication
                    app?.telemetryLogger?.logError(
                        component = TAG,
                        message = "Cannot start foreground service: missing required permissions"
                    )
                    val repo = app?.rideRepository
                    repo?.reportError("Location or Bluetooth permission required to track ride")
                    repo?.pauseRide()
                    stopSelf()
                    return START_NOT_STICKY
                }

                val serviceType = resolveForegroundServiceType(
                    hasLocationPermission = hasLocation,
                    hasBtPermission = hasBt,
                    sdkInt = Build.VERSION.SDK_INT
                )

                val initialNotification = buildNotification(
                    telemetry = (application as? VeloApplication)?.rideRepository?.telemetry?.value,
                    isPaused = false
                )

                try {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotification, serviceType)
                    startTelemetryObservation()
                } catch (e: SecurityException) {
                    Log.e(TAG, "SecurityException starting foreground service (type $serviceType)", e)
                    val app = application as? VeloApplication
                    app?.telemetryLogger?.logError(
                        component = TAG,
                        message = "SecurityException starting foreground service",
                        throwable = e,
                        attributes = mapOf("service_type" to serviceType)
                    )
                    val repo = app?.rideRepository
                    val msg = e.localizedMessage ?: "Missing permissions"
                    repo?.reportError("Permission error starting ride service: $msg")
                    repo?.pauseRide()
                    stopSelf()
                    return START_NOT_STICKY
                } catch (e: IllegalStateException) {
                    Log.e(TAG, "IllegalStateException starting foreground service", e)
                    val app = application as? VeloApplication
                    app?.telemetryLogger?.logError(
                        component = TAG,
                        message = "IllegalStateException starting foreground service",
                        throwable = e
                    )
                    val repo = app?.rideRepository
                    val msg = e.localizedMessage ?: "Not allowed"
                    repo?.reportError("Cannot start tracking service in background: $msg")
                    repo?.pauseRide()
                    stopSelf()
                    return START_NOT_STICKY
                } catch (e: IllegalArgumentException) {
                    Log.e(TAG, "IllegalArgumentException starting foreground service", e)
                    val app = application as? VeloApplication
                    app?.telemetryLogger?.logError(
                        component = TAG,
                        message = "IllegalArgumentException starting foreground service",
                        throwable = e
                    )
                    val repo = app?.rideRepository
                    val msg = e.localizedMessage ?: "Invalid arguments"
                    repo?.reportError("Failed to start ride service: $msg")
                    repo?.pauseRide()
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            ACTION_PAUSE -> {
                val repo = (application as? VeloApplication)?.rideRepository
                if (repo?.rideStatus?.value == RideStatus.RECORDING) {
                    repo.pauseRide()
                }
                lastNotificationUpdateTime = System.currentTimeMillis()
                updateNotification(repo?.telemetry?.value, isPaused = true)
            }
            ACTION_RESUME -> {
                val app = application as? VeloApplication
                val repo = app?.rideRepository
                if (repo?.rideStatus?.value == RideStatus.PAUSED) {
                    repo.resumeRide(isMockSimulatorEnabled)
                }
                cancelPauseReminderNotification(this)
                lastNotificationUpdateTime = System.currentTimeMillis()
                updateNotification(repo?.telemetry?.value, isPaused = false)
            }
            ACTION_STOP -> {
                val repo = (application as? VeloApplication)?.rideRepository
                if (repo?.rideStatus?.value == RideStatus.RECORDING || repo?.rideStatus?.value == RideStatus.PAUSED) {
                    repo.finishRide()
                }
                cancelPauseReminderNotification(this)
                telemetryJob?.cancel()
                telemetryJob = null
                lastNotifiedContent = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasBtPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
                this, Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun startTelemetryObservation() {
        telemetryJob?.cancel()
        val app = application as? VeloApplication ?: return
        val repo = app.rideRepository

        telemetryJob = serviceScope.launch {
            repo.telemetry.collect { tel ->
                val isPaused = repo.rideStatus.value == RideStatus.PAUSED
                if (!isPaused) {
                    cancelPauseReminderNotification(this@RideTrackingService)
                }
                val now = System.currentTimeMillis()
                val minIntervalMs = if (isPaused) {
                    NOTIFICATION_UPDATE_PAUSED_MS
                } else {
                    NOTIFICATION_UPDATE_RECORDING_MS
                }
                if (now - lastNotificationUpdateTime >= minIntervalMs) {
                    lastNotificationUpdateTime = now
                    updateNotification(tel, isPaused)
                }
            }
        }
    }

    private fun updateNotification(telemetry: RideTelemetry?, isPaused: Boolean) {
        val (title, contentText) = formatNotificationContent(telemetry, isPaused, currentUnitSystem)
        val signature = Triple(title, contentText, isPaused)
        if (signature == lastNotifiedContent) return
        lastNotifiedContent = signature
        val notification = buildNotification(telemetry, isPaused)
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(telemetry: RideTelemetry?, isPaused: Boolean): Notification {
        val (title, contentText) = formatNotificationContent(telemetry, isPaused, currentUnitSystem)

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (isPaused) {
            builder.addAction(
                android.R.drawable.ic_media_play,
                "Resume",
                resumePendingIntent
            )
        } else {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                "Pause",
                pausePendingIntent
            )
        }

        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            stopPendingIntent
        )

        return builder.build()
    }

    private fun createNotificationChannels() {
        val trackingChannel = NotificationChannel(
            CHANNEL_ID,
            "Ride Tracking",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Live cycling ride telemetry and GPS tracking"
        }

        val reminderChannel = NotificationChannel(
            REMINDER_CHANNEL_ID,
            "Ride Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Hourly reminders when a ride has been paused"
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(trackingChannel)
        manager?.createNotificationChannel(reminderChannel)
    }

    override fun onDestroy() {
        cancelPauseReminderNotification(this)
        val app = application as? VeloApplication
        if (app != null) {
            app.rideRepository.onPauseReminder = null
        }
        serviceScope.cancel()
        telemetryJob = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
