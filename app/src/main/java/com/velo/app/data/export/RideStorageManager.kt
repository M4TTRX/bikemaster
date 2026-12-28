package com.velo.app.data.export

import android.content.Context
import android.util.Log
import com.velo.app.model.CompletedRide
import com.velo.app.model.PastRideSummary
import com.velo.app.model.RideExportFormat
import com.velo.app.model.ShareableRideFile
import com.velo.app.model.toSummary
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "RideStorageManager"
private const val RIDES_DIR_NAME = "rides"
private const val SHARED_RIDES_DIR_NAME = "shared_rides"
private const val RIDE_FILE_PREFIX = "ride_"
private const val MIME_GPX = "application/gpx+xml"
private const val MIME_TCX = "application/vnd.garmin.tcx+xml"
private const val MAX_TITLE_SLUG_LENGTH = 50

class RideStorageManager @JvmOverloads constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _savedRides = MutableStateFlow<List<PastRideSummary>>(emptyList())
    val savedRides: StateFlow<List<PastRideSummary>> = _savedRides.asStateFlow()

    private val legacySummaryCache = ConcurrentHashMap<String, PastRideSummary>()

    private val ridesDir: File?
        get() = context.filesDir?.let { File(it, RIDES_DIR_NAME) }

    suspend fun refreshRides(): Unit = withContext(ioDispatcher) {
        val dir = ridesDir
        if (dir == null || !dir.exists()) {
            legacySummaryCache.clear()
            _savedRides.value = emptyList()
            return@withContext
        }

        val summaries = mutableListOf<PastRideSummary>()
        val seenIds = mutableSetOf<String>()

        val jsonFiles = dir.listFiles { file ->
            file.name.startsWith(RIDE_FILE_PREFIX) && file.extension == "json"
        }.orEmpty()

        for (jsonFile in jsonFiles) {
            val ride = decodeJsonRide(jsonFile) ?: continue
            seenIds.add(ride.id)
            summaries.add(ride.toSummary())
        }

        val gpxFiles = dir.listFiles { file ->
            file.name.startsWith(RIDE_FILE_PREFIX) && file.extension == "gpx"
        }.orEmpty()

        for (gpxFile in gpxFiles) {
            val rideId = extractRideId(gpxFile)
            if (rideId in seenIds) continue
            val cached = legacySummaryCache[rideId]
            val summary = cached ?: RecordedGpxRideParser.parse(gpxFile, rideId)?.toSummary()?.also {
                legacySummaryCache[rideId] = it
            }
            if (summary != null) {
                seenIds.add(summary.id)
                summaries.add(summary)
            }
        }

        _savedRides.value = summaries.sortedByDescending { it.startTimeEpochMs }
    }

    fun saveRideAsGpx(ride: CompletedRide): File? {
        val baseDir = ridesDir ?: return null
        return try {
            val dir = baseDir.apply {
                if (!exists()) mkdirs()
            }
            val jsonFile = File(dir, "$RIDE_FILE_PREFIX${ride.id}.json")
            jsonFile.writeText(json.encodeToString(CompletedRide.serializer(), ride))

            val exportFile = if (ride.locationPoints.isNotEmpty()) {
                File(dir, "$RIDE_FILE_PREFIX${ride.id}.gpx").apply {
                    writeText(GpxSerializer.serializeToGpx(ride))
                }
            } else {
                File(dir, "$RIDE_FILE_PREFIX${ride.id}.tcx").apply {
                    writeText(TcxSerializer.serializeToTcx(ride))
                }
            }

            legacySummaryCache.remove(ride.id)
            val summary = ride.toSummary()
            _savedRides.update { current ->
                (current.filterNot { it.id == ride.id } + summary)
                    .sortedByDescending { it.startTimeEpochMs }
            }
            Log.i(TAG, "Successfully saved ride ${ride.id} to ${exportFile.absolutePath}")
            exportFile
        } catch (e: IOException) {
            Log.e(TAG, "Failed to save ride ${ride.id}", e)
            telemetryLogger.logError(TAG, "Failed to save ride", e)
            null
        } catch (e: SerializationException) {
            Log.e(TAG, "Failed to serialize ride ${ride.id} JSON", e)
            telemetryLogger.logError(TAG, "Failed to serialize ride JSON", e)
            null
        }
    }

    fun getSavedRides(): List<File> {
        val dir = ridesDir?.takeIf { it.exists() } ?: return emptyList()
        return dir.listFiles { file ->
            file.extension == "gpx" || file.extension == "tcx"
        }?.toList() ?: emptyList()
    }

    suspend fun loadCompletedRide(rideId: String): CompletedRide? = withContext(ioDispatcher) {
        val dir = ridesDir ?: return@withContext null
        val jsonFile = File(dir, "$RIDE_FILE_PREFIX$rideId.json")
        if (jsonFile.exists()) {
            decodeJsonRide(jsonFile)?.let { return@withContext it }
        }
        val gpxFile = File(dir, "$RIDE_FILE_PREFIX$rideId.gpx")
        if (gpxFile.exists()) {
            RecordedGpxRideParser.parse(gpxFile, rideId)
        } else {
            null
        }
    }

    suspend fun deleteRide(rideId: String): Boolean = withContext(ioDispatcher) {
        val dir = ridesDir ?: return@withContext false
        val targets = listOf(
            File(dir, "$RIDE_FILE_PREFIX$rideId.json"),
            File(dir, "$RIDE_FILE_PREFIX$rideId.gpx"),
            File(dir, "$RIDE_FILE_PREFIX$rideId.tcx")
        )
        var anyExisted = false
        var allDeleted = true
        for (file in targets) {
            if (file.exists()) {
                anyExisted = true
                if (!file.delete()) {
                    allDeleted = false
                    Log.w(TAG, "Failed to delete ${file.absolutePath}")
                }
            }
        }
        legacySummaryCache.remove(rideId)
        _savedRides.update { current -> current.filterNot { it.id == rideId } }
        anyExisted && allDeleted
    }

    suspend fun prepareShareFile(ride: CompletedRide): ShareableRideFile? = withContext(ioDispatcher) {
        val baseCacheDir = context.cacheDir ?: return@withContext null
        try {
            val sharedDir = File(baseCacheDir, SHARED_RIDES_DIR_NAME).apply {
                if (!exists()) mkdirs()
            }
            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getDefault()
            }
            val dateStr = dateFormat.format(Date(ride.startTimeEpochMs))
            val sanitizedTitle = sanitizeTitleForFilename(ride.title)

            val isGps = ride.locationPoints.isNotEmpty()
            val format = if (isGps) RideExportFormat.GPX else RideExportFormat.TCX
            val ext = if (isGps) "gpx" else "tcx"
            val mimeType = if (isGps) MIME_GPX else MIME_TCX
            val content = if (isGps) {
                GpxSerializer.serializeToGpx(ride)
            } else {
                TcxSerializer.serializeToTcx(ride)
            }

            val fileName = "Velo_${dateStr}_$sanitizedTitle.$ext"
            val targetFile = File(sharedDir, fileName)
            targetFile.writeText(content)
            ShareableRideFile(
                file = targetFile,
                fileName = fileName,
                mimeType = mimeType,
                format = format
            )
        } catch (e: IOException) {
            Log.e(TAG, "Failed to prepare share file for ride ${ride.id}", e)
            telemetryLogger.logError(TAG, "Failed to prepare ride share file", e)
            null
        }
    }

    private fun decodeJsonRide(file: File): CompletedRide? {
        return try {
            json.decodeFromString(CompletedRide.serializer(), file.readText())
        } catch (e: IOException) {
            Log.w(TAG, "Failed to read ride JSON ${file.name}", e)
            telemetryLogger.logWarning(TAG, "Failed to read ride JSON", mapOf("error_type" to e.javaClass.simpleName))
            null
        } catch (e: SerializationException) {
            Log.w(TAG, "Failed to decode ride JSON ${file.name}", e)
            telemetryLogger.logWarning(TAG, "Failed to decode ride JSON", mapOf("error_type" to e.javaClass.simpleName))
            null
        }
    }

    private fun extractRideId(file: File): String {
        return file.name.removePrefix(RIDE_FILE_PREFIX).substringBeforeLast('.')
    }

    private fun sanitizeTitleForFilename(title: String): String {
        val cleaned = title.trim()
            .replace(Regex("[^A-Za-z0-9_-]+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(MAX_TITLE_SLUG_LENGTH)
        return cleaned.ifEmpty { "Ride" }
    }
}
