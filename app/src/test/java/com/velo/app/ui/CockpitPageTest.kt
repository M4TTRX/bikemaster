package com.velo.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CockpitPageTest {

    @Test
    fun cockpitPagesAreOrderedSettingsLeftDashboardCenterPastRidesRight() {
        assertEquals(0, CockpitPage.SETTINGS.ordinal)
        assertEquals(1, CockpitPage.DASHBOARD.ordinal)
        assertEquals(2, CockpitPage.PAST_RIDES.ordinal)
        assertEquals(3, CockpitPage.entries.size)
    }
}
