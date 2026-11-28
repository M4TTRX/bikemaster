package com.velo.app.data.export

import android.util.Log
import com.velo.app.data.gpx.GpxParser
import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.TimedSample
import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.EnumMap
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

private const val TAG = "RecordedGpxRideParser"

/**
 * Streaming SAX parser that reconstructs a [CompletedRide] from a recorded Velo `.gpx` file,
 * supporting legacy GPX-only ride files that lack a `.json` companion.
 */
object RecordedGpxRideParser {

    private const val MILLIS_PER_SECOND = 1000L
    private const val KMH_TO_MPS = 3.6f
    private const val MAX_HR_SAMPLE_GAP_SEC = 10L
    private const val DEFAULT_RIDE_TITLE = "Velo Ride"
    private const val MIN_LAT = -90.0
    private const val MAX_LAT = 90.0
    private const val MIN_LON = -180.0
    private const val MAX_LON = 180.0

    fun parse(file: File, rideId: String? = null): CompletedRide? {
        if (!file.exists()) return null
        val resolvedId = rideId ?: file.name.removePrefix("ride_").removeSuffix(".gpx")
        return try {
            file.inputStream().buffered().use { stream ->
                parse(stream, resolvedId)
            }
        } catch (e: IOException) {
            Log.w(TAG, "Failed to open GPX ride file ${file.name}", e)
            null
        }
    }

    fun parse(inputStream: InputStream, rideId: String): CompletedRide? {
        val handler = RecordedGpxHandler()
        return try {
            val factory = SAXParserFactory.newInstance()
            val saxParser = factory.newSAXParser()
            saxParser.parse(inputStream, handler)
            buildCompletedRide(rideId, handler)
        } catch (e: SAXException) {
            Log.w(TAG, "Malformed GPX ride XML for rideId=$rideId", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "IO error parsing GPX ride for rideId=$rideId", e)
            null
        } catch (e: ParserConfigurationException) {
            Log.w(TAG, "SAX parser configuration error for rideId=$rideId", e)
            null
        }
    }

    private data class TrackStats(
        val distanceMeters: Double,
        val elevationGainMeters: Float,
        val maxDerivedSpeedKmh: Float
    )

    private fun buildCompletedRide(rideId: String, handler: RecordedGpxHandler): CompletedRide? {
        val points = handler.locationPoints
        if (points.isEmpty()) return null

        val startTime = points.first().timestampEpochMs.takeIf { it > 0L } ?: handler.metadataTimeMs ?: 0L
        val endTime = points.last().timestampEpochMs.takeIf { it >= startTime } ?: startTime
        val durationSeconds = ((endTime - startTime) / MILLIS_PER_SECOND).coerceAtLeast(0L)
        val stats = computeTrackStats(points)

        val speedSamples = handler.speedSamples
        val avgSpeedKmh = computeAvgSpeedKmh(durationSeconds, stats.distanceMeters, speedSamples)
        val maxSpeedKmh = speedSamples.maxOfOrNull { it.value } ?: stats.maxDerivedSpeedKmh

        val hrSamples = handler.heartRateSamples
        val cadSamples = handler.cadenceSamples
        val powSamples = handler.powerSamples

        return CompletedRide(
            id = rideId,
            title = handler.metadataName ?: handler.trackName ?: DEFAULT_RIDE_TITLE,
            startTimeEpochMs = startTime,
            endTimeEpochMs = endTime,
            durationSeconds = durationSeconds,
            distanceMeters = stats.distanceMeters,
            avgSpeedKmh = avgSpeedKmh,
            maxSpeedKmh = maxSpeedKmh,
            avgCadenceRpm = averagePositiveInt(cadSamples),
            maxCadenceRpm = maxPositiveInt(cadSamples),
            avgPowerWatts = averagePositiveInt(powSamples),
            maxPowerWatts = maxPositiveInt(powSamples),
            elevationGainMeters = stats.elevationGainMeters,
            avgHeartRateBpm = averagePositiveInt(hrSamples),
            maxHeartRateBpm = maxPositiveInt(hrSamples),
            heartRateZoneDurationsSeconds = computeHrZoneDurations(hrSamples),
            locationPoints = points,
            speedSamples = speedSamples,
            cadenceSamples = cadSamples,
            powerSamples = powSamples,
            heartRateSamples = hrSamples
        )
    }

    private fun computeTrackStats(points: List<RecordedLocationPoint>): TrackStats {
        var totalDistance = 0.0
        var elevationGain = 0.0f
        var maxDerivedSpeedKmh = 0f

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val segDist = GpxParser.haversineDistanceMeters(
                prev.latitude,
                prev.longitude,
                curr.latitude,
                curr.longitude
            )
            totalDistance += segDist
            val prevAlt = prev.altitudeMeters
            val currAlt = curr.altitudeMeters
            if (prevAlt != null && currAlt != null && currAlt > prevAlt) {
                elevationGain += (currAlt - prevAlt).toFloat()
            }
            val dtSec = (curr.timestampEpochMs - prev.timestampEpochMs).toDouble() / MILLIS_PER_SECOND
            if (dtSec > 0.0) {
                val segSpeedKmh = ((segDist / dtSec) * KMH_TO_MPS).toFloat()
                if (segSpeedKmh > maxDerivedSpeedKmh) maxDerivedSpeedKmh = segSpeedKmh
            }
        }
        return TrackStats(totalDistance, elevationGain, maxDerivedSpeedKmh)
    }

    private fun computeAvgSpeedKmh(
        durationSeconds: Long,
        totalDistanceMeters: Double,
        speedSamples: List<TimedSample<Float>>
    ): Float {
        return when {
            durationSeconds > 0L && totalDistanceMeters > 0.0 ->
                ((totalDistanceMeters / durationSeconds.toDouble()) * KMH_TO_MPS).toFloat()
            speedSamples.isNotEmpty() ->
                speedSamples.map { it.value }.average().toFloat()
            else -> 0f
        }
    }

    private fun averagePositiveInt(samples: List<TimedSample<Int>>): Int? {
        val positive = samples.map { it.value }.filter { it > 0 }
        return if (positive.isNotEmpty()) positive.average().toInt() else null
    }

    private fun maxPositiveInt(samples: List<TimedSample<Int>>): Int? {
        return samples.maxOfOrNull { it.value }?.takeIf { it > 0 }
    }

    private fun computeHrZoneDurations(hrSamples: List<TimedSample<Int>>): Map<HeartRateZone, Long> {
        if (hrSamples.isEmpty()) return emptyMap()
        val durations = EnumMap<HeartRateZone, Long>(HeartRateZone::class.java)
        for (zone in HeartRateZone.entries) {
            durations[zone] = 0L
        }
        for (i in hrSamples.indices) {
            val sample = hrSamples[i]
            val zone = HeartRateZone.fromBpm(sample.value) ?: continue
            val deltaSec = if (i == 0) {
                1L
            } else {
                ((sample.timestampEpochMs - hrSamples[i - 1].timestampEpochMs) / MILLIS_PER_SECOND)
                    .coerceIn(1L, MAX_HR_SAMPLE_GAP_SEC)
            }
            durations[zone] = (durations[zone] ?: 0L) + deltaSec
        }
        return durations
    }

    private class RecordedGpxHandler : DefaultHandler() {
        var metadataName: String? = null
        var metadataTimeMs: Long? = null
        var trackName: String? = null

        val locationPoints = mutableListOf<RecordedLocationPoint>()
        val speedSamples = mutableListOf<TimedSample<Float>>()
        val cadenceSamples = mutableListOf<TimedSample<Int>>()
        val powerSamples = mutableListOf<TimedSample<Int>>()
        val heartRateSamples = mutableListOf<TimedSample<Int>>()

        private val textBuilder = StringBuilder()
        private var inMetadata = false
        private var inTrkpt = false

        private var curLat: Double? = null
        private var curLon: Double? = null
        private var curEle: Double? = null
        private var curTimeMs: Long? = null
        private var curSpeedMps: Float? = null
        private var curHr: Int? = null
        private var curCad: Int? = null
        private var curPower: Int? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            textBuilder.setLength(0)
            when (qName) {
                "metadata" -> inMetadata = true
                "trkpt" -> beginTrkpt(attributes)
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            textBuilder.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val text = textBuilder.toString().trim()
            when (qName) {
                "metadata" -> inMetadata = false
                "name" -> handleName(text)
                "time" -> handleTime(text)
                "trkpt" -> commitTrkpt()
                else -> if (inTrkpt) handleTrackpointTag(qName, text)
            }
        }

        private fun handleTrackpointTag(qName: String, text: String) {
            when (qName) {
                "ele" -> curEle = text.toDoubleOrNull()
                "gpxtpx:hr", "hr" -> curHr = text.toIntOrNull()
                "gpxtpx:cad", "cad" -> curCad = text.toIntOrNull()
                "gpxtpx:speed", "speed" -> curSpeedMps = text.toFloatOrNull()
                "power" -> curPower = text.toIntOrNull()
            }
        }

        private fun handleName(text: String) {
            if (text.isEmpty()) return
            if (inMetadata && metadataName == null) {
                metadataName = text
            } else if (!inMetadata && !inTrkpt && trackName == null) {
                trackName = text
            }
        }

        private fun handleTime(text: String) {
            val parsedMs = parseIsoTimestampMs(text) ?: return
            if (inTrkpt) {
                curTimeMs = parsedMs
            } else if (inMetadata && metadataTimeMs == null) {
                metadataTimeMs = parsedMs
            }
        }

        private fun beginTrkpt(attributes: Attributes) {
            val lat = attributes.getValue("lat")?.toDoubleOrNull()
            val lon = attributes.getValue("lon")?.toDoubleOrNull()
            val valid = lat != null && lon != null && lat in MIN_LAT..MAX_LAT && lon in MIN_LON..MAX_LON
            inTrkpt = true
            curLat = if (valid) lat else null
            curLon = if (valid) lon else null
            curEle = null
            curTimeMs = null
            curSpeedMps = null
            curHr = null
            curCad = null
            curPower = null
        }

        private fun commitTrkpt() {
            val lat = curLat
            val lon = curLon
            if (lat != null && lon != null) {
                val ts = curTimeMs ?: metadataTimeMs ?: 0L
                locationPoints.add(
                    RecordedLocationPoint(
                        timestampEpochMs = ts,
                        latitude = lat,
                        longitude = lon,
                        altitudeMeters = curEle,
                        speedMps = curSpeedMps
                    )
                )
                curSpeedMps?.takeIf { it >= 0f }?.let { mps ->
                    speedSamples.add(TimedSample(ts, mps * KMH_TO_MPS))
                }
                curHr?.takeIf { it > 0 }?.let { hr ->
                    heartRateSamples.add(TimedSample(ts, hr))
                }
                curCad?.takeIf { it > 0 }?.let { cad ->
                    cadenceSamples.add(TimedSample(ts, cad))
                }
                curPower?.takeIf { it > 0 }?.let { pow ->
                    powerSamples.add(TimedSample(ts, pow))
                }
            }
            inTrkpt = false
        }

        private fun parseIsoTimestampMs(raw: String): Long? {
            if (raw.isEmpty()) return null
            return try {
                Instant.parse(raw).toEpochMilli()
            } catch (_: DateTimeParseException) {
                try {
                    OffsetDateTime.parse(raw).toInstant().toEpochMilli()
                } catch (e: DateTimeParseException) {
                    Log.w(TAG, "Ignoring malformed GPX timestamp: $raw", e)
                    null
                }
            }
        }
    }
}
