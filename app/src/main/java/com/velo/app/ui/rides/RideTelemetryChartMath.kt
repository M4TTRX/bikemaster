@file:Suppress("MagicNumber")

package com.velo.app.ui.rides

import com.velo.app.model.TimedSample
import java.util.Locale
import kotlin.math.abs

internal const val MIN_VIEWPORT_SPAN = 0.08f
internal const val MAX_CHART_ZOOM = 1f / MIN_VIEWPORT_SPAN

/**
 * Normalized horizontal time window `[startFraction, endFraction]` within a ride's telemetry stream.
 */
data class ChartViewport(
    val startFraction: Float = 0f,
    val endFraction: Float = 1f
) {
    val spanFraction: Float
        get() = (endFraction - startFraction).coerceIn(MIN_VIEWPORT_SPAN, 1f)

    val zoomLevel: Float
        get() = 1f / spanFraction

    val isZoomed: Boolean
        get() = spanFraction < 0.99f

    /**
     * Returns a new [ChartViewport] zoomed by [zoomFactor] around [focalFractionInView]
     * (`0f` = left edge, `1f` = right edge), clamped within `[0f, 1f]`.
     */
    fun zoom(
        zoomFactor: Float,
        focalFractionInView: Float = 0.5f,
        minSpan: Float = MIN_VIEWPORT_SPAN
    ): ChartViewport {
        if (zoomFactor <= 0f) return this
        val currentSpan = (endFraction - startFraction).coerceIn(minSpan, 1f)
        val clampedFocal = focalFractionInView.coerceIn(0f, 1f)
        val focalGlobal = startFraction + currentSpan * clampedFocal
        val targetSpan = (currentSpan / zoomFactor).coerceIn(minSpan, 1f)

        var newStart = focalGlobal - targetSpan * clampedFocal
        var newEnd = newStart + targetSpan
        if (newStart < 0f) {
            newStart = 0f
            newEnd = targetSpan
        }
        if (newEnd > 1f) {
            newEnd = 1f
            newStart = (1f - targetSpan).coerceAtLeast(0f)
        }
        return ChartViewport(startFraction = newStart, endFraction = newEnd)
    }

    /**
     * Returns a new [ChartViewport] shifted horizontally by [deltaFractionInView] of the current
     * visible span, preserving zoom level and clamping within `[0f, 1f]`.
     */
    fun pan(deltaFractionInView: Float): ChartViewport {
        val span = (endFraction - startFraction).coerceIn(MIN_VIEWPORT_SPAN, 1f)
        val maxStart = (1f - span).coerceAtLeast(0f)
        val newStart = (startFraction + deltaFractionInView * span).coerceIn(0f, maxStart)
        return ChartViewport(startFraction = newStart, endFraction = (newStart + span).coerceAtMost(1f))
    }
}

/**
 * Computes `[viewStartTs, viewEndTs]` in epoch milliseconds for [samples] under [viewport].
 */
internal fun computeViewportTimeBounds(
    samples: List<TimedSample<Float>>,
    viewport: ChartViewport
): Pair<Long, Long> {
    if (samples.isEmpty()) return 0L to 1L
    val firstTs = samples.first().timestampEpochMs
    val lastTs = samples.last().timestampEpochMs
    val fullSpan = (lastTs - firstTs).coerceAtLeast(1L)
    val viewStart = firstTs + (fullSpan * viewport.startFraction.coerceIn(0f, 1f)).toLong()
    val viewEnd = (firstTs + (fullSpan * viewport.endFraction.coerceIn(0f, 1f)).toLong())
        .coerceAtLeast(viewStart + 1L)
    return viewStart to viewEnd
}

/**
 * Extracts samples visible in [viewport] (including one neighbor sample on each side so lines
 * connect cleanly to the clip edges) and downsamples to at most [maxPoints].
 */
internal fun sliceAndDownsampleSamples(
    samples: List<TimedSample<Float>>,
    viewport: ChartViewport,
    maxPoints: Int
): List<TimedSample<Float>> {
    if (samples.size <= 2) return samples
    val (viewStartTs, viewEndTs) = computeViewportTimeBounds(samples, viewport)

    var firstIdx = samples.indexOfFirst { it.timestampEpochMs >= viewStartTs }
    if (firstIdx == -1) firstIdx = samples.lastIndex
    val startIdx = (firstIdx - 1).coerceAtLeast(0)

    var lastIdx = samples.indexOfLast { it.timestampEpochMs <= viewEndTs }
    if (lastIdx == -1) lastIdx = 0
    val endIdx = (lastIdx + 1).coerceAtMost(samples.lastIndex)

    val slice = if (startIdx <= endIdx) {
        samples.subList(startIdx, endIdx + 1)
    } else {
        samples
    }
    return downsampleTimedSamples(slice, maxPoints)
}

internal fun downsampleTimedSamples(
    samples: List<TimedSample<Float>>,
    maxPoints: Int
): List<TimedSample<Float>> {
    if (samples.size <= maxPoints || maxPoints < 2) return samples
    return List(maxPoints) { i ->
        val idx = ((i.toDouble() / (maxPoints - 1)) * (samples.size - 1)).toInt()
        samples[idx]
    }
}

/**
 * Finds the index in [samples] closest to horizontal [fraction] within `[viewStartTs, viewEndTs]`
 * (defaults to the full range of [samples]).
 */
internal fun findClosestSampleIndex(
    samples: List<TimedSample<Float>>,
    fraction: Float,
    viewStartTs: Long = samples.firstOrNull()?.timestampEpochMs ?: 0L,
    viewEndTs: Long = samples.lastOrNull()?.timestampEpochMs ?: 1L
): Int {
    if (samples.size <= 1) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    val span = (viewEndTs - viewStartTs).coerceAtLeast(1L)
    val targetTs = viewStartTs + (span * clamped).toLong()
    var bestIdx = 0
    var bestDiff = Long.MAX_VALUE
    for (i in samples.indices) {
        val diff = abs(samples[i].timestampEpochMs - targetTs)
        if (diff < bestDiff) {
            bestDiff = diff
            bestIdx = i
        }
    }
    return bestIdx
}

/**
 * Generates [count] evenly spaced numeric tick values from [maxValue] down to [minValue].
 */
internal fun computeYAxisTicks(minValue: Float, maxValue: Float, count: Int = 5): List<Float> {
    if (count <= 1) return listOf(maxValue)
    val span = (maxValue - minValue).coerceAtLeast(1f)
    return List(count) { idx ->
        val fraction = idx.toFloat() / (count - 1)
        maxValue - span * fraction
    }
}

/**
 * Generates [count] evenly spaced elapsed-time tick timestamps across `[viewStartTs, viewEndTs]`.
 */
internal fun computeXAxisTickTimestamps(viewStartTs: Long, viewEndTs: Long, count: Int = 4): List<Long> {
    if (count <= 1) return listOf(viewStartTs)
    val span = (viewEndTs - viewStartTs).coerceAtLeast(1L)
    return List(count) { idx ->
        val fraction = idx.toFloat() / (count - 1)
        viewStartTs + (span * fraction).toLong()
    }
}

internal fun formatChartValue(value: Float, decimals: Int, unit: String): String {
    val num = if (decimals == 0) {
        String.format(Locale.US, "%d", value.toInt())
    } else {
        String.format(Locale.US, "%.${decimals}f", value)
    }
    return if (unit.isNotEmpty()) "$num $unit" else num
}

internal fun formatElapsedSeconds(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
