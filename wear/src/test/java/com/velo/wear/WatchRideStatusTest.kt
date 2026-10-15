package com.velo.wear

import com.velo.wear.data.WatchRideStatus
import com.velo.wear.theme.StatusConnected
import com.velo.wear.theme.StatusNotConnected
import com.velo.wear.theme.StatusPaused
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchRideStatusTest {

    @Test
    fun testStatusDotColors() {
        assertEquals(StatusConnected, WatchRideStatus.CONNECTED.dotColor)
        assertEquals(StatusPaused, WatchRideStatus.PAUSED.dotColor)
        assertEquals(StatusNotConnected, WatchRideStatus.NOT_CONNECTED.dotColor)
    }

    @Test
    fun testFromRideStatusString_validInputs() {
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("RECORDING"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("recording"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("CONNECTED"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("connected"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("IDLE"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("idle"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("FINISHED"))
        assertEquals(WatchRideStatus.CONNECTED, WatchRideStatus.fromRideStatusString("finished"))

        assertEquals(WatchRideStatus.PAUSED, WatchRideStatus.fromRideStatusString("PAUSED"))
        assertEquals(WatchRideStatus.PAUSED, WatchRideStatus.fromRideStatusString("paused"))

        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString("NOT_CONNECTED"))
        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString("not_connected"))
        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString("DISCONNECTED"))
        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString("disconnected"))
        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString(null))
        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString(""))
        assertEquals(WatchRideStatus.NOT_CONNECTED, WatchRideStatus.fromRideStatusString("   "))
    }

    @Test
    fun testFromRideStatusString_unrecognizedInputsReturnNull() {
        assertNull(WatchRideStatus.fromRideStatusString("UNKNOWN"))
        assertNull(WatchRideStatus.fromRideStatusString("INVALID_STATUS"))
        assertNull(WatchRideStatus.fromRideStatusString("5000"))
        assertNull(WatchRideStatus.fromRideStatusString("RECORD"))
        assertNull(WatchRideStatus.fromRideStatusString("STOP"))
    }

    @Test
    fun testFromRideStatusString_withCurrentStatusRetainsOnUnrecognized() {
        // Unrecognized status retains previous/current status
        assertEquals(
            WatchRideStatus.PAUSED,
            WatchRideStatus.fromRideStatusString("UNKNOWN", WatchRideStatus.PAUSED)
        )
        assertEquals(
            WatchRideStatus.CONNECTED,
            WatchRideStatus.fromRideStatusString("INVALID_STATUS", WatchRideStatus.CONNECTED)
        )
        assertEquals(
            WatchRideStatus.NOT_CONNECTED,
            WatchRideStatus.fromRideStatusString("5000", WatchRideStatus.NOT_CONNECTED)
        )

        // Valid status still updates correctly when currentStatus is provided
        assertEquals(
            WatchRideStatus.CONNECTED,
            WatchRideStatus.fromRideStatusString("RECORDING", WatchRideStatus.PAUSED)
        )
        assertEquals(
            WatchRideStatus.PAUSED,
            WatchRideStatus.fromRideStatusString("PAUSED", WatchRideStatus.CONNECTED)
        )
        assertEquals(
            WatchRideStatus.NOT_CONNECTED,
            WatchRideStatus.fromRideStatusString("NOT_CONNECTED", WatchRideStatus.CONNECTED)
        )
        assertEquals(
            WatchRideStatus.NOT_CONNECTED,
            WatchRideStatus.fromRideStatusString(null, WatchRideStatus.CONNECTED)
        )
        assertEquals(
            WatchRideStatus.NOT_CONNECTED,
            WatchRideStatus.fromRideStatusString("", WatchRideStatus.CONNECTED)
        )
    }
}
