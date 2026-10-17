package com.velo.app.ui.map

import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint

object GpxGeoJsonBuilder {

    const val COLOR_RIDDEN = "#525866"
    const val COLOR_UPCOMING_FLAT = "#38BDF8"
    const val COLOR_UPCOMING_CLIMB = "#F97316"
    const val COLOR_OFF_COURSE_TETHER = "#EF4444"
    const val COLOR_ARRIVAL = "#38BDF8"
    const val EMPTY_FEATURE_COLLECTION = """{"type":"FeatureCollection","features":[]}"""

    fun buildRiddenTrackGeoJson(points: List<GpxTrackPoint>, matchedIndex: Int): String {
        if (points.isEmpty() || matchedIndex <= 0) {
            return EMPTY_FEATURE_COLLECTION
        }
        val safeEnd = matchedIndex.coerceAtMost(points.size - 1)
        val coords = points.subList(0, safeEnd + 1).joinToString(",") { pt ->
            "[${pt.longitude},${pt.latitude}]"
        }
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":""" +
            """{"color":"$COLOR_RIDDEN","dashed":true},"geometry":{"type":"LineString","coordinates":[$coords]}}]}"""
    }

    fun buildUpcomingTrackGeoJson(route: GpxRoute, matchedIndex: Int): String {
        val points = route.points
        val safeStart = matchedIndex.coerceIn(0, (points.size - 2).coerceAtLeast(0))
        if (points.size < 2 || safeStart >= points.size - 1) {
            return EMPTY_FEATURE_COLLECTION
        }

        val features = mutableListOf<String>()
        var segStart = safeStart
        var inClimb = isIndexInClimb(route, safeStart)

        for (i in safeStart + 1 until points.size) {
            val currInClimb = isIndexInClimb(route, i)
            if (currInClimb != inClimb || i == points.size - 1) {
                val subCoords = points.subList(segStart, i + 1).joinToString(",") { pt ->
                    "[${pt.longitude},${pt.latitude}]"
                }
                val color = if (inClimb) COLOR_UPCOMING_CLIMB else COLOR_UPCOMING_FLAT
                features.add(
                    """{"type":"Feature","properties":{"color":"$color","is_climb":$inClimb},""" +
                        """"geometry":{"type":"LineString","coordinates":[$subCoords]}}"""
                )
                segStart = i
                inClimb = currInClimb
            }
        }

        return """{"type":"FeatureCollection","features":[${features.joinToString(",")}]}"""
    }

    private fun isIndexInClimb(route: GpxRoute, pointIndex: Int): Boolean {
        val dist = route.points.getOrNull(pointIndex)?.cumulativeDistanceMeters ?: return false
        return route.climbs.any { dist in it.startDistanceMeters..it.endDistanceMeters }
    }

    fun buildOffCourseTetherGeoJson(
        riderLat: Double,
        riderLon: Double,
        targetLat: Double,
        targetLon: Double
    ): String {
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":""" +
            """{"color":"$COLOR_OFF_COURSE_TETHER","dashed":true},"geometry":{"type":"LineString",""" +
            """"coordinates":[[$riderLon,$riderLat],[$targetLon,$targetLat]]}}]}"""
    }

    fun buildRiderPuckGeoJson(riderLat: Double, riderLon: Double, bearingDegrees: Float): String {
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":""" +
            """{"bearing":$bearingDegrees},"geometry":{"type":"Point","coordinates":[$riderLon,$riderLat]}}]}"""
    }

    fun buildArrivalPointGeoJson(route: GpxRoute): String {
        if (route.points.isEmpty()) {
            return EMPTY_FEATURE_COLLECTION
        }
        val last = route.points.last()
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":""" +
            """{"color":"$COLOR_ARRIVAL"},"geometry":{"type":"Point",""" +
            """"coordinates":[${last.longitude},${last.latitude}]}}]}"""
    }
}
