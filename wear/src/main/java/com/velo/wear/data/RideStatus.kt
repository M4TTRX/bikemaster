package com.velo.wear.data

import com.velo.shared.WearStatusSignal

typealias RideStatus = WearStatusSignal

fun RideStatus.toWatchRideStatus(): WatchRideStatus = WatchRideStatus.fromSignal(this)
