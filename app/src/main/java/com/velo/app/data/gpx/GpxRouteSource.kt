package com.velo.app.data.gpx

import android.content.ContentResolver
import android.net.Uri
import com.velo.app.model.gpx.GpxRoute
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

interface GpxRouteSource {
    val id: String
    val displayName: String
    suspend fun importRoute(uri: Uri): Result<GpxRoute>
}

class LocalUriGpxRouteSource(
    private val contentResolver: ContentResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : GpxRouteSource {

    override val id: String = "LOCAL_URI"
    override val displayName: String = "Local File"

    override suspend fun importRoute(uri: Uri): Result<GpxRoute> = withContext(ioDispatcher) {
        val inputStream = try {
            contentResolver.openInputStream(uri)
        } catch (e: SecurityException) {
            return@withContext Result.failure(e)
        } catch (e: IOException) {
            return@withContext Result.failure(e)
        }

        if (inputStream == null) {
            return@withContext Result.failure(IOException("Failed to open stream for URI: $uri"))
        }

        try {
            inputStream.use { stream ->
                val lastSegment = uri.lastPathSegment?.substringAfterLast('/')
                val fallbackName = lastSegment?.removeSuffix(".gpx")?.ifEmpty { null } ?: "Imported Route"
                val route = GpxParser.parse(stream, fallbackName = fallbackName, sourceType = id)
                Result.success(route)
            }
        } catch (e: GpxParseException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(e)
        }
    }
}
