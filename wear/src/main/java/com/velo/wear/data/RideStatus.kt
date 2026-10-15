package com.velo.wear.data

import androidx.annotation.Keep

@Keep
enum class RideStatus {
    IDLE,
    RECORDING,
    PAUSED,
    FINISHED,
    CONNECTED,
    NOT_CONNECTED,
    DISCONNECTED;

    fun toWatchRideStatus(): WatchRideStatus {
        return when (this) {
            PAUSED -> WatchRideStatus.PAUSED
            NOT_CONNECTED, DISCONNECTED -> WatchRideStatus.NOT_CONNECTED
            IDLE, RECORDING, FINISHED, CONNECTED -> WatchRideStatus.CONNECTED
        }
    }
}
