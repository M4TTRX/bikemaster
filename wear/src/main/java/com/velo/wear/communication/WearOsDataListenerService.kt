package com.velo.wear.communication

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.velo.shared.WearProtocol
import com.velo.wear.MainActivity
import com.velo.wear.data.WatchRideStatus

class WearOsDataListenerService : WearableListenerService() {

    companion object {
        private const val TAG = "WearOsDataListener"
        const val PATH_RIDE_STATUS = WearProtocol.PATH_RIDE_STATUS
        const val PATH_OPEN_COMPANION = WearProtocol.PATH_OPEN_COMPANION
        private const val CHANNEL_ID = "velo_companion_launch"
        const val NOTIFICATION_ID = 2001

        fun cancelNotification(context: Context) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            notificationManager?.cancel(NOTIFICATION_ID)
        }

        fun shouldLaunchCompanion(path: String, isActivityForeground: Boolean): Boolean {
            return path == PATH_OPEN_COMPANION && !isActivityForeground
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        Log.d(TAG, "onMessageReceived: path=${messageEvent.path}")
        when (messageEvent.path) {
            PATH_OPEN_COMPANION -> {
                if (shouldLaunchCompanion(messageEvent.path, MainActivity.isForeground)) {
                    launchCompanionApp()
                } else {
                    Log.d(TAG, "MainActivity is already in foreground, skipping companion launch")
                    cancelNotification(this)
                }
            }
            PATH_RIDE_STATUS -> {
                // Treated purely as state, not a launch trigger.
                // Status changes are received directly by WearCopilotManager when the companion app is running.
                val status = String(messageEvent.data, Charsets.UTF_8).trim()
                val parsed = WatchRideStatus.fromRideStatusString(status)
                if (parsed == null) {
                    Log.w(TAG, "Received unrecognized ride status update: $status")
                } else {
                    Log.d(TAG, "Received ride status update: $status (state only, not launching)")
                }
            }
        }
    }

    private fun launchCompanionApp() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        try {
            startActivity(launchIntent)
            Log.d(TAG, "Direct startActivity succeeded")
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Direct startActivity failed: activity not found, falling back to notification", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Direct startActivity failed: security exception, falling back to notification", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Direct startActivity failed: illegal state, falling back to notification", e)
        }

        // Post high-priority notification so the user can tap to open companion if direct launch was restricted
        try {
            showCompanionNotification(launchIntent)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException posting companion notification", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "IllegalStateException posting companion notification", e)
        }
    }

    private fun showCompanionNotification(intent: Intent) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ride Companion",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Opens Velo companion app on watch"
        }
        notificationManager.createNotificationChannel(channel)

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Velo Ride Active")
            .setContentText("Tap to open companion")
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
