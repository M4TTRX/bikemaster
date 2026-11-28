package com.velo.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PastRideModelsTest {

    @Test
    fun testBuildRouteSparklinePreservesAspectRatioAndBounds() {
        val points = List(100) { i ->
            RecordedLocationPoint(
                timestampEpochMs = 1700000000000L + i * 1000L,
                latitude = 45.0 + i * 0.001,
                longitude = -73.0 + i * 0.0005
            )
        }

        val sparkline = buildRouteSparkline(points, maxPoints = 24)

        assertEquals(24, sparkline.size)
        assertTrue(sparkline.all { it.x in 0f..1f && it.y in 0f..1f })
        // Northmost point is at the top (y near 0) and southmost at the bottom (y near 1)
        assertEquals(1.0f, sparkline.first().y, 0.01f)
        assertEquals(0.0f, sparkline.last().y, 0.01f)
        // Narrower longitude span should be centered horizontally inside [0..1]
        assertTrue(sparkline.first().x > 0.1f)
        assertTrue(sparkline.last().x < 0.9f)
    }

    @Test
    fun testBuildRouteSparklineEmptyAndIdenticalPoints() {
        assertTrue(buildRouteSparkline(emptyList()).isEmpty())

        val stationary = listOf(
            RecordedLocationPoint(1700000000000L, 45.0, -73.0),
            RecordedLocationPoint(1700000001000L, 45.0, -73.0)
        )
        val sparkline = buildRouteSparkline(stationary)
        assertEquals(2, sparkline.size)
        assertEquals(NormalizedPoint(0.5f, 0.5f), sparkline[0])
    }
}
