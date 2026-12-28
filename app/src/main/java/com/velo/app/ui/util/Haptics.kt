package com.velo.app.ui.util

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Utility extension to trigger crisp tactile click haptic feedback on button presses.
 * Uses KEYBOARD_TAP / VIRTUAL_KEY with FLAG_IGNORE_GLOBAL_SETTING to ensure
 * reliable haptic perception on Android devices.
 */
fun View.performAppClickHaptic() {
    val performed = performHapticFeedback(
        HapticFeedbackConstants.KEYBOARD_TAP,
        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
    )
    if (!performed) {
        performHapticFeedback(
            HapticFeedbackConstants.VIRTUAL_KEY,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
    }
}

/**
 * Triggers a light tactile tick when scrubbing or hovering across chart samples.
 * Prefers [HapticFeedbackConstants.SEGMENT_FREQUENT_TICK] on Android 14+ and falls
 * back to [HapticFeedbackConstants.CLOCK_TICK] / [HapticFeedbackConstants.KEYBOARD_TAP].
 */
@Suppress("DEPRECATION")
fun View.performChartScrubHaptic() {
    val primaryConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    val performed = performHapticFeedback(
        primaryConstant,
        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
    )
    if (!performed) {
        performHapticFeedback(
            HapticFeedbackConstants.CLOCK_TICK,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
    }
}

/**
 * Subtle tick haptic for continuous scrubbing across telemetry chart samples.
 */
fun View.performAppTickHaptic() {
    val performed = performHapticFeedback(
        HapticFeedbackConstants.CLOCK_TICK,
        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
    )
    if (!performed) {
        performAppClickHaptic()
    }
}
