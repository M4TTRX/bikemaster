@file:Suppress(
    "LongParameterList",
    "MagicNumber",
    "LongMethod",
    "FunctionNaming"
)

package com.velo.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.RideStatus
import com.velo.app.ui.theme.DarkOnPauseContainer
import com.velo.app.ui.theme.DarkPauseContainer
import com.velo.app.ui.theme.LightOnPauseContainer
import com.velo.app.ui.theme.LightPauseContainer
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.VeloMotionSpecs
import com.velo.app.ui.util.performAppClickHaptic
import com.velo.app.ui.util.springPressScale

@Composable
fun BottomActionControls(
    rideStatus: RideStatus,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onFinishClick: () -> Unit,
    modifier: Modifier = Modifier,
    hasActiveRoute: Boolean = false,
    onLoadRouteClick: () -> Unit = {},
    onRemoveRouteClick: () -> Unit = {},
    onResetClick: () -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
    val onSurface = MaterialTheme.colorScheme.onSurface
    val routeIconTint = MaterialTheme.colorScheme.secondary
    val errorContainer = MaterialTheme.colorScheme.errorContainer
    val onErrorContainer = MaterialTheme.colorScheme.onErrorContainer
    val pauseContainer = if (isDark) DarkPauseContainer else LightPauseContainer
    val onPauseContainer = if (isDark) DarkOnPauseContainer else LightOnPauseContainer
    val view = LocalView.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = VeloMotionSpecs.layoutSpring()),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = rideStatus,
            transitionSpec = {
                (fadeIn(tween(170)) + scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 440f)
                )).togetherWith(
                    fadeOut(tween(110)) + scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(110)
                    )
                ) using SizeTransform(clip = false)
            },
            label = "BottomActionControlsState"
        ) { status ->
            when (status) {
                RideStatus.IDLE -> {
                    // Split Action Controls: [Load GPX / Remove Route] + [Start Ride]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Route Pill: morphs between Load GPX (surfaceContainer) and Remove (errorContainer)
                        AnimatedContent(
                            targetState = hasActiveRoute,
                            transitionSpec = {
                                (fadeIn(tween(170)) + scaleIn(
                                    initialScale = 0.90f,
                                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 440f)
                                )).togetherWith(
                                    fadeOut(tween(110)) + scaleOut(
                                        targetScale = 0.92f,
                                        animationSpec = tween(110)
                                    )
                                ) using SizeTransform(clip = false)
                            },
                            label = "RoutePillAnimation"
                        ) { isRouteActive ->
                            if (!isRouteActive) {
                                val loadInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .springPressScale(loadInteraction)
                                        .clip(CircleShape)
                                        .background(surfaceContainer)
                                        .clickable(
                                            interactionSource = loadInteraction,
                                            indication = ripple(color = primary),
                                            onClick = {
                                                view.performAppClickHaptic()
                                                onLoadRouteClick()
                                            }
                                        )
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Map,
                                            contentDescription = "Load GPX",
                                            tint = routeIconTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Load GPX",
                                            color = onSurface,
                                            fontSize = 15.sp,
                                            fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
                                        )
                                    }
                                }
                            } else {
                                val removeInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .springPressScale(removeInteraction)
                                        .clip(CircleShape)
                                        .background(errorContainer)
                                        .clickable(
                                            interactionSource = removeInteraction,
                                            indication = ripple(color = onErrorContainer),
                                            onClick = {
                                                view.performAppClickHaptic()
                                                onRemoveRouteClick()
                                            }
                                        )
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove Route",
                                            tint = onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Remove",
                                            color = onErrorContainer,
                                            fontSize = 15.sp,
                                            fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
                                        )
                                    }
                                }
                            }
                        }

                        // Right Start Ride Button (solid primary CTA, zero gradient)
                        val startInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .springPressScale(startInteraction)
                                .clip(CircleShape)
                                .background(primary)
                                .clickable(
                                    interactionSource = startInteraction,
                                    indication = ripple(color = onPrimary),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onStartClick()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Start Ride",
                                    tint = onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "START RIDE",
                                    color = onPrimary,
                                    fontSize = 16.sp,
                                    fontFamily = getRobotoFlexFont(width = 95f, weight = 800),
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                    }
                }

                RideStatus.RECORDING -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // Extra soft, low-distraction Pause pill while riding
                        val pauseInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .springPressScale(pauseInteraction)
                                .clip(CircleShape)
                                .background(pauseContainer)
                                .clickable(
                                    interactionSource = pauseInteraction,
                                    indication = ripple(color = onPauseContainer),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onPauseClick()
                                    }
                                )
                                .padding(horizontal = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Pause,
                                    contentDescription = "Pause Ride",
                                    tint = onPauseContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "PAUSE",
                                    color = onPauseContainer,
                                    fontSize = 14.sp,
                                    fontFamily = getRobotoFlexFont(width = 100f, weight = 600),
                                    letterSpacing = 1.6.sp
                                )
                            }
                        }
                    }
                }

                RideStatus.PAUSED -> {
                    // Paused Ride: Finish + Resume
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Finish Button
                        val finishInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .springPressScale(finishInteraction)
                                .clip(CircleShape)
                                .background(errorContainer)
                                .clickable(
                                    interactionSource = finishInteraction,
                                    indication = ripple(color = onErrorContainer),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onFinishClick()
                                    }
                                )
                                .padding(horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = "Finish Ride",
                                    tint = onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Finish",
                                    color = onErrorContainer,
                                    fontSize = 15.sp,
                                    fontFamily = getRobotoFlexFont(width = 100f, weight = 800)
                                )
                            }
                        }

                        // Resume Button (solid primary CTA)
                        val resumeInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .springPressScale(resumeInteraction)
                                .clip(CircleShape)
                                .background(primary)
                                .clickable(
                                    interactionSource = resumeInteraction,
                                    indication = ripple(color = onPrimary),
                                    onClick = {
                                        view.performAppClickHaptic()
                                        onResumeClick()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Resume Ride",
                                    tint = onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Resume",
                                    color = onPrimary,
                                    fontSize = 16.sp,
                                    fontFamily = getRobotoFlexFont(width = 100f, weight = 700)
                                )
                            }
                        }
                    }
                }

                RideStatus.FINISHED -> {
                    // Finished Ride: Reset / New Ride Button
                    val resetInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .springPressScale(resetInteraction)
                            .clip(CircleShape)
                            .background(primaryContainer)
                            .clickable(
                                interactionSource = resetInteraction,
                                indication = ripple(color = onPrimaryContainer),
                                onClick = {
                                    view.performAppClickHaptic()
                                    onResetClick()
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "New Ride",
                                tint = onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "New Ride",
                                color = onPrimaryContainer,
                                fontSize = 16.sp,
                                fontFamily = getRobotoFlexFont(width = 100f, weight = 800)
                            )
                        }
                    }
                }
            }
        }
    }
}
