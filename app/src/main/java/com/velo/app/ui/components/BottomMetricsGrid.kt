@file:Suppress("LongParameterList", "MagicNumber", "LongMethod", "FunctionNaming")

package com.velo.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import com.velo.app.model.kmhToDisplaySpeed
import com.velo.app.model.metersToDisplayDistance
import com.velo.app.model.metersToDisplayElevation
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.data.gpx.RouteNavigationEngine
import com.velo.app.model.MetricType
import com.velo.app.model.RideTelemetry
import com.velo.app.model.UnitSystem
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.RouteNavigationState
import com.velo.app.ui.theme.getRobotoFlexFont
import java.util.Locale

@Composable
fun BottomMetricsGrid(
    telemetry: RideTelemetry,
    unitSystem: UnitSystem,
    tiles: List<MetricType>,
    onTileLongClick: (slotIndex: Int) -> Unit = {},
    modifier: Modifier = Modifier,
    activeRoute: GpxRoute? = null,
    navigationState: RouteNavigationState? = null,
    expandVertically: Boolean = false
) {
    val effectiveTiles = remember(tiles) {
        if (tiles.size >= 6) tiles else listOf(
            MetricType.DISTANCE,
            MetricType.ELAPSED_TIME,
            MetricType.CADENCE,
            MetricType.POWER,
            MetricType.HEART_RATE,
            MetricType.MAX_SPEED
        )
    }

    val effectiveTopRowState = remember(
        navigationState,
        activeRoute,
        telemetry.distanceMeters,
        telemetry.timeInCurrentHrZoneSeconds
    ) {
        navigationState?.topRowState ?: activeRoute?.let { route ->
            RouteNavigationEngine().computeTopRowState(
                route = route,
                matchedDistanceMeters = 0.0,
                matchedPointIndex = 0,
                cumulativeRideDistanceMeters = telemetry.distanceMeters,
                timeInHrZoneSeconds = telemetry.timeInCurrentHrZoneSeconds
            )
        }
    }

    val arrangement = if (expandVertically) Arrangement.spacedBy(16.dp) else Arrangement.spacedBy(10.dp)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = arrangement
    ) {
        if (effectiveTopRowState != null) {
            // ROW 1: Context-aware dynamic navigation route row (Approach / Climb / Time-in-zone)
            DynamicRouteTopRow(
                topRowState = effectiveTopRowState,
                distanceDoneMeters = telemetry.distanceMeters,
                unitSystem = unitSystem,
                modifier = Modifier.fillMaxWidth()
            )

            // ROW 2: Slots 2 & 3 (Customizable by user)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ConfigurableMetricSlot(
                    slotIndex = 2,
                    metricType = effectiveTiles[2],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(2) },
                    modifier = Modifier.weight(1f)
                )
                ConfigurableMetricSlot(
                    slotIndex = 3,
                    metricType = effectiveTiles[3],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(3) },
                    modifier = Modifier.weight(1f)
                )
            }

            // ROW 3: Slots 4 & 5 (Customizable by user)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ConfigurableMetricSlot(
                    slotIndex = 4,
                    metricType = effectiveTiles[4],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(4) },
                    modifier = Modifier.weight(1f)
                )
                ConfigurableMetricSlot(
                    slotIndex = 5,
                    metricType = effectiveTiles[5],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(5) },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            // Standard Full 3x2 Grid (No Navigation)
            // ROW 1: Slots 0 & 1
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ConfigurableMetricSlot(
                    slotIndex = 0,
                    metricType = effectiveTiles[0],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(0) },
                    modifier = Modifier.weight(1f)
                )
                ConfigurableMetricSlot(
                    slotIndex = 1,
                    metricType = effectiveTiles[1],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(1) },
                    modifier = Modifier.weight(1f)
                )
            }

            // ROW 2: Slots 2 & 3
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ConfigurableMetricSlot(
                    slotIndex = 2,
                    metricType = effectiveTiles[2],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(2) },
                    modifier = Modifier.weight(1f)
                )
                ConfigurableMetricSlot(
                    slotIndex = 3,
                    metricType = effectiveTiles[3],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(3) },
                    modifier = Modifier.weight(1f)
                )
            }

            // ROW 3: Slots 4 & 5
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ConfigurableMetricSlot(
                    slotIndex = 4,
                    metricType = effectiveTiles[4],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(4) },
                    modifier = Modifier.weight(1f)
                )
                ConfigurableMetricSlot(
                    slotIndex = 5,
                    metricType = effectiveTiles[5],
                    telemetry = telemetry,
                    unitSystem = unitSystem,
                    onLongClick = { onTileLongClick(5) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConfigurableMetricSlot(
    slotIndex: Int,
    metricType: MetricType,
    telemetry: RideTelemetry,
    unitSystem: UnitSystem,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1.0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "slotPressScale"
    )
    val tapPopScale = remember { Animatable(1f) }

    fun triggerPop() {
        scope.launch {
            tapPopScale.animateTo(
                targetValue = 1.04f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
            )
            tapPopScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    val (formattedValue, unit) = formatMetric(metricType, telemetry, unitSystem)

    Column(
        modifier = modifier
            .graphicsLayer {
                val combinedScale = pressScale * tapPopScale.value
                scaleX = combinedScale
                scaleY = combinedScale
            }
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    triggerPop()
                    onLongClick()
                },
                onClick = {}
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = getMetricIcon(metricType),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = metricType.title.uppercase(Locale.US),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                fontFamily = getRobotoFlexFont(width = 90f, weight = 600),
                letterSpacing = 0.6.sp
            )
        }

        Row(
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = formattedValue,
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

private fun formatMetric(
    metricType: MetricType,
    telemetry: RideTelemetry,
    unitSystem: UnitSystem
): Pair<String, String> {
    val isMetric = unitSystem == UnitSystem.METRIC
    return when (metricType) {
        MetricType.SPEED -> {
            val speed = kmhToDisplaySpeed(telemetry.speedKmh, unitSystem)
            val formatted = String.format(Locale.US, "%.1f", speed)
            val unit = if (isMetric) "km/h" else "mph"
            Pair(formatted, unit)
        }
        MetricType.CADENCE -> {
            val formatted = if (telemetry.cadenceRpm > 0) telemetry.cadenceRpm.toString() else "--"
            Pair(formatted, "rpm")
        }
        MetricType.HEART_RATE -> {
            if (!telemetry.isHeartRateConnected) {
                Pair("--", "")
            } else {
                val formatted = if (telemetry.heartRateBpm > 0) telemetry.heartRateBpm.toString() else "--"
                Pair(formatted, "bpm")
            }
        }
        MetricType.POWER -> {
            val formatted = if (telemetry.powerWatts > 0) telemetry.powerWatts.toString() else "--"
            Pair(formatted, "W")
        }
        MetricType.DISTANCE -> {
            val dist = metersToDisplayDistance(telemetry.distanceMeters, unitSystem)
            val formatted = String.format(Locale.US, "%.1f", dist)
            val unit = if (isMetric) "km" else "mi"
            Pair(formatted, unit)
        }
        MetricType.ELAPSED_TIME -> {
            val hours = telemetry.elapsedTimeSeconds / 3600
            val minutes = (telemetry.elapsedTimeSeconds % 3600) / 60
            val seconds = telemetry.elapsedTimeSeconds % 60
            val formatted = if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
            Pair(formatted, "")
        }
        MetricType.AVG_SPEED -> {
            val avg = kmhToDisplaySpeed(telemetry.avgSpeedKmh, unitSystem)
            val formatted = String.format(Locale.US, "%.1f", avg)
            Pair(formatted, "avg")
        }
        MetricType.MAX_SPEED -> {
            val max = kmhToDisplaySpeed(telemetry.maxSpeedKmh, unitSystem)
            val formatted = String.format(Locale.US, "%.1f", max)
            Pair(formatted, "max")
        }
        MetricType.AVG_POWER -> {
            val formatted = if (telemetry.avgPowerWatts > 0) telemetry.avgPowerWatts.toString() else "--"
            Pair(formatted, "avg W")
        }
        MetricType.MAX_POWER -> {
            val formatted = if (telemetry.maxPowerWatts > 0) telemetry.maxPowerWatts.toString() else "--"
            Pair(formatted, "max W")
        }
        MetricType.ELEVATION -> {
            val ele = metersToDisplayElevation(telemetry.elevationGainMeters, unitSystem).toInt()
            val formatted = "+$ele"
            val unit = if (isMetric) "m" else "ft"
            Pair(formatted, unit)
        }
    }
}
