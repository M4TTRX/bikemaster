package com.velo.app.ui.rides

import com.velo.app.model.TimedSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideTelemetryChartTest {

    @Test
    fun findClosestSampleIndexMapsTouchFractionToNearestTimestamp() {
        val samples = listOf(
            TimedSample(1_000L, 10f),
            TimedSample(2_000L, 20f),
            TimedSample(3_000L, 30f),
            TimedSample(4_000L, 40f),
            TimedSample(5_000L, 50f)
        )

        assertEquals(0, findClosestSampleIndex(samples, -0.2f))
        assertEquals(0, findClosestSampleIndex(samples, 0f))
        assertEquals(2, findClosestSampleIndex(samples, 0.5f))
        assertEquals(3, findClosestSampleIndex(samples, 0.74f))
        assertEquals(4, findClosestSampleIndex(samples, 1.0f))
        assertEquals(4, findClosestSampleIndex(samples, 1.5f))
    }

    @Test
    fun findClosestSampleIndexRespectsZoomedViewportBounds() {
        val samples = List(11) { idx ->
            TimedSample(idx * 1_000L, idx * 10f)
        }
        val viewport = ChartViewport(startFraction = 0.2f, endFraction = 0.6f)
        val (viewStartTs, viewEndTs) = computeViewportTimeBounds(samples, viewport)

        assertEquals(2_000L, viewStartTs)
        assertEquals(6_000L, viewEndTs)
        assertEquals(2, findClosestSampleIndex(samples, 0f, viewStartTs, viewEndTs))
        assertEquals(4, findClosestSampleIndex(samples, 0.5f, viewStartTs, viewEndTs))
        assertEquals(6, findClosestSampleIndex(samples, 1f, viewStartTs, viewEndTs))
    }

    @Test
    fun zoomViewportPreservesFocalPointAndClampsToValidRange() {
        val initial = ChartViewport(0f, 1f)
        assertFalse(initial.isZoomed)

        val zoomedIn = initial.zoom(zoomFactor = 2f, focalFractionInView = 0.5f)
        assertEquals(0.25f, zoomedIn.startFraction, 0.001f)
        assertEquals(0.75f, zoomedIn.endFraction, 0.001f)
        assertEquals(2f, zoomedIn.zoomLevel, 0.01f)
        assertTrue(zoomedIn.isZoomed)

        val zoomedLeftEdge = initial.zoom(zoomFactor = 4f, focalFractionInView = 0f)
        assertEquals(0f, zoomedLeftEdge.startFraction, 0.001f)
        assertEquals(0.25f, zoomedLeftEdge.endFraction, 0.001f)

        val zoomedOutPastOne = zoomedIn.zoom(zoomFactor = 0.1f, focalFractionInView = 0.5f)
        assertEquals(0f, zoomedOutPastOne.startFraction, 0.001f)
        assertEquals(1f, zoomedOutPastOne.endFraction, 0.001f)
        assertFalse(zoomedOutPastOne.isZoomed)
    }

    @Test
    fun panViewportPreservesZoomSpanAndClampsAtBounds() {
        val zoomed = ChartViewport(0.25f, 0.75f)
        val pannedRight = zoomed.pan(deltaFractionInView = 0.2f)
        assertEquals(0.35f, pannedRight.startFraction, 0.001f)
        assertEquals(0.85f, pannedRight.endFraction, 0.001f)

        val clampedRight = zoomed.pan(deltaFractionInView = 2f)
        assertEquals(0.5f, clampedRight.startFraction, 0.001f)
        assertEquals(1.0f, clampedRight.endFraction, 0.001f)

        val clampedLeft = zoomed.pan(deltaFractionInView = -2f)
        assertEquals(0f, clampedLeft.startFraction, 0.001f)
        assertEquals(0.5f, clampedLeft.endFraction, 0.001f)
    }

    @Test
    fun sliceAndDownsampleSamplesRevealsFullDetailWhenZoomedIn() {
        val samples = List(400) { idx ->
            TimedSample(idx * 1_000L, idx.toFloat())
        }
        val zoomed = ChartViewport(startFraction = 0.4f, endFraction = 0.5f)
        val visible = sliceAndDownsampleSamples(samples, zoomed, maxPoints = 160)

        assertTrue(visible.size <= 160)
        assertTrue(visible.first().timestampEpochMs <= 160_000L)
        assertTrue(visible.last().timestampEpochMs >= 200_000L)
        assertEquals(42, visible.size)
    }

    @Test
    fun computeAxisTicksReturnsDescendingYAndAscendingXBounds() {
        val yTicks = computeYAxisTicks(minValue = 100f, maxValue = 200f, count = 5)
        assertEquals(listOf(200f, 175f, 150f, 125f, 100f), yTicks)

        val xTicks = computeXAxisTickTimestamps(viewStartTs = 10_000L, viewEndTs = 40_000L, count = 4)
        assertEquals(listOf(10_000L, 20_000L, 30_000L, 40_000L), xTicks)
    }
}
