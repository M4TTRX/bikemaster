package com.velo.app.ui.rides

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.velo.app.model.CompletedRide
import com.velo.app.model.ShareableRideFile
import com.velo.app.model.UnitSystem
import java.io.IOException
import java.util.Locale

private const val TAG = "RideShareLauncher"
private const val STRAVA_UPLOAD_URL = "https://www.strava.com/upload/select"
private const val METERS_PER_KM = 1000.0
private const val KM_TO_MILES = 0.621371
private const val METERS_TO_FEET = 3.28084f
private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L

object RideShareLauncher {

    fun shareActivityFile(
        context: Context,
        shareFile: ShareableRideFile,
        ride: CompletedRide,
        unitSystem: UnitSystem
    ) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareFile.file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = shareFile.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(shareFile.fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_SUBJECT, ride.title)
                putExtra(Intent.EXTRA_TEXT, buildShareSummaryText(ride, unitSystem))
            }
            val chooser = Intent.createChooser(intent, "Share ride").apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "No activity available to share ${shareFile.fileName}", e)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Failed to obtain FileProvider URI for ${shareFile.file.absolutePath}", e)
        }
    }

    fun saveToDownloadsAndOpenStravaWeb(
        context: Context,
        shareFile: ShareableRideFile
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val saved = copyToDownloadsQ(context, shareFile)
            if (saved) {
                Toast.makeText(
                    context,
                    "Saved ${shareFile.fileName} to Downloads — pick it on Strava",
                    Toast.LENGTH_LONG
                ).show()
            }
            saved && openStravaUploadPage(context)
        } else {
            Toast.makeText(
                context,
                "Save the GPX/TCX via Share and upload on strava.com/upload/select",
                Toast.LENGTH_LONG
            ).show()
            openStravaUploadPage(context)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun copyToDownloadsQ(context: Context, shareFile: ShareableRideFile): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, shareFile.fileName)
            put(MediaStore.Downloads.MIME_TYPE, shareFile.mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        var insertedUri: Uri? = null
        var succeeded = false
        try {
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            insertedUri = uri
            if (uri != null && writeFileToUri(resolver, uri, shareFile)) {
                val publishValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, publishValues, null, null)
                succeeded = true
            } else if (uri != null) {
                resolver.delete(uri, null, null)
            }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to copy ${shareFile.fileName} to Downloads", e)
            insertedUri?.let { resolver.delete(it, null, null) }
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission denied saving ${shareFile.fileName} to Downloads", e)
        }
        return succeeded
    }

    private fun writeFileToUri(
        resolver: android.content.ContentResolver,
        uri: Uri,
        shareFile: ShareableRideFile
    ): Boolean {
        return resolver.openOutputStream(uri)?.use { out ->
            shareFile.file.inputStream().use { input -> input.copyTo(out) }
            true
        } ?: false
    }

    private fun openStravaUploadPage(context: Context): Boolean {
        return try {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(STRAVA_UPLOAD_URL)).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(webIntent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "No browser available to open Strava upload page", e)
            false
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission denied opening Strava upload page", e)
            false
        }
    }

    internal fun buildShareSummaryText(ride: CompletedRide, unitSystem: UnitSystem): String {
        val isMetric = unitSystem == UnitSystem.METRIC
        val rawDistKm = ride.distanceMeters / METERS_PER_KM
        val distValue = if (isMetric) rawDistKm else rawDistKm * KM_TO_MILES
        val distUnit = if (isMetric) "km" else "mi"
        val avgSpeedValue = if (isMetric) ride.avgSpeedKmh else ride.avgSpeedKmh * KM_TO_MILES.toFloat()
        val speedUnit = if (isMetric) "km/h" else "mph"
        val elevValue = if (isMetric) {
            ride.elevationGainMeters.toInt()
        } else {
            (ride.elevationGainMeters * METERS_TO_FEET).toInt()
        }
        val elevUnit = if (isMetric) "m" else "ft"

        val durationFormatted = formatDuration(ride.durationSeconds)
        val extras = buildList {
            ride.avgPowerWatts?.takeIf { it > 0 }?.let { add("${it}W avg") }
            ride.avgHeartRateBpm?.takeIf { it > 0 }?.let { add("${it} bpm avg") }
        }
        val suffix = if (extras.isNotEmpty()) ", ${extras.joinToString(", ")}" else ""

        return String.format(
            Locale.US,
            "%s: %.1f %s in %s (%.1f %s avg, %d %s elev%s)",
            ride.title,
            distValue,
            distUnit,
            durationFormatted,
            avgSpeedValue,
            speedUnit,
            elevValue,
            elevUnit,
            suffix
        )
    }

    private fun formatDuration(durationSeconds: Long): String {
        val hours = durationSeconds / SECONDS_PER_HOUR
        val minutes = (durationSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val seconds = durationSeconds % SECONDS_PER_MINUTE
        return if (hours > 0L) {
            String.format(Locale.US, "%dh %02dm", hours, minutes)
        } else {
            String.format(Locale.US, "%dm %02ds", minutes, seconds)
        }
    }
}
