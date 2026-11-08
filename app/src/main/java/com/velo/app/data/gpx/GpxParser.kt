package com.velo.app.data.gpx

import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

class GpxParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

object GpxParser {
    private const val EARTH_RADIUS_METERS = 6371000.0
    private const val FLAT_SPEED_METERS_PER_SECOND = 6.9444 // 25.0 km/h
    private const val ELEVATION_SECONDS_PER_METER = 6.0 // 600 m/h VAM -> 1 min per 10m climbed
    private const val SMOOTHING_RADIUS_METERS = 25.0 // 50m full window (+/- 25m)
    private const val MAX_LATITUDE = 90.0
    private const val MIN_LATITUDE = -90.0
    private const val MAX_LONGITUDE = 180.0
    private const val MIN_LONGITUDE = -180.0
    private const val PERCENT_MULTIPLIER = 100.0
    private const val MIN_DELTA_METERS = 0.5
    private const val MIN_POINTS_REQUIRED = 2

    data class RawGpxPoint(
        val latitude: Double,
        val longitude: Double,
        val elevationMeters: Double?
    )

    private class GpxSaxHandler : DefaultHandler() {
        var parsedName: String? = null
        val trkPoints = mutableListOf<RawGpxPoint>()
        val rtePoints = mutableListOf<RawGpxPoint>()

        private val textBuilder = StringBuilder()
        private var currentLat: Double? = null
        private var currentLon: Double? = null
        private var currentEle: Double? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            textBuilder.setLength(0)
            when (qName) {
                "trkpt", "rtept" -> extractCoordinates(qName, attributes)
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            textBuilder.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName) {
                "name" -> if (parsedName == null) {
                    parsedName = textBuilder.toString().trim().takeIf { it.isNotEmpty() }
                }
                "ele" -> {
                    currentEle = textBuilder.toString().trim().toDoubleOrNull()
                }
                "trkpt" -> commitPoint(trkPoints)
                "rtept" -> commitPoint(rtePoints)
            }
        }

        private fun extractCoordinates(tagName: String, attributes: Attributes) {
            val latStr = attributes.getValue("lat")
            val lonStr = attributes.getValue("lon")
            val lat = latStr?.toDoubleOrNull()
            val lon = lonStr?.toDoubleOrNull()

            val valid = lat != null && lon != null &&
                lat in MIN_LATITUDE..MAX_LATITUDE &&
                lon in MIN_LONGITUDE..MAX_LONGITUDE

            if (!valid) {
                throw SAXException("Coordinates in <$tagName> out of bounds or invalid: lat=$latStr, lon=$lonStr")
            }

            currentLat = lat
            currentLon = lon
            currentEle = null
        }

        private fun commitPoint(targetList: MutableList<RawGpxPoint>) {
            val lat = currentLat
            val lon = currentLon
            if (lat != null && lon != null) {
                targetList.add(RawGpxPoint(lat, lon, currentEle))
            }
            currentLat = null
            currentLon = null
            currentEle = null
        }
    }

    private fun executeSax(inputStream: InputStream, handler: DefaultHandler) {
        try {
            val factory = SAXParserFactory.newInstance()
            val saxParser = factory.newSAXParser()
            saxParser.parse(inputStream, handler)
        } catch (e: SAXException) {
            throw GpxParseException("Malformed GPX XML or invalid coordinates: ${e.message}", e)
        } catch (e: ParserConfigurationException) {
            throw GpxParseException("Parser configuration error: ${e.message}", e)
        }
    }

    fun parse(
        inputStream: InputStream,
        fallbackName: String = "Unnamed Route",
        sourceType: String = "LOCAL_FILE"
    ): GpxRoute {
        val handler = GpxSaxHandler()
        try {
            executeSax(inputStream, handler)
        } catch (e: IOException) {
            throw GpxParseException("Error reading GPX stream: ${e.message}", e)
        }

        val rawPoints = if (handler.trkPoints.isNotEmpty()) handler.trkPoints else handler.rtePoints
        return buildRouteFromPoints(
            rawPoints = rawPoints,
            name = handler.parsedName ?: fallbackName,
            sourceType = sourceType
        )
    }

    fun buildRouteFromPoints(
        rawPoints: List<RawGpxPoint>,
        name: String,
        sourceType: String = "LOCAL_FILE",
        routeId: String = UUID.randomUUID().toString()
    ): GpxRoute {
        if (rawPoints.size < MIN_POINTS_REQUIRED) {
            throw GpxParseException("Route must contain at least 2 points, found ${rawPoints.size}")
        }

        val computedPoints = computeTrackPoints(rawPoints)
        val totalDistance = computedPoints.last().cumulativeDistanceMeters
        val totalElevationGain = computeTotalElevationGain(computedPoints)
        val estimatedDuration = (
            (totalDistance / FLAT_SPEED_METERS_PER_SECOND) +
            (totalElevationGain * ELEVATION_SECONDS_PER_METER)
        ).roundToLong()

        val detectedClimbs = ClimbDetector.detectClimbs(computedPoints)

        return GpxRoute(
            id = routeId,
            name = name,
            sourceType = sourceType,
            points = computedPoints,
            totalDistanceMeters = totalDistance,
            totalElevationGainMeters = totalElevationGain,
            estimatedDurationSeconds = estimatedDuration,
            climbs = detectedClimbs,
            importedAtEpochMs = System.currentTimeMillis()
        )
    }

    private fun computeTrackPoints(rawPoints: List<RawGpxPoint>): List<GpxTrackPoint> {
        val distances = computeCumulativeDistances(rawPoints)
        val hasAnyElevation = rawPoints.any { it.elevationMeters != null }
        val smoothedElevations = if (hasAnyElevation) {
            smoothElevations(rawPoints, distances)
        } else {
            List(rawPoints.size) { null }
        }

        return rawPoints.indices.map { i ->
            val smoothedEle = smoothedElevations[i]
            val grade = calculateGrade(smoothedElevations, distances, i)
            GpxTrackPoint(
                latitude = rawPoints[i].latitude,
                longitude = rawPoints[i].longitude,
                elevationMeters = smoothedEle ?: rawPoints[i].elevationMeters,
                cumulativeDistanceMeters = distances[i],
                smoothedGradePercent = grade
            )
        }
    }

    private fun computeCumulativeDistances(points: List<RawGpxPoint>): DoubleArray {
        val distances = DoubleArray(points.size)
        var cumulative = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            cumulative += haversineDistanceMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            distances[i] = cumulative
        }
        return distances
    }

    private fun calculateGrade(
        smoothedElevations: List<Double?>,
        distances: DoubleArray,
        index: Int
    ): Float {
        if (index == 0) return 0.0f
        val prevEle = smoothedElevations[index - 1]
        val currEle = smoothedElevations[index]
        val deltaDist = distances[index] - distances[index - 1]

        return if (prevEle != null && currEle != null && deltaDist >= MIN_DELTA_METERS) {
            (((currEle - prevEle) / deltaDist) * PERCENT_MULTIPLIER).toFloat()
        } else {
            0.0f
        }
    }

    private fun smoothElevations(rawPoints: List<RawGpxPoint>, distances: DoubleArray): List<Double?> {
        val size = rawPoints.size
        var left = 0
        var right = 0
        val result = ArrayList<Double?>(size)

        for (i in 0 until size) {
            val currentDist = distances[i]
            val minRange = currentDist - SMOOTHING_RADIUS_METERS
            val maxRange = currentDist + SMOOTHING_RADIUS_METERS

            while (left < i && distances[left] < minRange) {
                left++
            }
            if (right < i) {
                right = i
            }
            while (right + 1 < size && distances[right + 1] <= maxRange) {
                right++
            }

            var sum = 0.0
            var count = 0
            for (j in left..right) {
                val ele = rawPoints[j].elevationMeters
                if (ele != null) {
                    sum += ele
                    count++
                }
            }
            result.add(if (count > 0) sum / count else rawPoints[i].elevationMeters)
        }
        return result
    }

    private fun computeTotalElevationGain(points: List<GpxTrackPoint>): Double {
        var gain = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1].elevationMeters
            val curr = points[i].elevationMeters
            if (prev != null && curr != null && curr > prev) {
                gain += (curr - prev)
            }
        }
        return gain
    }

    fun haversineDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val sinHalfLat = sin(dLat / 2.0)
        val sinHalfLon = sin(dLon / 2.0)
        val a = sinHalfLat * sinHalfLat +
            cos(radLat1) * cos(radLat2) * sinHalfLon * sinHalfLon
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return EARTH_RADIUS_METERS * c
    }
}
