package com.velo.app.ui

import com.velo.app.model.RideStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CockpitPageTest {

    @Test
    fun cockpitPagesAreOrderedSettingsLeftDashboardCenterPastRidesRight() {
        assertEquals(0, CockpitPage.SETTINGS.ordinal)
        assertEquals(1, CockpitPage.DASHBOARD.ordinal)
        assertEquals(2, CockpitPage.PAST_RIDES.ordinal)
        assertEquals(3, CockpitPage.entries.size)
    }

    @Test
    fun navigationIsLockedWhileRecordingOrPausedAndUnlockedWhenIdleOrFinished() {
        assertTrue(isRideNavigationLocked(RideStatus.RECORDING))
        assertTrue(isRideNavigationLocked(RideStatus.PAUSED))
        assertFalse(isRideNavigationLocked(RideStatus.IDLE))
        assertFalse(isRideNavigationLocked(RideStatus.FINISHED))
    }
}
