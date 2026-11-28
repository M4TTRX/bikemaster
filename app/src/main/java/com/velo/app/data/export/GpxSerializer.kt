package com.velo.app.data.export

import com.velo.app.model.CompletedRide
import com.velo.app.model.RecordedLocationPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Serializes a [CompletedRide] into standard GPX 1.1 format with Garmin
 * TrackPointExtension v1 elements for heart rate, cadence, and speed,
 * plus Strava-compatible `<power>` extensions.
 */
object GpxSerializer {

    private const val MILLIS_PER_SECOND = 1000L
    private const val KMH_TO_MPS = 3.6f

    private val isoFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun serializeToGpx(ride: CompletedRide): String {
        val dateFormat = isoFormat
        val sb = StringBuilder()
        appendHeader(sb, ride, dateFormat)

        val hrBySec = ride.heartRateSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }
        val cadBySec = ride.cadenceSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }
        val speedBySec = ride.speedSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }
        val powerBySec = ride.powerSamples.associate { (it.timestampEpochMs / MILLIS_PER_SECOND) to it.value }

        for (pt in ride.locationPoints) {
            val sec = pt.timestampEpochMs / MILLIS_PER_SECOND
            val speedKmh = speedBySec[sec] ?: pt.speedMps?.let { it * KMH_TO_MPS }
            appendTrackpoint(
                sb = sb,
                pt = pt,
                timestampIso = dateFormat.format(Date(pt.timestampEpochMs)),
                telemetry = TrackpointTelemetry(
                    hr = hrBySec[sec],
                    cad = cadBySec[sec],
                    speedKmh = speedKmh,
                    power = powerBySec[sec]
                )
            )
        }

        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    private fun appendHeader(sb: StringBuilder, ride: CompletedRide, dateFormat: SimpleDateFormat) {
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append(
            """<gpx version="1.1" creator="Velo Cycling Computer" """ +
                """xmlns="http://www.topografix.com/GPX/1/1" """ +
                """xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1" """ +
                """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" """ +
                """xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd """ +
                """http://www.garmin.com/xmlschemas/TrackPointExtension/v1 """ +
                """http://www.garmin.com/xmlschemas/TrackPointExtensionv1.xsd">"""
        ).append("\n")

        sb.append("  <metadata>\n")
        sb.append("    <name>").append(escapeXml(ride.title)).append("</name>\n")
        sb.append("    <time>").append(dateFormat.format(Date(ride.startTimeEpochMs))).append("</time>\n")
        sb.append("  </metadata>\n")

        sb.append("  <trk>\n")
        sb.append("    <name>").append(escapeXml(ride.title)).append("</name>\n")
        sb.append("    <type>Cycling</type>\n")
        sb.append("    <trkseg>\n")
    }

    private data class TrackpointTelemetry(
        val hr: Int?,
        val cad: Int?,
        val speedKmh: Float?,
        val power: Int?
    )

    private fun appendTrackpoint(
        sb: StringBuilder,
        pt: RecordedLocationPoint,
        timestampIso: String,
        telemetry: TrackpointTelemetry
    ) {
        sb.append("      <trkpt lat=\"")
            .append(pt.latitude)
            .append("\" lon=\"")
            .append(pt.longitude)
            .append("\">\n")
        if (pt.altitudeMeters != null) {
            val eleStr = String.format(Locale.US, "%.1f", pt.altitudeMeters)
            sb.append("        <ele>").append(eleStr).append("</ele>\n")
        }
        sb.append("        <time>").append(timestampIso).append("</time>\n")
        appendExtensions(sb, telemetry.hr, telemetry.cad, telemetry.speedKmh, telemetry.power)
        sb.append("      </trkpt>\n")
    }

    private fun appendExtensions(
        sb: StringBuilder,
        hr: Int?,
        cad: Int?,
        speedKmh: Float?,
        power: Int?
    ) {
        val hasTpx = hr != null || cad != null || speedKmh != null
        val hasPower = power != null && power > 0
        if (!hasTpx && !hasPower) return

        sb.append("        <extensions>\n")
        if (hasTpx) {
            sb.append("          <gpxtpx:TrackPointExtension>\n")
            if (speedKmh != null && speedKmh >= 0f) {
                val mps = speedKmh / KMH_TO_MPS
                val spdStr = String.format(Locale.US, "%.2f", mps)
                sb.append("            <gpxtpx:speed>").append(spdStr).append("</gpxtpx:speed>\n")
            }
            if (hr != null && hr > 0) {
                sb.append("            <gpxtpx:hr>").append(hr).append("</gpxtpx:hr>\n")
            }
            if (cad != null && cad > 0) {
                sb.append("            <gpxtpx:cad>").append(cad).append("</gpxtpx:cad>\n")
            }
            sb.append("          </gpxtpx:TrackPointExtension>\n")
        }
        if (hasPower) {
            sb.append("          <power>").append(power).append("</power>\n")
        }
        sb.append("        </extensions>\n")
    }

    internal fun escapeXml(input: String): String {
        return input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
