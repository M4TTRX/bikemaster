package com.velo.app.data.gpx

import com.velo.app.model.gpx.ClimbSegment
import com.velo.app.model.gpx.DynamicTopRowState
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import com.velo.app.model.gpx.RouteNavigationState
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class RouteNavigationEngine {

    companion object {
        const val OFF_COURSE_TRIGGER_METERS = 35.0
        const val OFF_COURSE_REJOIN_METERS = 25.0
        const val LOCAL_SEARCH_WINDOW_AHEAD = 50
        const val LOCAL_SEARCH_WINDOW_BEHIND = 5
        const val MAX_LOCAL_SEARCH_DIST_METERS = 100.0
        private const val EARTH_RADIUS_METERS = 6371000.0
        private const val FULL_CIRCLE_DEGREES = 360.0f

        fun computeBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val dLon = Math.toRadians(lon2 - lon1)
            val lat1Rad = Math.toRadians(lat1)
            val lat2Rad = Math.toRadians(lat2)
            val y = sin(dLon) * cos(lat2Rad)
            val x = cos(lat1Rad) * sin(lat2Rad) - sin(lat1Rad) * cos(lat2Rad) * cos(dLon)
            val brng = Math.toDegrees(atan2(y, x)).toFloat()
            return (brng + FULL_CIRCLE_DEGREES) % FULL_CIRCLE_DEGREES
        }
    }

    private var lastMatchedSegmentIndex: Int = 0
    private var isCurrentlyOffCourse: Boolean = false

    data class ProjectionResult(
        val segmentIndex: Int,
        val nearestLat: Double,
        val nearestLon: Double,
        val perpendicularDistanceMeters: Double,
        val matchedRouteDistanceMeters: Double
    )

    private data class SegmentProjection(
        val nearLat: Double,
        val nearLon: Double,
        val perpDist: Double,
        val matchedDist: Double
    )

    fun reset() {
        lastMatchedSegmentIndex = 0
        isCurrentlyOffCourse = false
    }

    fun updateNavigation(
        route: GpxRoute,
        riderLatitude: Double,
        riderLongitude: Double,
        cumulativeRideDistanceMeters: Double,
        timeInHrZoneSeconds: Long
    ): RouteNavigationState {
        val projection = projectOntoRoute(route.points, riderLatitude, riderLongitude)
        lastMatchedSegmentIndex = projection.segmentIndex

        val perpDist = projection.perpendicularDistanceMeters
        updateOffCourseState(perpDist)

        val distanceRemaining = (route.totalDistanceMeters - projection.matchedRouteDistanceMeters)
            .coerceAtLeast(0.0)

        val rejoinBearing = computeBearing(
            riderLatitude, riderLongitude,
            projection.nearestLat, projection.nearestLon
        )

        val topRowState = computeTopRowState(
            route = route,
            matchedDistanceMeters = projection.matchedRouteDistanceMeters,
            matchedPointIndex = projection.segmentIndex,
            cumulativeRideDistanceMeters = cumulativeRideDistanceMeters,
            timeInHrZoneSeconds = timeInHrZoneSeconds
        )

        return RouteNavigationState(
            routeId = route.id,
            routeName = route.name,
            matchedTrackIndex = projection.segmentIndex,
            matchedDistanceMeters = projection.matchedRouteDistanceMeters,
            distanceRemainingMeters = distanceRemaining,
            isOffCourse = isCurrentlyOffCourse,
            offCourseDistanceMeters = perpDist,
            nearestTrackLatitude = projection.nearestLat,
            nearestTrackLongitude = projection.nearestLon,
            rejoinBearingDegrees = rejoinBearing,
            topRowState = topRowState
        )
    }

    private fun updateOffCourseState(perpDist: Double) {
        if (isCurrentlyOffCourse) {
            if (perpDist <= OFF_COURSE_REJOIN_METERS) {
                isCurrentlyOffCourse = false
            }
        } else {
            if (perpDist > OFF_COURSE_TRIGGER_METERS) {
                isCurrentlyOffCourse = true
            }
        }
    }

    fun projectOntoRoute(points: List<GpxTrackPoint>, riderLat: Double, riderLon: Double): ProjectionResult {
        if (points.size < 2) {
            val pt = points.firstOrNull() ?: GpxTrackPoint(riderLat, riderLon)
            return ProjectionResult(0, pt.latitude, pt.longitude, 0.0, 0.0)
        }

        val localStart = max(0, lastMatchedSegmentIndex - LOCAL_SEARCH_WINDOW_BEHIND)
        val localEnd = min(points.size - 2, lastMatchedSegmentIndex + LOCAL_SEARCH_WINDOW_AHEAD)
        val localBest = findBestProjection(points, localStart, localEnd, riderLat, riderLon)

        return if (localBest.perpendicularDistanceMeters > MAX_LOCAL_SEARCH_DIST_METERS) {
            findBestProjection(points, 0, points.size - 2, riderLat, riderLon)
        } else {
            localBest
        }
    }

    private fun findBestProjection(
        points: List<GpxTrackPoint>,
        startIndex: Int,
        endIndex: Int,
        riderLat: Double,
        riderLon: Double
    ): ProjectionResult {
        var minPerpDist = Double.MAX_VALUE
        var bestIndex = startIndex
        var bestProj = SegmentProjection(
            nearLat = points[startIndex].latitude,
            nearLon = points[startIndex].longitude,
            perpDist = Double.MAX_VALUE,
            matchedDist = 0.0
        )

        for (i in startIndex..endIndex) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val proj = projectPointToSegment(p1, p2, riderLat, riderLon)
            if (proj.perpDist < minPerpDist) {
                minPerpDist = proj.perpDist
                bestIndex = i
                bestProj = proj
            }
        }

        return ProjectionResult(
            segmentIndex = bestIndex,
            nearestLat = bestProj.nearLat,
            nearestLon = bestProj.nearLon,
            perpendicularDistanceMeters = bestProj.perpDist,
            matchedRouteDistanceMeters = bestProj.matchedDist
        )
    }

    private fun projectPointToSegment(
        p1: GpxTrackPoint,
        p2: GpxTrackPoint,
        riderLat: Double,
        riderLon: Double
    ): SegmentProjection {
        val midLatRad = Math.toRadians((p1.latitude + p2.latitude) / 2.0)
        val dx = Math.toRadians(p2.longitude - p1.longitude) * cos(midLatRad) * EARTH_RADIUS_METERS
        val dy = Math.toRadians(p2.latitude - p1.latitude) * EARTH_RADIUS_METERS

        val rx = Math.toRadians(riderLon - p1.longitude) * cos(midLatRad) * EARTH_RADIUS_METERS
        val ry = Math.toRadians(riderLat - p1.latitude) * EARTH_RADIUS_METERS

        val segLenSq = dx * dx + dy * dy
        val t = if (segLenSq > 0.0) {
            ((rx * dx + ry * dy) / segLenSq).coerceIn(0.0, 1.0)
        } else {
            0.0
        }

        val projX = t * dx
        val projY = t * dy
        val perpDist = hypot(rx - projX, ry - projY)
        val nearLat = p1.latitude + t * (p2.latitude - p1.latitude)
        val nearLon = p1.longitude + t * (p2.longitude - p1.longitude)
        val matchedDist = p1.cumulativeDistanceMeters + t * (p2.cumulativeDistanceMeters - p1.cumulativeDistanceMeters)

        return SegmentProjection(nearLat, nearLon, perpDist, matchedDist)
    }

    fun computeTopRowState(
        route: GpxRoute,
        matchedDistanceMeters: Double,
        matchedPointIndex: Int,
        cumulativeRideDistanceMeters: Double,
        timeInHrZoneSeconds: Long
    ): DynamicTopRowState {
        val currentClimb = route.climbs.find { climb ->
            matchedDistanceMeters in climb.startDistanceMeters..climb.endDistanceMeters
        }

        if (currentClimb != null) {
            return buildInClimbState(route, currentClimb, matchedDistanceMeters, matchedPointIndex)
        }

        val nextClimb = route.climbs.firstOrNull { it.startDistanceMeters > matchedDistanceMeters }
        return if (nextClimb != null) {
            val distAway = nextClimb.startDistanceMeters - matchedDistanceMeters
            DynamicTopRowState.ApproachHill(
                distanceDoneMeters = cumulativeRideDistanceMeters,
                nextHillDistanceAwayMeters = distAway,
                nextHillGainMeters = nextClimb.elevationGainMeters
            )
        } else {
            DynamicTopRowState.NoHillsAhead(
                distanceDoneMeters = cumulativeRideDistanceMeters,
                timeInHrZoneSeconds = timeInHrZoneSeconds
            )
        }
    }

    private fun buildInClimbState(
        route: GpxRoute,
        climb: ClimbSegment,
        matchedDistanceMeters: Double,
        matchedPointIndex: Int
    ): DynamicTopRowState.InClimb {
        val climbIndex = route.climbs.indexOf(climb) + 1
        val totalClimbs = route.climbs.size
        val hillDistanceDone = (matchedDistanceMeters - climb.startDistanceMeters).coerceAtLeast(0.0)
        val distFraction = if (climb.lengthMeters > 0.0) {
            (hillDistanceDone / climb.lengthMeters).toFloat().coerceIn(0f, 1f)
        } else {
            0.0f
        }

        val hillHeightDone = distFraction * climb.elevationGainMeters
        val heightFraction = if (climb.elevationGainMeters > 0.0) {
            (hillHeightDone / climb.elevationGainMeters).toFloat().coerceIn(0f, 1f)
        } else {
            0.0f
        }

        val currentGrade = route.points.getOrNull(matchedPointIndex)?.smoothedGradePercent ?: climb.avgGradePercent
        return DynamicTopRowState.InClimb(
            climbIndex = climbIndex,
            totalClimbs = totalClimbs,
            hillDistanceDoneMeters = hillDistanceDone,
            hillLengthMeters = climb.lengthMeters,
            distanceProgressFraction = distFraction,
            hillHeightDoneMeters = hillHeightDone,
            hillTotalGainMeters = climb.elevationGainMeters,
            heightProgressFraction = heightFraction,
            currentGradePercent = currentGrade
        )
    }
}

