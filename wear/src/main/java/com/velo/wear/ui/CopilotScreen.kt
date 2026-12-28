@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package com.velo.wear.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.velo.shared.WearHeartRateZone
import com.velo.shared.WearTelemetry
import com.velo.wear.data.WatchRideStatus
import com.velo.wear.theme.HrInactiveArc
import com.velo.wear.theme.HrZone1Warmup
import com.velo.wear.theme.HrZone2Aerobic
import com.velo.wear.theme.HrZone3Cardio
import com.velo.wear.theme.HrZone4Peak
import com.velo.wear.theme.OledBlack
import com.velo.wear.theme.OnSurfaceVariant
import com.velo.wear.theme.TimeWhite
import com.velo.wear.theme.VeloWearTheme

private val HrZoneOrder = listOf(
    WearHeartRateZone.WARMUP to HrZone1Warmup,
    WearHeartRateZone.AEROBIC to HrZone2Aerobic,
    WearHeartRateZone.CARDIO to HrZone3Cardio,
    WearHeartRateZone.PEAK to HrZone4Peak
)

private const val ARC_START_ANGLE = 216f
private const val ARC_TOTAL_SWEEP = 108f
private const val ARC_GAP_DEGREES = 6f
private const val ARC_SEGMENT_COUNT = 4
private const val ARC_SEGMENT_SWEEP =
    (ARC_TOTAL_SWEEP - ARC_GAP_DEGREES * (ARC_SEGMENT_COUNT - 1)) / ARC_SEGMENT_COUNT

@Composable
fun CopilotScreen(
    status: WatchRideStatus,
    telemetry: WearTelemetry = WearTelemetry(),
    localHeartRateBpm: Int = 0,
    modifier: Modifier = Modifier
) {
    val effectiveHr = if (localHeartRateBpm > 0) localHeartRateBpm else telemetry.heartRateBpm
    val activeZone = WearHeartRateZone.fromBpm(effectiveHr)
    val targetHrColor = activeZone?.let { zone ->
        HrZoneOrder.firstOrNull { it.first == zone }?.second
    } ?: OnSurfaceVariant

    val animatedHrColor by animateColorAsState(
        targetValue = targetHrColor,
        animationSpec = tween(durationMillis = 250),
        label = "WearHrZoneColor"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
    ) {
        HeartRateZoneArc(
            activeZone = activeZone,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 24.dp, bottom = 12.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Heart Rate Readout anchored beneath the 4-bar arc
            HeartRateHeader(
                heartRateBpm = effectiveHr,
                accentColor = animatedHrColor
            )

            // Hero Metric 1: Current Speed
            SpeedHeroMetric(
                speedKmh = telemetry.speedKmh,
                isImperial = telemetry.isImperial
            )

            // Metrics 2 & 3: Distance & Total Run Time (unboxed 2-column row)
            SecondaryMetricsRow(
                distanceMeters = telemetry.distanceMeters,
                elapsedTimeSeconds = telemetry.elapsedTimeSeconds,
                isImperial = telemetry.isImperial
            )

            // Bottom Connection / Ride Status Beacon
            StatusBeacon(status = status)
        }
    }
}

@Composable
private fun HeartRateZoneArc(
    activeZone: WearHeartRateZone?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val inset = 8.dp.toPx()
        val diameter = (size.minDimension - inset * 2f).coerceAtLeast(0f)
        val topLeft = Offset(
            x = (size.width - diameter) / 2f,
            y = (size.height - diameter) / 2f
        )
        val arcSize = Size(diameter, diameter)
        val inactiveStroke = 5.5.dp.toPx()
        val activeStroke = 7.dp.toPx()

        HrZoneOrder.forEachIndexed { index, (zone, zoneColor) ->
            val startAngle = ARC_START_ANGLE + index * (ARC_SEGMENT_SWEEP + ARC_GAP_DEGREES)
            val isActive = zone == activeZone
            drawArc(
                color = if (isActive) zoneColor else HrInactiveArc,
                startAngle = startAngle,
                sweepAngle = ARC_SEGMENT_SWEEP,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(
                    width = if (isActive) activeStroke else inactiveStroke,
                    cap = StrokeCap.Round
                )
            )
        }
    }
}

@Composable
private fun HeartRateHeader(
    heartRateBpm: Int,
    accentColor: Color
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = "♥",
            color = accentColor,
            fontSize = 14.sp,
            fontFamily = FontFamily.Default,
            modifier = Modifier.padding(bottom = 3.dp, end = 4.dp)
        )
        Text(
            text = WearTelemetryFormatter.formatHeartRate(heartRateBpm),
            color = accentColor,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 26.sp,
                fontFeatureSettings = "tnum"
            )
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = "bpm",
            color = accentColor,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Default,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            modifier = Modifier.padding(bottom = 3.dp)
        )
    }
}

@Composable
private fun SpeedHeroMetric(
    speedKmh: Float,
    isImperial: Boolean
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = WearTelemetryFormatter.formatSpeed(speedKmh, isImperial),
            color = TimeWhite,
            style = MaterialTheme.typography.displayLarge.copy(
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Bold,
                fontSize = 46.sp,
                lineHeight = 46.sp,
                letterSpacing = (-1).sp,
                fontFeatureSettings = "tnum"
            )
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = WearTelemetryFormatter.speedUnit(isImperial).uppercase(),
            color = OnSurfaceVariant,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Default,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.8.sp
            )
        )
    }
}

@Composable
private fun SecondaryMetricsRow(
    distanceMeters: Double,
    elapsedTimeSeconds: Long,
    isImperial: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top
    ) {
        SecondaryMetricItem(
            value = WearTelemetryFormatter.formatDistance(distanceMeters, isImperial),
            unit = WearTelemetryFormatter.distanceUnit(isImperial),
            label = "DIST"
        )
        SecondaryMetricItem(
            value = WearTelemetryFormatter.formatElapsedTime(elapsedTimeSeconds),
            unit = null,
            label = "TIME"
        )
    }
}

@Composable
private fun SecondaryMetricItem(
    value: String,
    unit: String?,
    label: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                color = TimeWhite,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 20.sp,
                    fontFeatureSettings = "tnum"
                )
            )
            if (unit != null) {
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = unit,
                    color = OnSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Default,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    modifier = Modifier.padding(bottom = 1.dp)
                )
            }
        }
        Text(
            text = label,
            color = OnSurfaceVariant,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Default,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp
            )
        )
    }
}

@Composable
private fun StatusBeacon(status: WatchRideStatus) {
    val label = when (status) {
        WatchRideStatus.CONNECTED -> null
        WatchRideStatus.PAUSED -> "PAUSED"
        WatchRideStatus.NOT_CONNECTED -> "NO PHONE"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color = status.dotColor, shape = CircleShape)
        )
        if (label != null) {
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = OnSurfaceVariant,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Default,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp
                )
            )
        }
    }
}

@Preview(name = "Copilot Connected", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun CopilotConnectedPreview() {
    VeloWearTheme {
        CopilotScreen(
            status = WatchRideStatus.CONNECTED,
            telemetry = WearTelemetry(
                speedKmh = 32.4f,
                distanceMeters = 24_800.0,
                elapsedTimeSeconds = 4_365L,
                heartRateBpm = 148
            )
        )
    }
}

@Preview(name = "Copilot Paused", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun CopilotPausedPreview() {
    VeloWearTheme {
        CopilotScreen(
            status = WatchRideStatus.PAUSED,
            telemetry = WearTelemetry(
                speedKmh = 0.0f,
                distanceMeters = 18_200.0,
                elapsedTimeSeconds = 2_610L,
                heartRateBpm = 122
            )
        )
    }
}

@Preview(name = "Copilot Disconnected", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun CopilotDisconnectedPreview() {
    VeloWearTheme {
        CopilotScreen(status = WatchRideStatus.NOT_CONNECTED)
    }
}

@Preview(name = "Copilot Peak HR", showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun CopilotPeakHrPreview() {
    VeloWearTheme {
        CopilotScreen(
            status = WatchRideStatus.CONNECTED,
            telemetry = WearTelemetry(
                speedKmh = 44.8f,
                distanceMeters = 36_400.0,
                elapsedTimeSeconds = 5_100L,
                heartRateBpm = 178
            )
        )
    }
}
