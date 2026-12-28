@file:Suppress("FunctionNaming")

package com.velo.app.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.R
import kotlin.math.roundToInt

val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = Color(0xFF000000),
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    error = DarkError,
    errorContainer = DarkErrorContainer,
    onError = DarkOnError,
    onErrorContainer = DarkOnErrorContainer,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant
)

val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    error = LightError,
    errorContainer = LightErrorContainer,
    onError = LightOnError,
    onErrorContainer = LightOnErrorContainer,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

val RobotoFlexFontFamily = FontFamily(
    Font(R.font.roboto_flex)
)

val BarlowCondensedSpeedFontFamily = FontFamily(
    Font(R.font.barlow_condensed_bold_italic)
)

private data class RobotoFlexKey(
    val width: Int,
    val weight: Int,
    val uppercaseHeight: Int
)

private const val MIN_ROBO_WIDTH = 25
private const val MAX_ROBO_WIDTH = 151
private const val MIN_ROBO_WEIGHT = 100
private const val MAX_ROBO_WEIGHT = 1000
private const val MIN_ROBO_YTUC = 528
private const val MAX_ROBO_YTUC = 760

private val fontCache = java.util.concurrent.ConcurrentHashMap<RobotoFlexKey, FontFamily>()

/**
 * Helper to dynamically create and cache a Roboto Flex font style with continuous variable axes:
 * - wdth: width axis (25 to 151, quantized to integer steps)
 * - wght: weight axis (100 to 1000)
 * - YTUC: uppercase height axis (528 to 760, quantized to integer steps)
 */
@OptIn(ExperimentalTextApi::class)
fun getRobotoFlexFont(
    width: Float = 100f,
    weight: Int = 400,
    uppercaseHeight: Float = 712f
): FontFamily {
    val quantizedWidth = width.roundToInt().coerceIn(MIN_ROBO_WIDTH, MAX_ROBO_WIDTH)
    val clampedWeight = weight.coerceIn(MIN_ROBO_WEIGHT, MAX_ROBO_WEIGHT)
    val quantizedYtuc = uppercaseHeight.roundToInt().coerceIn(MIN_ROBO_YTUC, MAX_ROBO_YTUC)
    val key = RobotoFlexKey(
        width = quantizedWidth,
        weight = clampedWeight,
        uppercaseHeight = quantizedYtuc
    )
    return fontCache.computeIfAbsent(key) {
        FontFamily(
            Font(
                resId = R.font.roboto_flex,
                variationSettings = FontVariation.Settings(
                    FontVariation.width(quantizedWidth.toFloat()),
                    FontVariation.weight(clampedWeight),
                    FontVariation.Setting("YTUC", quantizedYtuc.toFloat())
                )
            )
        )
    }
}

val VeloExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val CachedVeloExpressiveTypography: Typography by lazy {
    buildVeloExpressiveTypography()
}

@Suppress("MagicNumber")
fun veloExpressiveTypography(): Typography = CachedVeloExpressiveTypography

@Suppress("MagicNumber")
private fun buildVeloExpressiveTypography(): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = getRobotoFlexFont(width = 88f, weight = 800),
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = getRobotoFlexFont(width = 90f, weight = 800),
        fontSize = 32.sp,
        lineHeight = 38.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = getRobotoFlexFont(width = 92f, weight = 750),
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = getRobotoFlexFont(width = 92f, weight = 700),
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = getRobotoFlexFont(width = 94f, weight = 650),
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = getRobotoFlexFont(width = 96f, weight = 450),
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = getRobotoFlexFont(width = 96f, weight = 400),
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = getRobotoFlexFont(width = 96f, weight = 450),
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = getRobotoFlexFont(width = 95f, weight = 700),
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = getRobotoFlexFont(width = 95f, weight = 650),
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = getRobotoFlexFont(width = 92f, weight = 700),
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.5.sp
    )
)

private val OledPitchBlack = Color(0xFF000000)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VeloTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) {
                dynamicDarkColorScheme(context).copy(background = OledPitchBlack)
            } else {
                dynamicLightColorScheme(context)
            }
        }
        darkTheme -> DarkColorScheme.copy(
            background = OledPitchBlack
        )
        else -> LightColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = VeloExpressiveShapes,
        typography = veloExpressiveTypography(),
        content = content
    )
}
