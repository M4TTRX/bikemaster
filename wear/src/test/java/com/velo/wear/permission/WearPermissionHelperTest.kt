package com.velo.wear.permission

import android.Manifest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearPermissionHelperTest {

    @Test
    fun testRequiredPermissions_sdkBelow34() {
        val permissionsSdk33 = WearPermissionHelper.getRequiredPermissions(sdkInt = 33)
        assertArrayEquals(
            arrayOf(Manifest.permission.BODY_SENSORS),
            permissionsSdk33
        )

        val permissionsSdk30 = WearPermissionHelper.getRequiredPermissions(sdkInt = 30)
        assertArrayEquals(
            arrayOf(Manifest.permission.BODY_SENSORS),
            permissionsSdk30
        )
    }

    @Test
    fun testRequiredPermissions_sdk34AndAbove() {
        val permissionsSdk34 = WearPermissionHelper.getRequiredPermissions(sdkInt = 34)
        assertArrayEquals(
            arrayOf(
                Manifest.permission.BODY_SENSORS,
                "android.permission.health.READ_HEART_RATE"
            ),
            permissionsSdk34
        )

        val permissionsSdk35 = WearPermissionHelper.getRequiredPermissions(sdkInt = 35)
        assertArrayEquals(
            arrayOf(
                Manifest.permission.BODY_SENSORS,
                "android.permission.health.READ_HEART_RATE"
            ),
            permissionsSdk35
        )
    }

    @Test
    fun testComputePermissionState_allGranted() {
        val state = WearPermissionHelper.computePermissionState(
            hasAllPermissions = true,
            shouldShowRationale = false,
            hasRequestedBefore = true
        )
        assertEquals(WearPermissionState.GRANTED, state)
    }

    @Test
    fun testComputePermissionState_rationaleWhenDeniedOnce() {
        val state = WearPermissionHelper.computePermissionState(
            hasAllPermissions = false,
            shouldShowRationale = true,
            hasRequestedBefore = true
        )
        assertEquals(WearPermissionState.RATIONALE, state)
    }

    @Test
    fun testComputePermissionState_permanentlyDenied() {
        val state = WearPermissionHelper.computePermissionState(
            hasAllPermissions = false,
            shouldShowRationale = false,
            hasRequestedBefore = true
        )
        assertEquals(WearPermissionState.PERMANENTLY_DENIED, state)
    }

    @Test
    fun testComputePermissionState_initialLaunchBeforeRequest() {
        val state = WearPermissionHelper.computePermissionState(
            hasAllPermissions = false,
            shouldShowRationale = false,
            hasRequestedBefore = false
        )
        assertEquals(WearPermissionState.RATIONALE, state)
    }

    @Test
    fun testShouldPromptOnLaunch_firstLaunch() {
        val shouldPrompt = WearPermissionHelper.shouldPromptOnLaunch(
            hasAllPermissions = false,
            hasRequestedThisLaunch = false,
            hasRequestedBefore = false,
            shouldShowRationale = false
        )
        assertTrue("Initial launch should prompt for permissions once", shouldPrompt)
    }

    @Test
    fun testShouldPromptOnLaunch_alreadyGranted() {
        val shouldPrompt = WearPermissionHelper.shouldPromptOnLaunch(
            hasAllPermissions = true,
            hasRequestedThisLaunch = false,
            hasRequestedBefore = false,
            shouldShowRationale = false
        )
        assertFalse("Granted permissions should not prompt", shouldPrompt)
    }

    @Test
    fun testShouldPromptOnLaunch_alreadyRequestedThisLaunch_preventsLoop() {
        val shouldPrompt = WearPermissionHelper.shouldPromptOnLaunch(
            hasAllPermissions = false,
            hasRequestedThisLaunch = true,
            hasRequestedBefore = true,
            shouldShowRationale = true
        )
        assertFalse("Already requested this launch must prevent onResume prompt loops", shouldPrompt)
    }

    @Test
    fun testShouldPromptOnLaunch_deniedOnceRationale_waitsForExplicitGrant() {
        val shouldPrompt = WearPermissionHelper.shouldPromptOnLaunch(
            hasAllPermissions = false,
            hasRequestedThisLaunch = false,
            hasRequestedBefore = true,
            shouldShowRationale = true
        )
        assertFalse("Denied once must not prompt dialog again without explicit Grant tap", shouldPrompt)
    }

    @Test
    fun testShouldPromptOnLaunch_permanentlyDenied_showsSettingsInsteadOfPrompt() {
        val shouldPrompt = WearPermissionHelper.shouldPromptOnLaunch(
            hasAllPermissions = false,
            hasRequestedThisLaunch = false,
            hasRequestedBefore = true,
            shouldShowRationale = false
        )
        assertFalse("Permanently denied must show settings chip instead of prompting", shouldPrompt)
    }
}
