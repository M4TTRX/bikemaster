@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming", "LongParameterList", "CyclomaticComplexMethod")

package com.velo.app.ui.rides

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.velo.app.model.HeartRateZone
import com.velo.app.model.TimedSample
import com.velo.app.ui.theme.HrZone1Warmup
import com.velo.app.ui.theme.HrZone1WarmupLight
import com.velo.app.ui.theme.HrZone2Aerobic
import com.velo.app.ui.theme.HrZone2AerobicLight
import com.velo.app.ui.theme.HrZone3Cardio
import com.velo.app.ui.theme.HrZone3CardioLight
import com.velo.app.ui.theme.HrZone4Peak
import com.velo.app.ui.theme.HrZone4PeakLight
import com.velo.app.ui.theme.getRobotoFlexFont
import com.velo.app.ui.util.performAppClickHaptic
import com.velo.app.ui.util.performChartScrubHaptic
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_RENDER_POINTS = 160
private const val DEFAULT_CHART_HEIGHT_DP = 168
private const val HAPTIC_THROTTLE_MS = 28L
private const val DOUBLE_TAP_TIMEOUT_MS = 280L
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val BUTTON_ZOOM_STEP = 1.6f
private const val Y_AXIS_TICK_COUNT = 5
private const val X_AXIS_TICK_COUNT = 4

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
    seriesTitle: String = "",
    showGrid: Boolean = false,
    showLegend: Boolean = false,
    zoomEnabled: Boolean = false,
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

    val view = LocalView.current
    var viewport by remember(samples) { mutableStateOf(ChartViewport()) }
    val rideStartTs = samples.first().timestampEpochMs
    val (viewStartTs, viewEndTs) = remember(samples, viewport) {
        computeViewportTimeBounds(samples, viewport)
    }
    val visibleSamples = remember(samples, viewport) {
        sliceAndDownsampleSamples(samples, viewport, MAX_RENDER_POINTS)
    }

    val minValue = remember(visibleSamples) { visibleSamples.minOf { it.value } }
    val maxValue = remember(visibleSamples) { visibleSamples.maxOf { it.value } }
    val avgValue = remember(visibleSamples) {
        visibleSamples.map { it.value.toDouble() }.average().toFloat()
    }
    val valueSpan = (maxValue - minValue).coerceAtLeast(1f)
    val timeSpan = (viewEndTs - viewStartTs).coerceAtLeast(1L).toFloat()

    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (showGrid) 0.30f else 0.45f)
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val tooltipBgColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
    val textMeasurer = rememberTextMeasurer()
    val tooltipTextStyle = remember(onSurfaceColor) {
        TextStyle(
            color = onSurfaceColor,
            fontSize = 14.sp,
            fontFamily = getRobotoFlexFont(width = 88f, weight = 700),
            fontFeatureSettings = "tnum"
        )
    }

    var scrubIndex by remember(visibleSamples) { mutableStateOf<Int?>(null) }
    val scrubbedSample = scrubIndex?.let { visibleSamples.getOrNull(it) }

    val latestSamples by rememberUpdatedState(visibleSamples)
    val latestViewport by rememberUpdatedState(viewport)
    val latestViewStartTs by rememberUpdatedState(viewStartTs)
    val latestViewEndTs by rememberUpdatedState(viewEndTs)

    Column(modifier = modifier.fillMaxWidth()) {
        if (showLegend && seriesTitle.isNotEmpty()) {
            ChartLegendStrip(
                seriesTitle = seriesTitle,
                unit = unit,
                lineColor = lineColor,
                avgText = formatChartValue(avgValue, decimals, unit),
                peakText = formatChartValue(maxValue, decimals, unit),
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val readoutText = if (scrubbedSample != null) {
                val elapsedSec = ((scrubbedSample.timestampEpochMs - rideStartTs) / 1000L).coerceAtLeast(0L)
                "${formatChartValue(scrubbedSample.value, decimals, unit)} • ${formatElapsedSeconds(elapsedSec)}"
            } else {
                if (zoomEnabled) "Hover or drag to inspect • Pinch to zoom" else "Hover or drag chart to inspect"
            }
            Text(
                text = readoutText,
                color = if (scrubbedSample != null) lineColor else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 92f, weight = 650),
                    fontFeatureSettings = "tnum"
                ),
                modifier = Modifier.weight(1f)
            )
        }

        if (zoomEnabled) {
            ChartZoomToolbar(
                viewport = viewport,
                onZoomIn = {
                    view.performAppClickHaptic()
                    viewport = viewport.zoom(BUTTON_ZOOM_STEP)
                },
                onZoomOut = {
                    view.performAppClickHaptic()
                    viewport = viewport.zoom(1f / BUTTON_ZOOM_STEP)
                },
                onResetZoom = {
                    view.performAppClickHaptic()
                    viewport = ChartViewport()
                },
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        val chartBoxModifier = if (expandChart) {
            Modifier
                .fillMaxWidth()
                .weight(1f)
        } else {
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
        }

        Row(
            modifier = chartBoxModifier,
            verticalAlignment = Alignment.Top
        ) {
            if (showGrid) {
                val yTicks = remember(minValue, maxValue) {
                    computeYAxisTicks(minValue, maxValue, Y_AXIS_TICK_COUNT)
                }
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(
                            end = 8.dp,
                            top = 8.dp,
                            bottom = if (showGrid) 32.dp else 8.dp
                        ),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    yTicks.forEach { tick ->
                        Text(
                            text = formatChartValue(tick, decimals, ""),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            style = TextStyle(
                                fontFamily = getRobotoFlexFont(width = 82f, weight = 500),
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(zoomEnabled) {
                                var lastHapticTimeMs = 0L
                                var lastTapTimeMs = 0L
                                var lastTapX = 0f

                                awaitPointerEventScope {
                                    var wasPinching = false
                                    var pressDownTimeMs = 0L
                                    var pressDownX = 0f
                                    var maxTravelPx = 0f
                                    var prevPinchSpan = 0f
                                    var prevPinchCenterX = 0f

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val changes = event.changes
                                        val activePressed = changes.filter { it.pressed }
                                        val widthPx = size.width.coerceAtLeast(1).toFloat()

                                        when {
                                            event.type == PointerEventType.Exit -> {
                                                scrubIndex = null
                                            }
                                            activePressed.isEmpty() && event.type == PointerEventType.Move -> {
                                                val hoverChange = changes.firstOrNull()
                                                if (hoverChange != null) {
                                                    val frac = (hoverChange.position.x / widthPx).coerceIn(0f, 1f)
                                                    val nextIdx = findClosestSampleIndex(
                                                        samples = latestSamples,
                                                        fraction = frac,
                                                        viewStartTs = latestViewStartTs,
                                                        viewEndTs = latestViewEndTs
                                                    )
                                                    if (nextIdx != scrubIndex) {
                                                        scrubIndex = nextIdx
                                                        val now = hoverChange.uptimeMillis
                                                        if (now - lastHapticTimeMs >= HAPTIC_THROTTLE_MS) {
                                                            view.performChartScrubHaptic()
                                                            lastHapticTimeMs = now
                                                        }
                                                    }
                                                }
                                            }
                                            activePressed.isEmpty() -> {
                                                val released = changes.firstOrNull()
                                                val isQuickTap = zoomEnabled && !wasPinching && released != null &&
                                                    maxTravelPx < 24f
                                                if (isQuickTap &&
                                                    released.uptimeMillis - pressDownTimeMs < DOUBLE_TAP_TIMEOUT_MS
                                                ) {
                                                    val now = released.uptimeMillis
                                                    if (now - lastTapTimeMs < DOUBLE_TAP_TIMEOUT_MS &&
                                                        abs(released.position.x - lastTapX) < 64f
                                                    ) {
                                                        val focal = (released.position.x / widthPx).coerceIn(0f, 1f)
                                                        view.performAppClickHaptic()
                                                        viewport = if (latestViewport.isZoomed) {
                                                            ChartViewport()
                                                        } else {
                                                            latestViewport.zoom(DOUBLE_TAP_ZOOM, focal)
                                                        }
                                                        lastTapTimeMs = 0L
                                                    } else {
                                                        lastTapTimeMs = now
                                                        lastTapX = released.position.x
                                                    }
                                                }
                                                wasPinching = false
                                                prevPinchSpan = 0f
                                                scrubIndex = null
                                            }
                                            zoomEnabled && activePressed.size >= 2 -> {
                                                wasPinching = true
                                                scrubIndex = null
                                                val p0 = activePressed[0].position.x
                                                val p1 = activePressed[1].position.x
                                                val span = abs(p1 - p0).coerceAtLeast(12f)
                                                val centerX = (p0 + p1) / 2f
                                                if (prevPinchSpan > 0f) {
                                                    val zoomFactor = (span / prevPinchSpan).coerceIn(0.75f, 1.35f)
                                                    val focal = (centerX / widthPx).coerceIn(0f, 1f)
                                                    val panDelta = -((centerX - prevPinchCenterX) / widthPx)
                                                    viewport = latestViewport
                                                        .zoom(zoomFactor, focal)
                                                        .pan(panDelta)
                                                }
                                                prevPinchSpan = span
                                                prevPinchCenterX = centerX
                                                activePressed.forEach { it.consume() }
                                            }
                                            !wasPinching -> {
                                                val pointer = activePressed.first()
                                                pointer.consume()
                                                if (event.type == PointerEventType.Press) {
                                                    pressDownTimeMs = pointer.uptimeMillis
                                                    pressDownX = pointer.position.x
                                                    maxTravelPx = 0f
                                                } else {
                                                    maxTravelPx = maxOf(
                                                        maxTravelPx,
                                                        abs(pointer.position.x - pressDownX)
                                                    )
                                                }

                                                val frac = (pointer.position.x / widthPx).coerceIn(0f, 1f)
                                                val nextIdx = findClosestSampleIndex(
                                                    samples = latestSamples,
                                                    fraction = frac,
                                                    viewStartTs = latestViewStartTs,
                                                    viewEndTs = latestViewEndTs
                                                )
                                                if (nextIdx != scrubIndex) {
                                                    val isInitialTouch = scrubIndex == null
                                                    scrubIndex = nextIdx
                                                    val now = pointer.uptimeMillis
                                                    if (isInitialTouch) {
                                                        view.performAppClickHaptic()
                                                        lastHapticTimeMs = now
                                                    } else if (now - lastHapticTimeMs >= HAPTIC_THROTTLE_MS) {
                                                        view.performChartScrubHaptic()
                                                        lastHapticTimeMs = now
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val padY = 8.dp.toPx()
                        val usableH = (h - padY * 2f).coerceAtLeast(1f)

                        if (showGrid) {
                            val hSteps = Y_AXIS_TICK_COUNT - 1
                            for (i in 0..hSteps) {
                                val y = padY + usableH * (i.toFloat() / hSteps)
                                drawLine(
                                    color = guideColor,
                                    start = Offset(0f, y),
                                    end = Offset(w, y),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            val vSteps = X_AXIS_TICK_COUNT - 1
                            for (i in 0..vSteps) {
                                val x = w * (i.toFloat() / vSteps)
                                drawLine(
                                    color = guideColor.copy(alpha = guideColor.alpha * 0.75f),
                                    start = Offset(x, padY),
                                    end = Offset(x, h - padY),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        } else {
                            for (fraction in listOf(0f, 0.5f, 1f)) {
                                val y = padY + usableH * fraction
                                drawLine(
                                    color = guideColor,
                                    start = Offset(0f, y),
                                    end = Offset(w, y),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        fun xFor(ts: Long): Float =
                            (((ts - viewStartTs).toFloat() / timeSpan) * w).coerceIn(0f, w)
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
                                    size = androidx.compose.ui.geometry.Size(w, (bottomY - topY).coerceAtLeast(0f))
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

                        if (showGrid) {
                            val avgY = yFor(avgValue)
                            drawLine(
                                color = lineColor.copy(alpha = 0.55f),
                                start = Offset(0f, avgY),
                                end = Offset(w, avgY),
                                strokeWidth = 1.25.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                            )
                        }

                        val strokePath = Path()
                        val fillPath = Path()

                        visibleSamples.forEachIndexed { index, sample ->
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
                        val lastX = xFor(visibleSamples.last().timestampEpochMs)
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
                                radius = 5.5.dp.toPx(),
                                center = Offset(sx, sy)
                            )
                            drawCircle(
                                color = lineColor,
                                radius = 3.2.dp.toPx(),
                                center = Offset(sx, sy)
                            )

                            val elapsedSec = ((scrubbedSample.timestampEpochMs - rideStartTs) / 1000L)
                                .coerceAtLeast(0L)
                            val tooltipText = "${formatChartValue(scrubbedSample.value, decimals, unit)} · " +
                                formatElapsedSeconds(elapsedSec)
                            val measured = textMeasurer.measure(
                                text = tooltipText,
                                style = tooltipTextStyle
                            )
                            val padH = 8.dp.toPx()
                            val padV = 4.dp.toPx()
                            val pillW = measured.size.width + padH * 2f
                            val pillH = measured.size.height + padV * 2f
                            val maxPillX = (w - pillW - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())
                            val pillX = (sx - pillW / 2f).coerceIn(2.dp.toPx(), maxPillX)
                            val aboveY = sy - pillH - 10.dp.toPx()
                            val maxPillY = (h - pillH - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())
                            val pillY = if (aboveY >= 2.dp.toPx()) {
                                aboveY
                            } else {
                                (sy + 10.dp.toPx()).coerceAtMost(maxPillY)
                            }

                            drawRoundRect(
                                color = tooltipBgColor,
                                topLeft = Offset(pillX, pillY),
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            )
                            drawText(
                                textLayoutResult = measured,
                                topLeft = Offset(pillX + padH, pillY + padV)
                            )
                        }
                    }
                }

                if (showGrid) {
                    val xTicks = remember(viewStartTs, viewEndTs) {
                        computeXAxisTickTimestamps(viewStartTs, viewEndTs, X_AXIS_TICK_COUNT)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        xTicks.forEach { ts ->
                            val elapsedSec = ((ts - rideStartTs) / 1000L).coerceAtLeast(0L)
                            Text(
                                text = formatElapsedSeconds(elapsedSec),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                style = TextStyle(
                                    fontFamily = getRobotoFlexFont(width = 84f, weight = 500),
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }
            }
        }

        if (zoomEnabled && viewport.isZoomed) {
            Spacer(modifier = Modifier.height(8.dp))
            ChartRangeScrubber(
                viewport = viewport,
                onPan = { deltaFraction ->
                    viewport = viewport.pan(deltaFraction)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val prefix = if (viewport.isZoomed) "VIEW " else ""
            ChartStatPill(
                label = "${prefix}MIN",
                value = formatChartValue(minValue, decimals, unit),
                modifier = Modifier.weight(1f)
            )
            ChartStatPill(
                label = "${prefix}AVG",
                value = formatChartValue(avgValue, decimals, unit),
                modifier = Modifier.weight(1f)
            )
            ChartStatPill(
                label = "${prefix}MAX",
                value = formatChartValue(maxValue, decimals, unit),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ChartLegendStrip(
    seriesTitle: String,
    unit: String,
    lineColor: Color,
    avgText: String,
    peakText: String,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(lineColor)
            )
            Text(
                text = if (unit.isNotEmpty()) "$seriesTitle ($unit)" else seriesTitle,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                fontFamily = getRobotoFlexFont(width = 92f, weight = 650)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(lineColor.copy(alpha = 0.6f))
            )
            Text(
                text = "Avg $avgText",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 550),
                    fontFeatureSettings = "tnum"
                )
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface)
            )
            Text(
                text = "Peak $peakText",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                style = TextStyle(
                    fontFamily = getRobotoFlexFont(width = 90f, weight = 550),
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@Composable
private fun ChartZoomToolbar(
    viewport: ChartViewport,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canZoomIn = viewport.zoomLevel < MAX_CHART_ZOOM - 0.1f
    val canZoomOut = viewport.isZoomed
    val zoomLabel = String.format(Locale.US, "%.1fx", viewport.zoomLevel)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (viewport.isZoomed) "Drag bar below to pan" else "Double-tap or pinch",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            fontFamily = getRobotoFlexFont(width = 90f, weight = 500)
        )

        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = canZoomOut,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = MaterialTheme.colorScheme.onSurface),
                        onClick = onZoomOut
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Zoom out",
                    tint = if (canZoomOut) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (viewport.isZoomed) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                    .clickable(
                        enabled = viewport.isZoomed,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = MaterialTheme.colorScheme.onPrimaryContainer),
                        onClick = onResetZoom
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (viewport.isZoomed) "$zoomLabel · Reset" else zoomLabel,
                    color = if (viewport.isZoomed) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    fontSize = 14.sp,
                    style = TextStyle(
                        fontFamily = getRobotoFlexFont(width = 90f, weight = 700),
                        fontFeatureSettings = "tnum"
                    )
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = canZoomIn,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = MaterialTheme.colorScheme.onSurface),
                        onClick = onZoomIn
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Zoom in",
                    tint = if (canZoomIn) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ChartRangeScrubber(
    viewport: ChartViewport,
    onPan: (deltaFractionInView: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnPan by rememberUpdatedState(onPan)
    val latestSpan by rememberUpdatedState(viewport.spanFraction)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val thumbOffsetPx = (viewport.startFraction * trackWidthPx).roundToInt()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val fullTrackDelta = dragAmount / trackWidthPx
                        val viewDelta = fullTrackDelta / latestSpan.coerceAtLeast(MIN_VIEWPORT_SPAN)
                        latestOnPan(viewDelta)
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetPx, 0) }
                    .fillMaxWidth(viewport.spanFraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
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

@Composable
fun HeartRateZoneLegendRow(modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val z1Label = "<=${HeartRateZone.WARMUP_MAX_BPM}"
    val z2Label = "${HeartRateZone.WARMUP_MAX_BPM + 1}–${HeartRateZone.AEROBIC_MAX_BPM}"
    val z3Label = "${HeartRateZone.AEROBIC_MAX_BPM + 1}–${HeartRateZone.CARDIO_MAX_BPM}"
    val z4Label = "${HeartRateZone.CARDIO_MAX_BPM + 1}+"
    val zones = listOf(
        Triple("Z1 ${HeartRateZone.WARMUP.title}", z1Label, if (isDark) HrZone1Warmup else HrZone1WarmupLight),
        Triple("Z2 ${HeartRateZone.AEROBIC.title}", z2Label, if (isDark) HrZone2Aerobic else HrZone2AerobicLight),
        Triple("Z3 ${HeartRateZone.CARDIO.title}", z3Label, if (isDark) HrZone3Cardio else HrZone3CardioLight),
        Triple("Z4 ${HeartRateZone.PEAK.title}", z4Label, if (isDark) HrZone4Peak else HrZone4PeakLight)
    )
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        zones.forEach { (name, range, color) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Text(
                    text = "$name ($range)",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontFamily = getRobotoFlexFont(width = 92f, weight = 550)
                )
            }
        }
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
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close full screen chart"
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            RideTelemetryChartCanvas(
                samples = samples,
                lineColor = lineColor,
                unit = unit,
                decimals = decimals,
                expandChart = true,
                seriesTitle = title,
                showGrid = true,
                showLegend = true,
                zoomEnabled = true,
                horizontalBands = horizontalBands,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

fun heartRateZoneBands(isDark: Boolean = true): List<ChartZoneBand> = listOf(
    ChartZoneBand(
        null,
        HeartRateZone.WARMUP_MAX_BPM.toFloat(),
        if (isDark) HrZone1Warmup else HrZone1WarmupLight
    ),
    ChartZoneBand(
        HeartRateZone.WARMUP_MAX_BPM.toFloat(),
        HeartRateZone.AEROBIC_MAX_BPM.toFloat(),
        if (isDark) HrZone2Aerobic else HrZone2AerobicLight
    ),
    ChartZoneBand(
        HeartRateZone.AEROBIC_MAX_BPM.toFloat(),
        HeartRateZone.CARDIO_MAX_BPM.toFloat(),
        if (isDark) HrZone3Cardio else HrZone3CardioLight
    ),
    ChartZoneBand(
        HeartRateZone.CARDIO_MAX_BPM.toFloat(),
        null,
        if (isDark) HrZone4Peak else HrZone4PeakLight
    )
)
