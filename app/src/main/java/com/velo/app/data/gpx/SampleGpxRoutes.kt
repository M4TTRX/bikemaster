@file:Suppress("MagicNumber")

package com.velo.app.data.gpx

import android.net.Uri
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import kotlin.math.cos
import kotlin.math.sin

object SampleGpxRoutes {

    const val SAMPLE_ROUTE_ID = "sample_galibier_loop"
    const val SAMPLE_ROUTE_NAME = "Col du Galibier Loop"
    private const val START_LAT = 45.1650
    private const val START_LON = 6.4280
    private const val STEP_METERS = 50.0
    private const val METERS_PER_DEG_LAT = 111320.0

    fun galibierLoop(): GpxRoute {
        val points = generateGalibierPoints()
        val totalDistance = points.last().cumulativeDistanceMeters
        val totalGain = calculateElevationGain(points)
        val estimatedDuration = (totalDistance / 6.0).toLong() // ~21.6 km/h avg pace
        val climbs = ClimbDetector.detectClimbs(points)

        return GpxRoute(
            id = SAMPLE_ROUTE_ID,
            name = SAMPLE_ROUTE_NAME,
            sourceType = "SAMPLE_BUILTIN",
            points = points,
            totalDistanceMeters = totalDistance,
            totalElevationGainMeters = totalGain,
            estimatedDurationSeconds = estimatedDuration,
            climbs = climbs,
            importedAtEpochMs = 0L
        )
    }

    private data class RouteProfileStage(
        val lengthMeters: Double,
        val elevationDeltaMeters: Double,
        val headingDeltaRad: Double
    )

    private fun generateGalibierPoints(): List<GpxTrackPoint> {
        val stages = listOf(
            // Stage 1: Climb 1 (Lower ramp: 2500m, +140m elevation)
            RouteProfileStage(2500.0, 140.0, 0.2),
            // Stage 2: Valley descent (3000m, -120m elevation)
            RouteProfileStage(3000.0, -120.0, -0.4),
            // Stage 3: Climb 2 (Plan Lachat: 4000m, +320m elevation)
            RouteProfileStage(4000.0, 320.0, 0.5),
            // Stage 4: Valley dip (2000m, -60m elevation)
            RouteProfileStage(2000.0, -60.0, -0.2),
            // Stage 5: Climb 3 (Galibier Summit: 8000m, +650m elevation)
            RouteProfileStage(8000.0, 650.0, 0.6),
            // Stage 6: Summit descent (5000m, -500m elevation)
            RouteProfileStage(5000.0, -500.0, -0.7)
        )

        val points = mutableListOf<GpxTrackPoint>()
        var curLat = START_LAT
        var curLon = START_LON
        var curEle = 1430.0
        var cumulativeDist = 0.0
        var currentHeading = 0.0

        points.add(
            GpxTrackPoint(
                latitude = curLat,
                longitude = curLon,
                elevationMeters = curEle,
                cumulativeDistanceMeters = 0.0,
                smoothedGradePercent = 0.0f
            )
        )

        for (stage in stages) {
            val steps = (stage.lengthMeters / STEP_METERS).toInt()
            val eleStep = stage.elevationDeltaMeters / steps
            val headingStep = stage.headingDeltaRad / steps
            val grade = ((stage.elevationDeltaMeters / stage.lengthMeters) * 100.0).toFloat()

            repeat(steps) {
                currentHeading += headingStep
                val dLat = (STEP_METERS * cos(currentHeading)) / METERS_PER_DEG_LAT
                val metersPerDegLon = METERS_PER_DEG_LAT * cos(Math.toRadians(curLat))
                val dLon = (STEP_METERS * sin(currentHeading)) / metersPerDegLon

                curLat += dLat
                curLon += dLon
                curEle += eleStep
                cumulativeDist += STEP_METERS

                points.add(
                    GpxTrackPoint(
                        latitude = curLat,
                        longitude = curLon,
                        elevationMeters = curEle,
                        cumulativeDistanceMeters = cumulativeDist,
                        smoothedGradePercent = grade
                    )
                )
            }
        }

        return points
    }

    private fun calculateElevationGain(points: List<GpxTrackPoint>): Double {
        var gain = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1].elevationMeters
            val curr = points[i].elevationMeters
            if (prev != null && curr != null && curr > prev) {
                gain += curr - prev
            }
        }
        return gain
    }
}

class SampleGpxRouteSource : GpxRouteSource {
    override val id: String = "SAMPLE_BUILTIN"
    override val displayName: String = "Sample Alpine Loop"

    override suspend fun importRoute(uri: Uri): Result<GpxRoute> {
        return Result.success(SampleGpxRoutes.galibierLoop())
    }
}
