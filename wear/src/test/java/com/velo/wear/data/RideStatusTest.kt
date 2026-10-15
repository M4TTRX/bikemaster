package com.velo.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RideStatusTest {

    @Test
    fun testAllEntriesMapToExpectedWatchRideStatus() {
        assertEquals(WatchRideStatus.CONNECTED, RideStatus.IDLE.toWatchRideStatus())
        assertEquals(WatchRideStatus.CONNECTED, RideStatus.RECORDING.toWatchRideStatus())
        assertEquals(WatchRideStatus.PAUSED, RideStatus.PAUSED.toWatchRideStatus())
        assertEquals(WatchRideStatus.CONNECTED, RideStatus.FINISHED.toWatchRideStatus())
        assertEquals(WatchRideStatus.CONNECTED, RideStatus.CONNECTED.toWatchRideStatus())
        assertEquals(WatchRideStatus.NOT_CONNECTED, RideStatus.NOT_CONNECTED.toWatchRideStatus())
        assertEquals(WatchRideStatus.NOT_CONNECTED, RideStatus.DISCONNECTED.toWatchRideStatus())
    }
}
