@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming", "LongParameterList", "CyclomaticComplexMethod")

package com.velo.app.ui.rides

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velo.app.model.HeartRateZone
import com.velo.app.model.TimedSample
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import com.velo.app.ui.util.performAppTickHaptic
import java.util.Locale

private const val MAX_RENDER_POINTS = 160
private const val DEFAULT_CHART_HEIGHT_DP = 168

data class ChartZoneBand(
    val minValue: Float?,
    val maxValue: Float?,
    val color: Color
)

@Composable
fun RideTelemetryChartCanvas(
    samples: List<TimedSample<Float>>,
    lineColor: Color,
    unit: String,
    modifier: Modifier = Modifier,
    decimals: Int = 1,
    chartHeight: Dp = DEFAULT_CHART_HEIGHT_DP.dp,
    expandChart: Boolean = false,
    horizontalBands: List<ChartZoneBand> = emptyList()
) {
    if (samples.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(chartHeight),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Not enough samples for chart",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp
            )
        }
        return
    }

    val downsampled = remember(samples) {
        downsampleTimedSamples(samples, MAX_RENDER_POINTS)
    }

    val minValue = remember(samples) { samples.minOf { it.value } }
    val maxValue = remember(samples) { samples.maxOf { it.value } }
    val avgValue = remember(samples) { samples.map { it.value.toDouble() }.average().toFloat() }
    val valueSpan = (maxValue - minValue).coerceAtLeast(1f)

    val startTs = downsampled.first().timestampEpochMs
    val endTs = downsampled.last().timestampEpochMs
    val timeSpan = (endTs - startTs).coerceAtLeast(1L).toFloat()
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val view = LocalView.current

    var scrubIndex by remember(downsampled) { mutableStateOf<Int?>(null) }
    val scrubbedSample = scrubIndex?.let { downsampled.getOrNull(it) }

    Column(modifier = modifier.fillMaxWidth()) {
        val readoutText = if (scrubbedSample != null) {
            val elapsedSec = ((scrubbedSample.timestampEpochMs - startTs) / 1000L).coerceAtLeast(0L)
            "${formatChartValue(scrubbedSample.value, decimals, unit)} • ${formatElapsedSeconds(elapsedSec)}"
        } else {
            "Drag on chart to inspect"
        }
        Text(
            text = readoutText,
            color = if (scrubbedSample != null) lineColor else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            style = TextStyle(
                fontFamily = getRobotoFlexFont(width = 92f, weight = 650),
                fontFeatureSettings = "tnum"
            ),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        val chartBoxModifier = if (expandChart) {
            Modifier
                .fillMaxWidth()
                .weight(1f)
        } else {
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
        }

        Box(
            modifier = chartBoxModifier
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(downsampled) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val initialFraction = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val initialIdx = findClosestSampleIndex(downsampled, initialFraction)
                            scrubIndex = initialIdx
                            view.performAppTickHaptic()
                            var active = true
                            while (active) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    active = false
                                } else {
                                    change.consume()
                                    val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    val nextIdx = findClosestSampleIndex(downsampled, fraction)
                                    if (nextIdx != scrubIndex) {
                                        scrubIndex = nextIdx
                                        view.performAppTickHaptic()
                                    }
                                }
                            }
                            scrubIndex = null
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val padY = 6.dp.toPx()
                val usableH = (h - padY * 2f).coerceAtLeast(1f)

                for (fraction in listOf(0f, 0.5f, 1f)) {
                    val y = padY + usableH * fraction
                    drawLine(
                        color = guideColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                fun xFor(ts: Long): Float = (((ts - startTs).toFloat() / timeSpan) * w).coerceIn(0f, w)
                fun yFor(v: Float): Float {
                    val norm = ((v - minValue) / valueSpan).coerceIn(0f, 1f)
                    return h - padY - (norm * usableH)
                }

                horizontalBands.forEach { band ->
                    val bandLow = (band.minValue ?: minValue).coerceIn(minValue, maxValue)
                    val bandHigh = (band.maxValue ?: maxValue).coerceIn(minValue, maxValue)
                    if (bandHigh > bandLow) {
                        val topY = yFor(bandHigh)
                        val bottomY = yFor(bandLow)
                        drawRect(
                            color = band.color.copy(alpha = 0.16f),
                            topLeft = Offset(0f, topY),
                            size = Size(w, (bottomY - topY).coerceAtLeast(0f))
                        )
                        if (band.minValue != null && band.minValue > minValue && band.minValue < maxValue) {
                            val thresholdY = yFor(band.minValue)
                            drawLine(
                                color = band.color.copy(alpha = 0.55f),
                                start = Offset(0f, thresholdY),
                                end = Offset(w, thresholdY),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    }
                }

                val strokePath = Path()
                val fillPath = Path()

                downsampled.forEachIndexed { index, sample ->
                    val x = xFor(sample.timestampEpochMs)
                    val y = yFor(sample.value)
                    if (index == 0) {
                        strokePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        strokePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                val lastX = xFor(downsampled.last().timestampEpochMs)
                fillPath.lineTo(lastX, h)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            lineColor.copy(alpha = 0.34f),
                            lineColor.copy(alpha = 0.02f)
                        )
                    )
                )

                drawPath(
                    path = strokePath,
                    color = lineColor,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                if (scrubbedSample != null) {
                    val sx = xFor(scrubbedSample.timestampEpochMs)
                    val sy = yFor(scrubbedSample.value)
                    drawLine(
                        color = onSurfaceColor.copy(alpha = 0.65f),
                        start = Offset(sx, 0f),
                        end = Offset(sx, h),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    drawCircle(
                        color = onSurfaceColor,
                        radius = 5.dp.toPx(),
                        center = Offset(sx, sy)
                    )
                    drawCircle(
                        color = lineColor,
                        radius = 3.dp.toPx(),
                        center = Offset(sx, sy)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChartStatPill(
                label = "MIN",
                value = formatChartValue(minValue, decimals, unit),
                modifier = Modifier.weight(1f)
            )
            ChartStatPill(
                label = "AVG",
                value = formatChartValue(avgValue, decimals, unit),
                modifier = Modifier.weight(1f)
            )
            ChartStatPill(
                label = "MAX",
                value = formatChartValue(maxValue, decimals, unit),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

internal fun findClosestSampleIndex(samples: List<TimedSample<Float>>, fraction: Float): Int {
    if (samples.size <= 1) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    val startTs = samples.first().timestampEpochMs
    val endTs = samples.last().timestampEpochMs
    val span = (endTs - startTs).coerceAtLeast(1L)
    val targetTs = startTs + (span * clamped).toLong()
    var bestIdx = 0
    var bestDiff = Long.MAX_VALUE
    for (i in samples.indices) {
        val diff = kotlin.math.abs(samples[i].timestampEpochMs - targetTs)
        if (diff < bestDiff) {
            bestDiff = diff
            bestIdx = i
        }
    }
    return bestIdx
}

private fun formatElapsedSeconds(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@Composable
private fun ChartStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            maxLines = 1,
            softWrap = false,
            fontFamily = getRobotoFlexFont(width = 88f, weight = 700),
            letterSpacing = 0.4.sp
        )
        Text(
            text = value,
            color = accentColor,
            fontSize = 15.sp,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontFamily = getRobotoFlexFont(width = 85f, weight = 700),
                fontFeatureSettings = "tnum"
            )
        )
    }
}

private fun formatChartValue(value: Float, decimals: Int, unit: String): String {
    val num = if (decimals == 0) {
        String.format(Locale.US, "%d", value.toInt())
    } else {
        String.format(Locale.US, "%.${decimals}f", value)
    }
    return if (unit.isNotEmpty()) "$num $unit" else num
}

private fun downsampleTimedSamples(
    samples: List<TimedSample<Float>>,
    maxPoints: Int
): List<TimedSample<Float>> {
    if (samples.size <= maxPoints) return samples
    return List(maxPoints) { i ->
        val idx = ((i.toDouble() / (maxPoints - 1)) * (samples.size - 1)).toInt()
        samples[idx]
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FullScreenChartDialog(
    title: String,
    samples: List<TimedSample<Float>>,
    lineColor: Color,
    unit: String,
    decimals: Int,
    horizontalBands: List<ChartZoneBand> = emptyList(),
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 22.sp,
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 750)
                )
                FilledTonalIconButton(
                    onClick = {
                        view.performAppClickHaptic()
                        onDismiss()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close full screen chart"
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            RideTelemetryChartCanvas(
                samples = samples,
                lineColor = lineColor,
                unit = unit,
                decimals = decimals,
                expandChart = true,
                horizontalBands = horizontalBands,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

fun heartRateZoneBands(): List<ChartZoneBand> = listOf(
    ChartZoneBand(null, HeartRateZone.WARMUP_MAX_BPM.toFloat(), Color(0xFF38BDF8)),
    ChartZoneBand(
        HeartRateZone.WARMUP_MAX_BPM.toFloat(),
        HeartRateZone.AEROBIC_MAX_BPM.toFloat(),
        Color(0xFF22C55E)
    ),
    ChartZoneBand(
        HeartRateZone.AEROBIC_MAX_BPM.toFloat(),
        HeartRateZone.CARDIO_MAX_BPM.toFloat(),
        Color(0xFFF97316)
    ),
    ChartZoneBand(HeartRateZone.CARDIO_MAX_BPM.toFloat(), null, Color(0xFFEF4444))
)
