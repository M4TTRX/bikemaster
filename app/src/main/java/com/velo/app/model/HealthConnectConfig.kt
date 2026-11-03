package com.velo.app.model

import androidx.annotation.Keep

@Keep
data class HealthConnectConfig(
    val isSyncEnabled: Boolean = true,
    val hasDismissedInvite: Boolean = false,
    val syncExerciseRoute: Boolean = true,
    val syncSpeedAndDistance: Boolean = true,
    val syncHeartRate: Boolean = true,
    val syncPower: Boolean = true,
    val syncCadence: Boolean = true
)
