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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.UnitSystem
import com.velo.app.model.kmhToDisplaySpeed
import com.velo.app.ui.theme.BarlowCondensedSpeedFontFamily
import com.velo.app.ui.theme.getRobotoFlexFont
import java.util.Locale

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

    val fontSize = if (compactMode) {
        86.sp
    } else {
        if (numDigits >= 3) 135.sp else 156.sp
    }

    val unitText = if (unitSystem == UnitSystem.METRIC) "km / h" else "mph"

    // Milestone 10 km/h boundary detection (e.g. 9 to 10, or crossing any decade)
    val currentTens = (displaySpeed / 10).toInt()
    var previousTens by remember { mutableStateOf<Int?>(null) }
    val milestoneBounceScale = remember { Animatable(1f) }

    LaunchedEffect(currentTens) {
        if (previousTens != null && previousTens != currentTens) {
            // Kinetic squash & pop bounce for the speed milestone
            milestoneBounceScale.animateTo(
                targetValue = 1.15f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            milestoneBounceScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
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

    val colModifier = if (compactMode) {
        modifier
    } else {
        modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
    }

    Column(
        modifier = colModifier,
        horizontalAlignment = if (compactMode) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = if (compactMode) Arrangement.Bottom else Arrangement.Center
    ) {
        if (compactMode) {
            val topLabelText = if (unitSystem == UnitSystem.METRIC) "SPEED • KM/H" else "SPEED • MPH"
            Text(
                text = topLabelText,
                color = Color(0xFFA3A3A3),
                fontSize = 14.sp,
                fontFamily = getRobotoFlexFont(width = 92f, weight = 700),
                letterSpacing = 0.6.sp,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }

        // Colossal Adaptive Speed Value with Milestone Bounce in Barlow Condensed Bold Italic
        Row(
            modifier = Modifier.graphicsLayer {
                scaleX = milestoneBounceScale.value
                scaleY = milestoneBounceScale.value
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
                    fontSize = fontSize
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
                    fontSize = fontSize
                )
            }

            // Units digit (always visible)
            AnimatedDigit(
                digit = unitsDigit,
                fontSize = fontSize
            )

            // Static decimal separator
            Text(
                text = ".",
                color = Color.White,
                fontSize = fontSize,
                fontFamily = BarlowCondensedSpeedFontFamily,
                lineHeight = fontSize,
                maxLines = 1
            )

            // Tenths digit (always visible)
            AnimatedDigit(
                digit = decimalDigit,
                fontSize = fontSize
            )
        }

        if (!compactMode) {
            // Wide letter-spaced unit
            Text(
                text = unitText.uppercase(),
                color = Color(0xFFA3A3A3),
                fontSize = 15.sp,
                fontFamily = getRobotoFlexFont(width = 110f, weight = 600),
                letterSpacing = 2.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun AnimatedDigit(
    digit: Char,
    fontSize: TextUnit,
    color: Color = Color.White,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = digit,
        transitionSpec = {
            val isIncreasing = targetState > initialState
            if (isIncreasing) {
                (slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    initialOffsetY = { it / 2 }
                ) + fadeIn() + scaleIn(
                    initialScale = 0.72f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                )).togetherWith(
                    slideOutVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        targetOffsetY = { -it / 2 }
                    ) + fadeOut() + scaleOut(targetScale = 0.82f)
                ) using SizeTransform(clip = false)
            } else {
                (slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    initialOffsetY = { -it / 2 }
                ) + fadeIn() + scaleIn(
                    initialScale = 0.72f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                )).togetherWith(
                    slideOutVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        targetOffsetY = { it / 2 }
                    ) + fadeOut() + scaleOut(targetScale = 0.82f)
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
            fontFamily = BarlowCondensedSpeedFontFamily,
            lineHeight = fontSize,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 3.dp)
        )
    }
}

