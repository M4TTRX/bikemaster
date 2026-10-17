@file:Suppress("MagicNumber", "LongMethod", "FunctionNaming")

package com.velo.app.ui.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.velo.app.model.gpx.ClimbSegment
import com.velo.app.model.gpx.GpxTrackPoint

@Composable
fun ElevationProfileCanvas(
    points: List<GpxTrackPoint>,
    climbs: List<ClimbSegment>,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) return

    val totalDistance = points.last().cumulativeDistanceMeters
    if (totalDistance <= 0.0) return

    val elevations = points.mapNotNull { it.elevationMeters }
    val minElev = (elevations.minOrNull() ?: 0.0).toFloat()
    val maxElev = (elevations.maxOrNull() ?: 100.0).toFloat()
    val elevRange = (maxElev - minElev).coerceAtLeast(20.0f)

    val baselineBlueColor = Color(0xFF38BDF8)
    val climbOrangeColor = Color(0xFFF97316)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val padTop = 6.dp.toPx()
        val padBottom = 6.dp.toPx()
        val usableH = h - padTop - padBottom

        fun mapX(dist: Double): Float = ((dist / totalDistance) * w).toFloat().coerceIn(0f, w)

        fun mapY(ele: Double?): Float {
            val validEle = (ele?.toFloat() ?: minElev).coerceIn(minElev, maxElev)
            val normalized = (validEle - minElev) / elevRange
            return h - padBottom - (normalized * usableH)
        }

        // 1. Draw entire elevation baseline in Blue (#38BDF8)
        val basePath = Path().apply {
            moveTo(mapX(points[0].cumulativeDistanceMeters), mapY(points[0].elevationMeters))
            for (i in 1 until points.size) {
                val pt = points[i]
                lineTo(mapX(pt.cumulativeDistanceMeters), mapY(pt.elevationMeters))
            }
        }

        drawPath(
            path = basePath,
            color = baselineBlueColor,
            style = Stroke(
                width = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // 2. Overdraw Climb Segments in bold Orange (#F97316)
        for (climb in climbs) {
            val climbPoints = points.filter {
                it.cumulativeDistanceMeters in climb.startDistanceMeters..climb.endDistanceMeters
            }
            if (climbPoints.size >= 2) {
                val climbPath = Path().apply {
                    moveTo(
                        mapX(climbPoints[0].cumulativeDistanceMeters),
                        mapY(climbPoints[0].elevationMeters)
                    )
                    for (i in 1 until climbPoints.size) {
                        lineTo(
                            mapX(climbPoints[i].cumulativeDistanceMeters),
                            mapY(climbPoints[i].elevationMeters)
                        )
                    }
                }
                drawPath(
                    path = climbPath,
                    color = climbOrangeColor,
                    style = Stroke(
                        width = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}
