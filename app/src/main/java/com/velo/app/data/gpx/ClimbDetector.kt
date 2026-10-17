package com.velo.app.data.gpx

import com.velo.app.model.gpx.ClimbSegment
import com.velo.app.model.gpx.GpxTrackPoint
import kotlin.math.max

object ClimbDetector {
    private const val MIN_STANDARD_LENGTH_METERS = 400.0
    private const val MIN_STANDARD_AVG_GRADE_PERCENT = 3.0f
    private const val MIN_STANDARD_ELEVATION_GAIN_METERS = 20.0

    private const val MIN_STEEP_LENGTH_METERS = 150.0
    private const val MIN_STEEP_AVG_GRADE_PERCENT = 6.0f
    private const val MIN_STEEP_PRODUCT = 1200.0

    private const val MAX_DIP_LENGTH_METERS = 150.0
    private const val MAX_DIP_DROP_METERS = 10.0
    private const val PERCENT_MULTIPLIER = 100.0

    fun detectClimbs(points: List<GpxTrackPoint>): List<ClimbSegment> {
        if (points.size < 2 || points.all { it.elevationMeters == null }) {
            return emptyList()
        }

        val climbs = mutableListOf<ClimbSegment>()
        var searchIndex = 0

        while (searchIndex < points.size - 1) {
            val startIndex = findClimbStart(points, searchIndex)
            if (startIndex == -1) break

            val candidateEnd = traceClimbCandidate(points, startIndex)
            val segment = evaluateSegment(points, climbs.size + 1, startIndex, candidateEnd)
            if (segment != null) {
                climbs.add(segment)
                searchIndex = candidateEnd + 1
            } else {
                searchIndex = startIndex + 1
            }
        }

        return climbs
    }

    private fun findClimbStart(points: List<GpxTrackPoint>, fromIndex: Int): Int {
        for (i in fromIndex until points.size - 1) {
            val currEle = points[i].elevationMeters
            val nextEle = points[i + 1].elevationMeters
            if (currEle != null && nextEle != null && nextEle > currEle) {
                return i
            }
        }
        return -1
    }

    private fun traceClimbCandidate(points: List<GpxTrackPoint>, startIndex: Int): Int {
        var peakIndex = startIndex
        var peakEle = points[startIndex].elevationMeters ?: 0.0
        var peakDist = points[startIndex].cumulativeDistanceMeters

        for (i in startIndex + 1 until points.size) {
            val ele = points[i].elevationMeters ?: continue
            val dist = points[i].cumulativeDistanceMeters

            if (ele > peakEle) {
                peakEle = ele
                peakDist = dist
                peakIndex = i
            } else {
                val drop = peakEle - ele
                val dipDist = dist - peakDist
                if (drop > MAX_DIP_DROP_METERS || dipDist > MAX_DIP_LENGTH_METERS) {
                    return peakIndex
                }
            }
        }
        return peakIndex
    }

    private fun evaluateSegment(
        points: List<GpxTrackPoint>,
        id: Int,
        startIndex: Int,
        endIndex: Int
    ): ClimbSegment? {
        if (endIndex <= startIndex) return null

        val startPoint = points[startIndex]
        val endPoint = points[endIndex]
        val startEle = startPoint.elevationMeters
        val endEle = endPoint.elevationMeters
        val lengthMeters = endPoint.cumulativeDistanceMeters - startPoint.cumulativeDistanceMeters
        val gain = if (startEle != null && endEle != null) endEle - startEle else 0.0

        val avgGrade = if (lengthMeters > 0.0 && gain > 0.0) {
            ((gain / lengthMeters) * PERCENT_MULTIPLIER).toFloat()
        } else {
            0.0f
        }

        return if (qualifiesAsClimb(lengthMeters, avgGrade, gain)) {
            val maxGrade = computeMaxGrade(points, startIndex, endIndex, avgGrade)
            ClimbSegment(
                id = id,
                startPointIndex = startIndex,
                endPointIndex = endIndex,
                startDistanceMeters = startPoint.cumulativeDistanceMeters,
                endDistanceMeters = endPoint.cumulativeDistanceMeters,
                lengthMeters = lengthMeters,
                elevationGainMeters = gain,
                avgGradePercent = avgGrade,
                maxGradePercent = maxGrade
            )
        } else {
            null
        }
    }

    private fun qualifiesAsClimb(
        lengthMeters: Double,
        avgGrade: Float,
        elevationGainMeters: Double
    ): Boolean {
        val isStandardClimb = lengthMeters >= MIN_STANDARD_LENGTH_METERS &&
            avgGrade >= MIN_STANDARD_AVG_GRADE_PERCENT &&
            elevationGainMeters >= MIN_STANDARD_ELEVATION_GAIN_METERS

        val isSteepWall = lengthMeters >= MIN_STEEP_LENGTH_METERS &&
            avgGrade >= MIN_STEEP_AVG_GRADE_PERCENT &&
            (lengthMeters * avgGrade) >= MIN_STEEP_PRODUCT

        return isStandardClimb || isSteepWall
    }

    private fun computeMaxGrade(
        points: List<GpxTrackPoint>,
        startIndex: Int,
        endIndex: Int,
        fallbackGrade: Float
    ): Float {
        var maxGrade = fallbackGrade
        for (i in startIndex until endIndex) {
            val pointGrade = points[i + 1].smoothedGradePercent
            maxGrade = max(maxGrade, pointGrade)
        }
        return maxGrade
    }
}
