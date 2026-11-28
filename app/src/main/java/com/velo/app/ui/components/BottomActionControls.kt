@file:Suppress(
    "LongParameterList",
    "MagicNumber",
    "LongMethod",
    "FunctionNaming"
)

package com.velo.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.RideStatus
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic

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
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val onSecondaryContainer = MaterialTheme.colorScheme.onSecondaryContainer
    val errorContainer = MaterialTheme.colorScheme.errorContainer
    val onErrorContainer = MaterialTheme.colorScheme.onErrorContainer
    val view = LocalView.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = rideStatus,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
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
                        // Left Route Pill: morphs between Load GPX (#1E2125) and Remove (#3A1D1D)
                        AnimatedContent(
                            targetState = hasActiveRoute,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "RoutePillAnimation"
                        ) { isRouteActive ->
                            if (!isRouteActive) {
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1E2125))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(color = MaterialTheme.colorScheme.primary),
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
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Load GPX",
                                            color = Color(0xFFE2E2E6),
                                            fontSize = 15.sp,
                                            fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF3A1D1D))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(color = Color(0xFFFFDAD6)),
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
                                            tint = Color(0xFFFFDAD6),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Remove",
                                            color = Color(0xFFFFDAD6),
                                            fontSize = 15.sp,
                                            fontFamily = getRobotoFlexFont(width = 95f, weight = 700)
                                        )
                                    }
                                }
                            }
                        }

                        // Right Start Ride Button (weight 1f)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF272A30))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = Color.White),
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
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "START RIDE",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontFamily = getRobotoFlexFont(width = 95f, weight = 800),
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                    }
                }

                RideStatus.RECORDING -> {
                    // Compact Centered Pause Pill (height = 42.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E2125))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = Color(0xFFE2E2E6)),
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
                                    tint = Color(0xFFA3A3A3),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "PAUSE",
                                    color = Color(0xFFE2E2E6),
                                    fontSize = 14.sp,
                                    fontFamily = getRobotoFlexFont(width = 100f, weight = 800),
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
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(errorContainer)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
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

                        // Resume Button
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(secondaryContainer)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = onSecondaryContainer),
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
                                    tint = onSecondaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Resume",
                                    color = onSecondaryContainer,
                                    fontSize = 16.sp,
                                    fontFamily = getRobotoFlexFont(width = 100f, weight = 700)
                                )
                            }
                        }
                    }
                }

                RideStatus.FINISHED -> {
                    // Finished Ride: Reset / New Ride Button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(CircleShape)
                            .background(primaryContainer)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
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
