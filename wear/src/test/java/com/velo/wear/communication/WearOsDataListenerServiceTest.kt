package com.velo.wear.communication

import com.velo.wear.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearOsDataListenerServiceTest {

    @Test
    fun testPathConstants() {
        assertEquals("/velo/open_companion", WearOsDataListenerService.PATH_OPEN_COMPANION)
        assertEquals("/velo/status", WearOsDataListenerService.PATH_RIDE_STATUS)
        assertEquals(2001, WearOsDataListenerService.NOTIFICATION_ID)
    }

    @Test
    fun testShouldLaunchCompanion_onlyOnOpenCompanionWhenBackground() {
        // When in background, PATH_OPEN_COMPANION should trigger launch
        assertTrue(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = WearOsDataListenerService.PATH_OPEN_COMPANION,
                isActivityForeground = false
            )
        )

        // When in foreground, PATH_OPEN_COMPANION should NOT trigger launch
        assertFalse(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = WearOsDataListenerService.PATH_OPEN_COMPANION,
                isActivityForeground = true
            )
        )
    }

    @Test
    fun testShouldLaunchCompanion_neverOnRideStatus() {
        // PATH_RIDE_STATUS must be treated purely as state, NEVER as a launch trigger
        assertFalse(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = WearOsDataListenerService.PATH_RIDE_STATUS,
                isActivityForeground = false
            )
        )
        assertFalse(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = WearOsDataListenerService.PATH_RIDE_STATUS,
                isActivityForeground = true
            )
        )
    }

    @Test
    fun testShouldLaunchCompanion_neverOnUnknownPaths() {
        assertFalse(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = "/velo/status_request",
                isActivityForeground = false
            )
        )
        assertFalse(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = "/velo/heart_rate",
                isActivityForeground = false
            )
        )
        assertFalse(
            WearOsDataListenerService.shouldLaunchCompanion(
                path = "/unknown/path",
                isActivityForeground = false
            )
        )
    }

    @Test
    fun testMainActivityForegroundTracking() {
        // Verify isForeground can be updated and read
        MainActivity.isForeground = false
        assertFalse(MainActivity.isForeground)
        MainActivity.isForeground = true
        assertTrue(MainActivity.isForeground)
        MainActivity.isForeground = false
        assertFalse(MainActivity.isForeground)
    }
}
