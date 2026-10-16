package com.velo.app.data.export

import android.content.Context
import android.util.Log
import com.velo.app.model.CompletedRide
import java.io.File
import java.io.IOException

private const val TAG = "RideStorageManager"

class RideStorageManager(private val context: Context) {

    fun saveRideAsGpx(ride: CompletedRide): File? {
        return try {
            val ridesDir = File(context.filesDir, "rides").apply {
                if (!exists()) mkdirs()
            }
            val gpxContent = GpxSerializer.serializeToGpx(ride)
            val file = File(ridesDir, "ride_${ride.id}.gpx")
            file.writeText(gpxContent)
            Log.i(TAG, "Successfully saved ride ${ride.id} to ${file.absolutePath}")
            file
        } catch (e: IOException) {
            Log.e(TAG, "Failed to save ride ${ride.id} as GPX", e)
            null
        }
    }

    fun getSavedRides(): List<File> {
        val ridesDir = File(context.filesDir, "rides")
        if (!ridesDir.exists()) return emptyList()
        return ridesDir.listFiles { file -> file.extension == "gpx" }?.toList() ?: emptyList()
    }
}
