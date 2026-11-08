package com.velo.app.util

import android.os.Build

/**
 * Helper to detect if the app is executing inside the Android Emulator.
 */
fun isRunningOnEmulator(): Boolean {
    val fingerprint = Build.FINGERPRINT.orEmpty()
    val model = Build.MODEL.orEmpty()
    val hardware = Build.HARDWARE.orEmpty()

    val matchesFingerprint = fingerprint.startsWith("generic") || fingerprint.startsWith("unknown")
    val matchesModel = listOf("google_sdk", "Emulator", "Android SDK built for x86").any { model.contains(it) }
    val matchesHardware = listOf("goldfish", "ranchu").any { hardware.contains(it) }
    val matchesOther = Build.MANUFACTURER.orEmpty().contains("Genymotion") ||
        "google_sdk" == Build.PRODUCT ||
        (Build.BRAND.orEmpty().startsWith("generic") && Build.DEVICE.orEmpty().startsWith("generic"))

    return matchesFingerprint || matchesModel || matchesHardware || matchesOther
}
