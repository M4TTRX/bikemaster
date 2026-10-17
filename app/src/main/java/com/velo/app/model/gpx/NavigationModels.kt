package com.velo.app.model.gpx

import androidx.annotation.Keep

@Keep
sealed interface DynamicTopRowState {
    @Keep
    data class InClimb(
        val climbIndex: Int,
        val totalClimbs: Int,
        val hillDistanceDoneMeters: Double,
        val hillLengthMeters: Double,
        val distanceProgressFraction: Float,
        val hillHeightDoneMeters: Double,
        val hillTotalGainMeters: Double,
        val heightProgressFraction: Float,
        val currentGradePercent: Float
    ) : DynamicTopRowState

    @Keep
    data class ApproachHill(
        val distanceDoneMeters: Double,
        val nextHillDistanceAwayMeters: Double,
        val nextHillGainMeters: Double
    ) : DynamicTopRowState

    @Keep
    data class NoHillsAhead(
        val distanceDoneMeters: Double,
        val timeInHrZoneSeconds: Long
    ) : DynamicTopRowState
}

@Keep
data class RouteNavigationState(
    val routeId: String,
    val routeName: String,
    val matchedTrackIndex: Int,
    val matchedDistanceMeters: Double,
    val distanceRemainingMeters: Double,
    val isOffCourse: Boolean,
    val offCourseDistanceMeters: Double,
    val nearestTrackLatitude: Double,
    val nearestTrackLongitude: Double,
    val rejoinBearingDegrees: Float,
    val topRowState: DynamicTopRowState
)
