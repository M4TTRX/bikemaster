@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming")

package com.velo.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.UnitSystem
import com.velo.app.model.gpx.DynamicTopRowState
import com.velo.app.model.metersToDisplayDistance
import com.velo.app.ui.theme.YuzuStatGradDarkHigh
import com.velo.app.ui.theme.YuzuStatGradDarkLow
import com.velo.app.ui.theme.YuzuStatGradLightHigh
import com.velo.app.ui.theme.YuzuStatGradLightLow
import com.velo.app.ui.theme.YuzuStatGradLightMid
import com.velo.app.ui.theme.getRobotoFlexFont
import java.util.Locale

@Composable
fun DynamicRouteTopRow(
    topRowState: DynamicTopRowState,
    distanceDoneMeters: Double,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier
) {
    val isMetric = unitSystem == UnitSystem.METRIC
    val distUnit = if (isMetric) "km" else "mi"
    val doneDistVal = metersToDisplayDistance(distanceDoneMeters, unitSystem)
    val doneDistFormatted = String.format(Locale.US, "%.1f", doneDistVal)

    AnimatedContent(
        targetState = topRowState,
        transitionSpec = {
            (slideInVertically { it / 2 } + fadeIn()) togetherWith
                (slideOutVertically { -it / 2 } + fadeOut())
        },
        label = "DynamicRouteTopRowTransition",
        modifier = modifier.fillMaxWidth()
    ) { state ->
        when (state) {
            is DynamicTopRowState.ApproachHill -> {
                // Approach state: Left = DISTANCE DONE, Right = NEXT HILL
                val nextHillMeters = state.nextHillDistanceAwayMeters
                val (nextVal, nextUnit) = if (nextHillMeters < 1000.0 && isMetric) {
                    Pair(nextHillMeters.toInt().toString(), "m")
                } else {
                    val formattedDist = String.format(
                        Locale.US,
                        "%.1f",
                        metersToDisplayDistance(nextHillMeters, unitSystem)
                    )
                    Pair(formattedDist, distUnit)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    MetricSlotView(
                        label = "DISTANCE DONE",
                        value = doneDistFormatted,
                        unit = distUnit,
                        modifier = Modifier.weight(1f)
                    )
                    MetricSlotView(
                        label = "NEXT HILL",
                        value = nextVal,
                        unit = nextUnit,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            is DynamicTopRowState.InClimb -> {
                // In-Climb state: Left = HILL DISTANCE (with horizontal bar), Right = GRADE (with vertical bar)
                val compKm = String.format(
                    Locale.US,
                    "%.1f",
                    metersToDisplayDistance(state.hillDistanceDoneMeters, unitSystem)
                )
                val totKm = String.format(
                    Locale.US,
                    "%.1f",
                    metersToDisplayDistance(state.hillLengthMeters, unitSystem)
                )
                val gradeText = String.format(Locale.US, "%.1f", state.currentGradePercent)
                val animatedDistFraction by animateFloatAsState(
                    targetValue = state.distanceProgressFraction.coerceIn(0f, 1f),
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 280f),
                    label = "HillDistFraction"
                )
                val animatedHeightFraction by animateFloatAsState(
                    targetValue = state.heightProgressFraction.coerceIn(0f, 1f),
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 280f),
                    label = "HillHeightFraction"
                )
                val sheenTransition = rememberInfiniteTransition(label = "ClimbBarSheen")
                val sheenPhase by sheenTransition.animateFloat(
                    initialValue = -0.35f,
                    targetValue = 1.35f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 2400, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "ClimbSheenPhase"
                )
                val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val statGradientStops = if (isDark) {
                    listOf(YuzuStatGradDarkLow, YuzuStatGradDarkHigh)
                } else {
                    listOf(YuzuStatGradLightLow, YuzuStatGradLightMid, YuzuStatGradLightHigh)
                }
                val horizontalStatBrush = Brush.horizontalGradient(statGradientStops)
                val verticalStatBrush = Brush.verticalGradient(statGradientStops.reversed())
                val sheenColor = Color.White.copy(alpha = 0.28f)
                val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                val valueColor = MaterialTheme.colorScheme.onBackground

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    // Left Column: Hill Distance + Horizontal Progress Bar
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "HILL DISTANCE",
                            color = labelColor,
                            fontSize = 14.sp,
                            fontFamily = getRobotoFlexFont(width = 88f, weight = 600),
                            letterSpacing = 0.6.sp
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "$compKm / $totKm",
                                color = valueColor,
                                fontSize = 34.sp,
                                fontFamily = getRobotoFlexFont(width = 65f, weight = 700),
                                lineHeight = 38.sp,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontFeatureSettings = "tnum"
                                )
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = distUnit,
                                color = labelColor,
                                fontSize = 15.sp,
                                fontFamily = getRobotoFlexFont(width = 100f, weight = 500),
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        // Horizontal Yuzu gradient progress bar with subtle specular sheen
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(trackColor)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedDistFraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(horizontalStatBrush)
                            ) {
                                if (animatedDistFraction > 0.02f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(Color.Transparent, sheenColor, Color.Transparent),
                                                    start = Offset(sheenPhase * 420f - 120f, 0f),
                                                    end = Offset(sheenPhase * 420f + 40f, 0f)
                                                )
                                            )
                                    )
                                }
                            }
                        }
                    }

                    // Right Column: Vertical Progress Bar + Grade %
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp)
                    ) {
                        Text(
                            text = "GRADE",
                            color = labelColor,
                            fontSize = 14.sp,
                            fontFamily = getRobotoFlexFont(width = 88f, weight = 600),
                            letterSpacing = 0.6.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            // Vertical Yuzu gradient height bar
                            Box(
                                modifier = Modifier
                                    .width(10.dp)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(trackColor)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .fillMaxHeight(animatedHeightFraction)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(verticalStatBrush)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "$gradeText%",
                                color = valueColor,
                                fontSize = 42.sp,
                                fontFamily = getRobotoFlexFont(width = 65f, weight = 700),
                                lineHeight = 42.sp,
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }
            }

            is DynamicTopRowState.NoHillsAhead -> {
                // Flat / No Hills: Left = DISTANCE DONE, Right = TIME IN ZONE
                val mins = state.timeInHrZoneSeconds / 60
                val secs = state.timeInHrZoneSeconds % 60
                val timeInZoneText = String.format(Locale.US, "%d:%02d", mins, secs)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    MetricSlotView(
                        label = "DISTANCE DONE",
                        value = doneDistFormatted,
                        unit = distUnit,
                        modifier = Modifier.weight(1f)
                    )
                    MetricSlotView(
                        label = "TIME IN ZONE",
                        value = timeInZoneText,
                        unit = "",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricSlotView(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            fontFamily = getRobotoFlexFont(width = 88f, weight = 600),
            letterSpacing = 0.6.sp
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 44.sp,
                fontFamily = getRobotoFlexFont(width = 65f, weight = 700),
                lineHeight = 44.sp,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontFeatureSettings = "tnum"
                )
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    fontFamily = getRobotoFlexFont(width = 100f, weight = 500),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }
    }
}
