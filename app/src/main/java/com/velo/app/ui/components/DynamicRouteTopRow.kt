@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming", "MatchingDeclarationName")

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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

internal enum class DynamicTopRowMode {
    APPROACH_HILL,
    IN_CLIMB,
    NO_HILLS_AHEAD
}

internal fun DynamicTopRowState.toMode(): DynamicTopRowMode = when (this) {
    is DynamicTopRowState.ApproachHill -> DynamicTopRowMode.APPROACH_HILL
    is DynamicTopRowState.InClimb -> DynamicTopRowMode.IN_CLIMB
    is DynamicTopRowState.NoHillsAhead -> DynamicTopRowMode.NO_HILLS_AHEAD
}

private class TopRowStateCache {
    var approachHill: DynamicTopRowState.ApproachHill? = null
    var inClimb: DynamicTopRowState.InClimb? = null
    var noHillsAhead: DynamicTopRowState.NoHillsAhead? = null
}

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

    val stateCache = remember { TopRowStateCache() }
    when (topRowState) {
        is DynamicTopRowState.ApproachHill -> stateCache.approachHill = topRowState
        is DynamicTopRowState.InClimb -> stateCache.inClimb = topRowState
        is DynamicTopRowState.NoHillsAhead -> stateCache.noHillsAhead = topRowState
    }

    val latestTopRowState by rememberUpdatedState(topRowState)
    val latestDoneDistFormatted by rememberUpdatedState(doneDistFormatted)
    val latestDistUnit by rememberUpdatedState(distUnit)
    val latestIsMetric by rememberUpdatedState(isMetric)
    val latestUnitSystem by rememberUpdatedState(unitSystem)

    AnimatedContent(
        targetState = topRowState.toMode(),
        transitionSpec = {
            (slideInVertically { it / 2 } + fadeIn()) togetherWith
                (slideOutVertically { -it / 2 } + fadeOut())
        },
        label = "DynamicRouteTopRowTransition",
        modifier = modifier.fillMaxWidth()
    ) { mode ->
        when (mode) {
            DynamicTopRowMode.APPROACH_HILL -> {
                val state = (latestTopRowState as? DynamicTopRowState.ApproachHill)
                    ?: stateCache.approachHill
                if (state != null) {
                    ApproachHillTopRow(
                        state = state,
                        doneDistFormatted = latestDoneDistFormatted,
                        distUnit = latestDistUnit,
                        isMetric = latestIsMetric,
                        unitSystem = latestUnitSystem
                    )
                }
            }

            DynamicTopRowMode.IN_CLIMB -> {
                val state = (latestTopRowState as? DynamicTopRowState.InClimb)
                    ?: stateCache.inClimb
                if (state != null) {
                    InClimbTopRow(
                        state = state,
                        distUnit = latestDistUnit,
                        unitSystem = latestUnitSystem
                    )
                }
            }

            DynamicTopRowMode.NO_HILLS_AHEAD -> {
                val state = (latestTopRowState as? DynamicTopRowState.NoHillsAhead)
                    ?: stateCache.noHillsAhead
                if (state != null) {
                    NoHillsAheadTopRow(
                        state = state,
                        doneDistFormatted = latestDoneDistFormatted,
                        distUnit = latestDistUnit
                    )
                }
            }
        }
    }
}

@Composable
private fun ApproachHillTopRow(
    state: DynamicTopRowState.ApproachHill,
    doneDistFormatted: String,
    distUnit: String,
    isMetric: Boolean,
    unitSystem: UnitSystem
) {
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

@Composable
private fun InClimbTopRow(
    state: DynamicTopRowState.InClimb,
    distUnit: String,
    unitSystem: UnitSystem
) {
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
    val distFraction = state.distanceProgressFraction.coerceIn(0f, 1f)
    val heightFraction = state.heightProgressFraction.coerceIn(0f, 1f)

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
                color = Color(0xFFA3A3A3),
                fontSize = 14.sp,
                fontFamily = getRobotoFlexFont(width = 88f, weight = 600),
                letterSpacing = 0.6.sp
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$compKm / $totKm",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontFamily = getRobotoFlexFont(width = 65f, weight = 700),
                    lineHeight = 38.sp
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = distUnit,
                    color = Color(0xFFA3A3A3),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            // Horizontal white progress bar over #1E2125 track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E2125))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(distFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Color.White)
                )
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
                color = Color(0xFFA3A3A3),
                fontSize = 14.sp,
                fontFamily = getRobotoFlexFont(width = 88f, weight = 600),
                letterSpacing = 0.6.sp
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                // Vertical white height bar
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF1E2125))
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(heightFraction)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.White)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "$gradeText%",
                    color = Color.White,
                    fontSize = 42.sp,
                    fontFamily = getRobotoFlexFont(width = 65f, weight = 700),
                    lineHeight = 42.sp
                )
            }
        }
    }
}

@Composable
private fun NoHillsAheadTopRow(
    state: DynamicTopRowState.NoHillsAhead,
    doneDistFormatted: String,
    distUnit: String
) {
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
