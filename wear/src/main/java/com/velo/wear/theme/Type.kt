package com.velo.wear.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.velo.wear.R
import java.util.concurrent.ConcurrentHashMap

val RobotoFlexFontFamily = FontFamily(
    Font(R.font.roboto_flex)
)

private val fontCache = ConcurrentHashMap<Pair<Float, Int>, FontFamily>()
private val roundedFontCache = ConcurrentHashMap<Triple<Float, Int, Float>, FontFamily>()

private const val MIN_FONT_WEIGHT = 100
private const val MAX_FONT_WEIGHT = 1000
private const val FULL_ROUNDNESS = 100f

/**
 * Wear OS 6 standard variable font helper.
 * Dynamically creates and caches Roboto Flex instances with variable axes:
 * - wdth: width axis (25 to 151)
 * - wght: weight axis (100 to 1000)
 */
@OptIn(ExperimentalTextApi::class)
fun getRobotoFlexFont(width: Float = 100f, weight: Int = 400): FontFamily {
    val key = Pair(width, weight)
    return fontCache.computeIfAbsent(key) {
        FontFamily(
            Font(
                resId = R.font.roboto_flex,
                variationSettings = FontVariation.Settings(
                    FontVariation.width(width),
                    FontVariation.weight(weight)
                )
            )
        )
    }
}

/**
 * Rounded Wear OS variable font helper.
 * Uses the device's rounded Google Sans Flex (`ROND = 100`) on Wear OS 6+ devices
 * (e.g. Pixel Watch) and falls back to bundled Roboto Flex on older devices or tests.
 */
@OptIn(ExperimentalTextApi::class)
fun getWearRoundedFont(
    width: Float = 100f,
    weight: Int = 700,
    opticalSize: Float = 40f
): FontFamily {
    val safeWeight = weight.coerceIn(MIN_FONT_WEIGHT, MAX_FONT_WEIGHT)
    val key = Triple(width, safeWeight, opticalSize)
    return roundedFontCache.computeIfAbsent(key) {
        FontFamily(
            Font(
                familyName = DeviceFontFamilyName("google-sans-flex"),
                weight = FontWeight(safeWeight),
                variationSettings = FontVariation.Settings(
                    FontVariation.width(width),
                    FontVariation.weight(safeWeight),
                    FontVariation.Setting("ROND", FULL_ROUNDNESS),
                    FontVariation.Setting("opsz", opticalSize)
                )
            ),
            Font(
                resId = R.font.roboto_flex,
                weight = FontWeight(safeWeight),
                variationSettings = FontVariation.Settings(
                    FontVariation.width(width),
                    FontVariation.weight(safeWeight)
                )
            )
        )
    }
}
