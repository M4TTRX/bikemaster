package com.velo.wear.data

import android.util.Log
import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.velo.shared.WearProtocol
import com.velo.shared.WearStatusSignal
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

        fun fromSignal(signal: WearStatusSignal): WatchRideStatus = when (signal) {
            WearStatusSignal.PAUSED -> PAUSED
            WearStatusSignal.NOT_CONNECTED,
            WearStatusSignal.DISCONNECTED -> NOT_CONNECTED
            WearStatusSignal.IDLE,
            WearStatusSignal.RECORDING,
            WearStatusSignal.FINISHED,
            WearStatusSignal.CONNECTED -> CONNECTED
        }

        fun fromRideStatusString(status: String?): WatchRideStatus? {
            val matched = WearProtocol.parseWearStatusSignal(status)
            return if (matched != null) {
                fromSignal(matched)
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
