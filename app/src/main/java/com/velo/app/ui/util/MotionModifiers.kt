@file:Suppress("MagicNumber", "MatchingDeclarationName")

package com.velo.app.ui.util

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Shared spring presets for Bike Master's "Energetic Pro" motion language:
 * snappy response on frame 1, subtle playful overshoot, zero visual clutter.
 */
object VeloMotionSpecs {
    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = 0.68f,
        stiffness = 420f
    )

    fun <T> elasticSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.58f,
        stiffness = 380f
    )

    fun <T> layoutSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.74f,
        stiffness = 340f
    )
}

/**
 * Applies physical press-squash and elastic spring release without triggering relayouts.
 */
@Composable
fun Modifier.springPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.94f
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "SpringPressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
