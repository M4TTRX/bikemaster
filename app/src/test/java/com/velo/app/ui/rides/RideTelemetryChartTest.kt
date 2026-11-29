package com.velo.app.ui.rides

import com.velo.app.model.TimedSample
import org.junit.Assert.assertEquals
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
}
