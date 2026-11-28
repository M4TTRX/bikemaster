@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming", "LongParameterList")

package com.velo.app.ui.rides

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velo.app.model.TimedSample
import com.velo.app.ui.theme.getRobotoFlexFont
import java.util.Locale

private const val MAX_RENDER_POINTS = 160

@Composable
fun RideTelemetryChartCanvas(
    samples: List<TimedSample<Float>>,
    lineColor: Color,
    unit: String,
    modifier: Modifier = Modifier,
    decimals: Int = 1
) {
    if (samples.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(120.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Not enough samples for chart",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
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

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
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
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ChartStatPill(
                label = "MIN",
                value = formatChartValue(minValue, decimals, unit)
            )
            ChartStatPill(
                label = "AVG",
                value = formatChartValue(avgValue, decimals, unit),
                accentColor = lineColor
            )
            ChartStatPill(
                label = "MAX",
                value = formatChartValue(maxValue, decimals, unit)
            )
        }
    }
}

@Composable
private fun ChartStatPill(
    label: String,
    value: String,
    accentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
            fontFamily = getRobotoFlexFont(width = 96f, weight = 700),
            letterSpacing = 0.6.sp
        )
        Text(
            text = value,
            color = accentColor,
            fontSize = 12.sp,
            style = TextStyle(
                fontFamily = getRobotoFlexFont(width = 88f, weight = 700),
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
