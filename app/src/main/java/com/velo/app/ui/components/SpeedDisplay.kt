@file:Suppress(
    "MagicNumber",
    "LongMethod",
    "CyclomaticComplexMethod",
    "FunctionNaming"
)

package com.velo.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.UnitSystem
import com.velo.app.model.kmhToDisplaySpeed
import com.velo.app.ui.theme.getRobotoFlexFont
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

private const val MIN_STRETCH_WIDTH_AXIS = 25f
private const val MAX_STRETCH_WIDTH_AXIS = 135f
private const val FULL_MIN_FONT_SIZE_SP = 120f
private const val FULL_MAX_FONT_SIZE_SP = 188f
private const val COMPACT_MIN_FONT_SIZE_SP = 78f
private const val COMPACT_MAX_FONT_SIZE_SP = 98f
private const val FULL_UNIT_RESERVE_DP = 28f
private const val COMPACT_LABEL_RESERVE_DP = 20f
private const val DEFAULT_FULL_WIDTH_DP = 360f
private const val DEFAULT_FULL_HEIGHT_DP = 220f
private const val DEFAULT_COMPACT_WIDTH_DP = 190f
private const val DEFAULT_COMPACT_HEIGHT_DP = 110f
private const val FULL_SPEED_WEIGHT = 650
private const val COMPACT_SPEED_WEIGHT = 700
private const val MAX_SPEED_YTUC = 760f
private const val DECIMAL_GLYPH_UNITS = 0.35f
private const val DIGIT_ADVANCE_RATIO_AT_100 = 0.56f
private const val PER_DIGIT_HORIZONTAL_PADDING_DP = 6f
private const val FULL_HORIZONTAL_MARGIN_DP = 16f
private const val COMPACT_HORIZONTAL_MARGIN_DP = 8f

/**
 * Container-adaptive Roboto Flex configuration for the speed readout.
 */
data class SpeedStretchSpec(
    val fontSizeSp: Float,
    val widthAxis: Float,
    val weight: Int,
    val uppercaseHeight: Float
)

/**
 * Computes a deterministic Roboto Flex size, width stretch (`wdth`), weight (`wght`), and
 * uppercase height (`YTUC`) from available container bounds and integer digit count.
 */
fun computeSpeedStretchSpec(
    availableWidthDp: Float,
    availableHeightDp: Float,
    integerDigits: Int,
    compactMode: Boolean
): SpeedStretchSpec {
    val clampedDigits = integerDigits.coerceAtLeast(1)
    val effectiveWidthDp = when {
        availableWidthDp.isFinite() && availableWidthDp > 0f -> availableWidthDp
        compactMode -> DEFAULT_COMPACT_WIDTH_DP
        else -> DEFAULT_FULL_WIDTH_DP
    }
    val effectiveHeightDp = when {
        availableHeightDp.isFinite() && availableHeightDp > 0f -> availableHeightDp
        compactMode -> DEFAULT_COMPACT_HEIGHT_DP
        else -> DEFAULT_FULL_HEIGHT_DP
    }

    val fontSizeSp = if (compactMode) {
        (effectiveHeightDp - COMPACT_LABEL_RESERVE_DP)
            .coerceIn(COMPACT_MIN_FONT_SIZE_SP, COMPACT_MAX_FONT_SIZE_SP)
    } else {
        (effectiveHeightDp - FULL_UNIT_RESERVE_DP)
            .coerceIn(FULL_MIN_FONT_SIZE_SP, FULL_MAX_FONT_SIZE_SP)
    }

    val totalGlyphUnits = clampedDigits.toFloat() + 1f + DECIMAL_GLYPH_UNITS
    val digitCount = clampedDigits + 1
    val horizontalMarginDp = if (compactMode) COMPACT_HORIZONTAL_MARGIN_DP else FULL_HORIZONTAL_MARGIN_DP
    val usableWidthDp = (effectiveWidthDp - digitCount * PER_DIGIT_HORIZONTAL_PADDING_DP - horizontalMarginDp)
        .coerceAtLeast(0f)

    val glyphWidthAt100 = fontSizeSp * DIGIT_ADVANCE_RATIO_AT_100 * totalGlyphUnits
    val rawWidthAxis = if (glyphWidthAt100 > 0f) {
        (usableWidthDp / glyphWidthAt100) * 100f
    } else {
        MIN_STRETCH_WIDTH_AXIS
    }

    return SpeedStretchSpec(
        fontSizeSp = fontSizeSp,
        widthAxis = rawWidthAxis.coerceIn(MIN_STRETCH_WIDTH_AXIS, MAX_STRETCH_WIDTH_AXIS),
        weight = if (compactMode) COMPACT_SPEED_WEIGHT else FULL_SPEED_WEIGHT,
        uppercaseHeight = MAX_SPEED_YTUC
    )
}

@Composable
fun SpeedDisplay(
    speedValue: Float,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier,
    compactMode: Boolean = false
) {
    val displaySpeed = kmhToDisplaySpeed(speedValue, unitSystem)
    val formattedSpeed = String.format(Locale.US, "%.1f", displaySpeed)
    val integerPart = formattedSpeed.substringBefore(".")
    val numDigits = integerPart.length

    val unitText = if (unitSystem == UnitSystem.METRIC) "km / h" else "mph"

    // Milestone 10 km/h boundary detection (e.g. 9 to 10, or crossing any decade)
    val currentTens = (displaySpeed / 10).toInt()
    var previousTens by remember { mutableStateOf<Int?>(null) }
    val milestoneScaleX = remember { Animatable(1f) }
    val milestoneScaleY = remember { Animatable(1f) }

    LaunchedEffect(currentTens) {
        if (previousTens != null && previousTens != currentTens) {
            // Kinetic horizontal stretch-pop for the speed milestone
            coroutineScope {
                launch {
                    milestoneScaleX.animateTo(
                        targetValue = 1.08f,
                        animationSpec = spring(
                            dampingRatio = 0.55f,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                    milestoneScaleX.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.68f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                launch {
                    milestoneScaleY.animateTo(
                        targetValue = 0.95f,
                        animationSpec = spring(
                            dampingRatio = 0.55f,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                    milestoneScaleY.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.68f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            }
        }
        previousTens = currentTens
    }

    val decimalDigit = formattedSpeed.substringAfter(".", "0").firstOrNull() ?: '0'
    val unitsDigit = integerPart.lastOrNull() ?: '0'
    val tensDigit = integerPart.getOrNull(integerPart.length - 2)
    val hundredsDigit = integerPart.getOrNull(integerPart.length - 3)

    var lastTensDigit by remember { mutableStateOf('1') }
    if (tensDigit != null) {
        lastTensDigit = tensDigit
    }

    var lastHundredsDigit by remember { mutableStateOf('1') }
    if (hundredsDigit != null) {
        lastHundredsDigit = hundredsDigit
    }

    val containerModifier = if (compactMode) {
        modifier
    } else {
        modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
    }

    BoxWithConstraints(
        modifier = containerModifier,
        contentAlignment = if (compactMode) Alignment.BottomStart else Alignment.Center
    ) {
        val availableWidthDp = if (constraints.hasBoundedWidth && maxWidth != Dp.Infinity) {
            maxWidth.value
        } else {
            Float.POSITIVE_INFINITY
        }
        val availableHeightDp = if (constraints.hasBoundedHeight && maxHeight != Dp.Infinity) {
            maxHeight.value
        } else {
            Float.POSITIVE_INFINITY
        }

        val spec = computeSpeedStretchSpec(
            availableWidthDp = availableWidthDp,
            availableHeightDp = availableHeightDp,
            integerDigits = numDigits,
            compactMode = compactMode
        )
        val animatedWidth by animateFloatAsState(
            targetValue = spec.widthAxis,
            animationSpec = spring(
                dampingRatio = 0.8f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "SpeedWidthAxis"
        )
        val speedFontFamily = getRobotoFlexFont(
            width = animatedWidth,
            weight = spec.weight,
            uppercaseHeight = spec.uppercaseHeight
        )
        val fontSize = spec.fontSizeSp.sp

        val speedDigitColor = MaterialTheme.colorScheme.onBackground
        val speedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant

        Column(
            modifier = if (compactMode) Modifier else Modifier.fillMaxWidth(),
            horizontalAlignment = if (compactMode) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = if (compactMode) Arrangement.Bottom else Arrangement.Center
        ) {
            if (compactMode) {
                val topLabelText = if (unitSystem == UnitSystem.METRIC) "SPEED • KM/H" else "SPEED • MPH"
                Text(
                    text = topLabelText,
                    color = speedLabelColor,
                    fontSize = 14.sp,
                    fontFamily = getRobotoFlexFont(width = 92f, weight = 700),
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            // Colossal Adaptive Speed Value with Milestone Stretch-Pop in stretched Roboto Flex
            Row(
                modifier = Modifier.graphicsLayer {
                    scaleX = milestoneScaleX.value
                    scaleY = milestoneScaleY.value
                },
                horizontalArrangement = if (compactMode) Arrangement.Start else Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Hundreds digit (visible for >= 100)
                AnimatedVisibility(
                    visible = hundredsDigit != null,
                    enter = fadeIn() + scaleIn(
                        initialScale = 0.7f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) + expandHorizontally(clip = false),
                    exit = fadeOut() + scaleOut(targetScale = 0.8f) + shrinkHorizontally(clip = false)
                ) {
                    AnimatedDigit(
                        digit = hundredsDigit ?: lastHundredsDigit,
                        fontSize = fontSize,
                        fontFamily = speedFontFamily,
                        color = speedDigitColor
                    )
                }

                // Tens digit (visible for >= 10)
                AnimatedVisibility(
                    visible = tensDigit != null,
                    enter = fadeIn() + scaleIn(
                        initialScale = 0.7f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) + expandHorizontally(clip = false),
                    exit = fadeOut() + scaleOut(targetScale = 0.8f) + shrinkHorizontally(clip = false)
                ) {
                    AnimatedDigit(
                        digit = tensDigit ?: lastTensDigit,
                        fontSize = fontSize,
                        fontFamily = speedFontFamily,
                        color = speedDigitColor
                    )
                }

                // Units digit (always visible)
                AnimatedDigit(
                    digit = unitsDigit,
                    fontSize = fontSize,
                    fontFamily = speedFontFamily,
                    color = speedDigitColor
                )

                // Static decimal separator
                Text(
                    text = ".",
                    color = speedDigitColor,
                    fontSize = fontSize,
                    fontFamily = speedFontFamily,
                    lineHeight = fontSize,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1
                )

                // Tenths digit (always visible)
                AnimatedDigit(
                    digit = decimalDigit,
                    fontSize = fontSize,
                    fontFamily = speedFontFamily,
                    color = speedDigitColor
                )
            }

            if (!compactMode) {
                // Wide letter-spaced unit
                Text(
                    text = unitText.uppercase(),
                    color = speedLabelColor,
                    fontSize = 15.sp,
                    fontFamily = getRobotoFlexFont(width = 110f, weight = 600),
                    letterSpacing = 2.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun AnimatedDigit(
    digit: Char,
    fontSize: TextUnit,
    fontFamily: FontFamily,
    color: Color = MaterialTheme.colorScheme.onBackground,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = digit,
        transitionSpec = {
            val isIncreasing = targetState > initialState
            if (isIncreasing) {
                (slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 440f
                    ),
                    initialOffsetY = { it / 2 }
                ) + fadeIn() + scaleIn(
                    initialScale = 0.78f,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 440f
                    )
                )).togetherWith(
                    slideOutVertically(
                        animationSpec = spring(stiffness = 440f),
                        targetOffsetY = { -it / 2 }
                    ) + fadeOut() + scaleOut(targetScale = 0.85f)
                ) using SizeTransform(clip = false)
            } else {
                (slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 440f
                    ),
                    initialOffsetY = { -it / 2 }
                ) + fadeIn() + scaleIn(
                    initialScale = 0.78f,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 440f
                    )
                )).togetherWith(
                    slideOutVertically(
                        animationSpec = spring(stiffness = 440f),
                        targetOffsetY = { it / 2 }
                    ) + fadeOut() + scaleOut(targetScale = 0.85f)
                ) using SizeTransform(clip = false)
            }
        },
        contentAlignment = Alignment.Center,
        label = "SpeedDigitAnimation",
        modifier = modifier
    ) { char ->
        Text(
            text = char.toString(),
            color = color,
            fontSize = fontSize,
            fontFamily = fontFamily,
            lineHeight = fontSize,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 3.dp)
        )
    }
}

