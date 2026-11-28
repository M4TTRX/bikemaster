package com.velo.app.model

import androidx.annotation.Keep
import java.io.File
import kotlin.math.cos

private const val DEFAULT_SPARKLINE_POINTS = 48
private const val CENTER_COORD = 0.5f
private const val MIN_COS_LAT = 1e-4

@Keep
enum class RideExportFormat {
    GPX,
    TCX
}

@Keep
data class NormalizedPoint(
    val x: Float,
    val y: Float
)

@Keep
data class PastRideSummary(
    val id: String,
    val title: String,
    val startTimeEpochMs: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedKmh: Float,
    val elevationGainMeters: Float,
    val avgPowerWatts: Int?,
    val avgHeartRateBpm: Int?,
    val hasGpsTrack: Boolean,
    val sparklinePoints: List<NormalizedPoint>
)

@Keep
data class ShareableRideFile(
    val file: File,
    val fileName: String,
    val mimeType: String,
    val format: RideExportFormat
)

fun CompletedRide.toSummary(): PastRideSummary = PastRideSummary(
    id = id,
    title = title,
    startTimeEpochMs = startTimeEpochMs,
    durationSeconds = durationSeconds,
    distanceMeters = distanceMeters,
    avgSpeedKmh = avgSpeedKmh,
    elevationGainMeters = elevationGainMeters,
    avgPowerWatts = avgPowerWatts,
    avgHeartRateBpm = avgHeartRateBpm,
    hasGpsTrack = locationPoints.isNotEmpty(),
    sparklinePoints = buildRouteSparkline(locationPoints)
)

/**
 * Downsamples [points] evenly up to [maxPoints] and normalizes coordinates into `[0f..1f]`
 * while preserving the geographic aspect ratio via `cos(midLat)` longitude scaling.
 */
fun buildRouteSparkline(
    points: List<RecordedLocationPoint>,
    maxPoints: Int = DEFAULT_SPARKLINE_POINTS
): List<NormalizedPoint> {
    if (points.isEmpty() || maxPoints <= 0) return emptyList()

    val sampled = samplePointsEvenly(points, maxPoints)
    val minLat = sampled.minOf { it.latitude }
    val maxLat = sampled.maxOf { it.latitude }
    val minLon = sampled.minOf { it.longitude }
    val maxLon = sampled.maxOf { it.longitude }

    val midLatRad = Math.toRadians((minLat + maxLat) / 2.0)
    val cosLat = cos(midLatRad).coerceAtLeast(MIN_COS_LAT)
    val spanX = (maxLon - minLon) * cosLat
    val spanY = maxLat - minLat
    val maxSpan = maxOf(spanX, spanY)

    return if (maxSpan <= 0.0) {
        List(sampled.size) { NormalizedPoint(CENTER_COORD, CENTER_COORD) }
    } else {
        val offsetX = (maxSpan - spanX) / (2.0 * maxSpan)
        val offsetY = (maxSpan - spanY) / (2.0 * maxSpan)
        sampled.map { pt ->
            val rawX = (pt.longitude - minLon) * cosLat
            val rawY = maxLat - pt.latitude
            NormalizedPoint(
                x = (offsetX + rawX / maxSpan).toFloat().coerceIn(0f, 1f),
                y = (offsetY + rawY / maxSpan).toFloat().coerceIn(0f, 1f)
            )
        }
    }
}

private fun samplePointsEvenly(
    points: List<RecordedLocationPoint>,
    maxPoints: Int
): List<RecordedLocationPoint> {
    return when {
        maxPoints == 1 -> listOf(points.first())
        points.size <= maxPoints -> points
        else -> List(maxPoints) { i ->
            val index = ((i.toDouble() / (maxPoints - 1)) * (points.size - 1)).toInt()
            points[index]
        }
    }
}
