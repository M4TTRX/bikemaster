package com.velo.app.model.gpx

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
data class GpxTrackPoint(
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double? = null,
    val cumulativeDistanceMeters: Double = 0.0,
    val smoothedGradePercent: Float = 0.0f
)

@Keep
@Serializable
data class ClimbSegment(
    val id: Int,
    val startPointIndex: Int,
    val endPointIndex: Int,
    val startDistanceMeters: Double,
    val endDistanceMeters: Double,
    val lengthMeters: Double,
    val elevationGainMeters: Double,
    val avgGradePercent: Float,
    val maxGradePercent: Float
)

@Keep
@Serializable
data class GpxRoute(
    val id: String,
    val name: String,
    val sourceType: String = "LOCAL_FILE",
    val points: List<GpxTrackPoint>,
    val totalDistanceMeters: Double,
    val totalElevationGainMeters: Double,
    val estimatedDurationSeconds: Long,
    val climbs: List<ClimbSegment> = emptyList(),
    val importedAtEpochMs: Long = System.currentTimeMillis()
)

@Keep
@Serializable
data class GpxRouteSummary(
    val id: String,
    val name: String,
    val totalDistanceMeters: Double,
    val totalElevationGainMeters: Double,
    val estimatedDurationSeconds: Long,
    val climbCount: Int,
    val importedAtEpochMs: Long
)

fun GpxRoute.toSummary(): GpxRouteSummary = GpxRouteSummary(
    id = id,
    name = name,
    totalDistanceMeters = totalDistanceMeters,
    totalElevationGainMeters = totalElevationGainMeters,
    estimatedDurationSeconds = estimatedDurationSeconds,
    climbCount = climbs.size,
    importedAtEpochMs = importedAtEpochMs
)

