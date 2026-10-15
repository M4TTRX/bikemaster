package com.velo.wear.data

import android.util.Log
import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.velo.wear.theme.StatusConnected
import com.velo.wear.theme.StatusNotConnected
import com.velo.wear.theme.StatusPaused

@Keep
enum class WatchRideStatus(val dotColor: Color) {
    CONNECTED(StatusConnected),       // Green
    PAUSED(StatusPaused),             // Yellow
    NOT_CONNECTED(StatusNotConnected); // Red

    companion object {
        private const val TAG = "WatchRideStatus"

        fun fromRideStatusString(status: String?): WatchRideStatus? {
            if (status.isNullOrBlank()) {
                return NOT_CONNECTED
            }
            val trimmed = status.trim()
            val matched = RideStatus.entries.find { it.name.equals(trimmed, ignoreCase = true) }
            return if (matched != null) {
                matched.toWatchRideStatus()
            } else {
                Log.w(TAG, "Unrecognized ride status: '$status'")
                null
            }
        }

        fun fromRideStatusString(status: String?, currentStatus: WatchRideStatus): WatchRideStatus {
            return fromRideStatusString(status) ?: run {
                Log.w(TAG, "Unrecognized ride status '$status', retaining previous state: $currentStatus")
                currentStatus
            }
        }
    }
}
