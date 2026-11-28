package com.velo.app.data.export

import com.velo.app.model.CompletedRide
import com.velo.app.model.RecordedLocationPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.TreeMap

/**
 * Serializes a [CompletedRide] into Garmin Training Center XML (`.tcx`) v2 format
 * for both outdoor GPS rides and indoor/stationary rides without GPS trackpoints.
 */
object TcxSerializer {

    private const val MILLIS_PER_SECOND = 1000L
    private const val KMH_TO_MPS = 3.6f

    private val isoFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun serializeToTcx(ride: CompletedRide): String {
        val dateFormat = isoFormat
        val startIso = dateFormat.format(Date(ride.startTimeEpochMs))
        val sb = StringBuilder()

        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append(
            """<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2" """ +
                """xmlns:ns3="http://www.garmin.com/xmlschemas/ActivityExtension/v2" """ +
                """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" """ +
                """xsi:schemaLocation="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2 """ +
                """http://www.garmin.com/xmlschemas/TrainingCenterDatabasev2.xsd">"""
        ).append("\n")
        sb.append("  <Activities>\n")
        sb.append("    <Activity Sport=\"Biking\">\n")
        sb.append("      <Id>").append(startIso).append("</Id>\n")
        sb.append("      <Lap StartTime=\"").append(startIso).append("\">\n")

        appendLapSummary(sb, ride)
        appendTrack(sb, ride, dateFormat)

        sb.append("      </Lap>\n")
        sb.append("      <Notes>").append(GpxSerializer.escapeXml(ride.title)).append("</Notes>\n")
        sb.append("    </Activity>\n")
        sb.append("  </Activities>\n")
        sb.append("</TrainingCenterDatabase>\n")
        return sb.toString()
    }

    private fun appendLapSummary(sb: StringBuilder, ride: CompletedRide) {
        val maxSpeedMps = ride.maxSpeedKmh / KMH_TO_MPS
        sb.append("        <TotalTimeSeconds>")
            .append(String.format(Locale.US, "%.1f", ride.durationSeconds.toDouble()))
            .append("</TotalTimeSeconds>\n")
        sb.append("        <DistanceMeters>")
            .append(String.format(Locale.US, "%.1f", ride.distanceMeters))
            .append("</DistanceMeters>\n")
        sb.append("        <MaximumSpeed>")
            .append(String.format(Locale.US, "%.2f", maxSpeedMps))
            .append("</MaximumSpeed>\n")
        sb.append("        <Calories>0</Calories>\n")

        ride.avgHeartRateBpm?.takeIf { it > 0 }?.let { avgHr ->
            sb.append("        <AverageHeartRateBpm><Value>").append(avgHr).append("</Value></AverageHeartRateBpm>\n")
        }
        ride.maxHeartRateBpm?.takeIf { it > 0 }?.let { maxHr ->
            sb.append("        <MaximumHeartRateBpm><Value>").append(maxHr).append("</Value></MaximumHeartRateBpm>\n")
        }

        sb.append("        <Intensity>Active</Intensity>\n")
        ride.avgCadenceRpm?.takeIf { it > 0 }?.let { avgCad ->
            sb.append("        <Cadence>").append(avgCad).append("</Cadence>\n")
        }
        sb.append("        <TriggerMethod>Manual</TriggerMethod>\n")
    }

    private fun appendTrack(sb: StringBuilder, ride: CompletedRide, dateFormat: SimpleDateFormat) {
        val locationBySec = ride.locationPoints.associateBy { it.timestampEpochMs / MILLIS_PER_SECOND }
        val hrBySec = ride.heartRateSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }
        val cadBySec = ride.cadenceSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }
        val speedBySec = ride.speedSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }
        val powerBySec = ride.powerSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }

        val timestampsBySec = collectOrderedTimestamps(ride)

        sb.append("        <Track>\n")
        for ((sec, exactMs) in timestampsBySec) {
            val pt = locationBySec[sec]
            val hr = hrBySec[sec]
            val cad = cadBySec[sec]
            val speedKmh = speedBySec[sec] ?: pt?.speedMps?.let { it * KMH_TO_MPS }
            val pow = powerBySec[sec]

            appendTrackpoint(
                sb = sb,
                timestampIso = dateFormat.format(Date(exactMs)),
                point = pt,
                telemetry = TrackpointTelemetry(
                    hr = hr,
                    cadence = cad,
                    speedKmh = speedKmh,
                    power = pow
                )
            )
        }
        sb.append("        </Track>\n")
    }

    private fun collectOrderedTimestamps(ride: CompletedRide): TreeMap<Long, Long> {
        val ordered = TreeMap<Long, Long>()
        for (sample in ride.speedSamples) {
            ordered.putIfAbsent(sample.timestampEpochMs / MILLIS_PER_SECOND, sample.timestampEpochMs)
        }
        for (sample in ride.cadenceSamples) {
            ordered.putIfAbsent(sample.timestampEpochMs / MILLIS_PER_SECOND, sample.timestampEpochMs)
        }
        for (sample in ride.powerSamples) {
            ordered.putIfAbsent(sample.timestampEpochMs / MILLIS_PER_SECOND, sample.timestampEpochMs)
        }
        for (sample in ride.heartRateSamples) {
            ordered.putIfAbsent(sample.timestampEpochMs / MILLIS_PER_SECOND, sample.timestampEpochMs)
        }
        for (pt in ride.locationPoints) {
            ordered[pt.timestampEpochMs / MILLIS_PER_SECOND] = pt.timestampEpochMs
        }
        if (ordered.isEmpty()) {
            ordered[ride.startTimeEpochMs / MILLIS_PER_SECOND] = ride.startTimeEpochMs
            if (ride.endTimeEpochMs > ride.startTimeEpochMs) {
                ordered[ride.endTimeEpochMs / MILLIS_PER_SECOND] = ride.endTimeEpochMs
            }
        }
        return ordered
    }

    private data class TrackpointTelemetry(
        val hr: Int?,
        val cadence: Int?,
        val speedKmh: Float?,
        val power: Int?
    )

    private fun appendTrackpoint(
        sb: StringBuilder,
        timestampIso: String,
        point: RecordedLocationPoint?,
        telemetry: TrackpointTelemetry
    ) {
        sb.append("          <Trackpoint>\n")
        sb.append("            <Time>").append(timestampIso).append("</Time>\n")
        if (point != null) {
            sb.append("            <Position>\n")
            sb.append("              <LatitudeDegrees>").append(point.latitude).append("</LatitudeDegrees>\n")
            sb.append("              <LongitudeDegrees>").append(point.longitude).append("</LongitudeDegrees>\n")
            sb.append("            </Position>\n")
            point.altitudeMeters?.let { alt ->
                sb.append("            <AltitudeMeters>")
                    .append(String.format(Locale.US, "%.1f", alt))
                    .append("</AltitudeMeters>\n")
            }
        }
        val hr = telemetry.hr
        if (hr != null && hr > 0) {
            sb.append("            <HeartRateBpm><Value>").append(hr).append("</Value></HeartRateBpm>\n")
        }
        val cadence = telemetry.cadence
        if (cadence != null && cadence > 0) {
            sb.append("            <Cadence>").append(cadence).append("</Cadence>\n")
        }
        appendTpxExtensions(sb, telemetry.speedKmh, telemetry.power)
        sb.append("          </Trackpoint>\n")
    }

    private fun appendTpxExtensions(sb: StringBuilder, speedKmh: Float?, power: Int?) {
        val validSpeed = speedKmh?.takeIf { it >= 0f }
        val validPower = power?.takeIf { it > 0 }
        if (validSpeed == null && validPower == null) return

        sb.append("            <Extensions>\n")
        sb.append("              <ns3:TPX>\n")
        if (validSpeed != null) {
            val mps = validSpeed / KMH_TO_MPS
            sb.append("                <ns3:Speed>")
                .append(String.format(Locale.US, "%.2f", mps))
                .append("</ns3:Speed>\n")
        }
        if (validPower != null) {
            sb.append("                <ns3:Watts>").append(validPower).append("</ns3:Watts>\n")
        }
        sb.append("              </ns3:TPX>\n")
        sb.append("            </Extensions>\n")
    }
}
