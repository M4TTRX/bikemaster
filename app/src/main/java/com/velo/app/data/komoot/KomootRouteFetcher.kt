package com.velo.app.data.komoot

import android.util.Log
import com.velo.app.data.gpx.GpxParseException
import com.velo.app.model.gpx.GpxRoute
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

private const val TAG = "KomootRouteFetcher"

interface KomootRouteFetcher {
    suspend fun fetchRoute(tourId: String, shareToken: String?): Result<GpxRoute>
}

class DefaultKomootRouteFetcher(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val urlOpener: (URL) -> HttpURLConnection = { url -> url.openConnection() as HttpURLConnection }
) : KomootRouteFetcher {

    override suspend fun fetchRoute(tourId: String, shareToken: String?): Result<GpxRoute> = withContext(ioDispatcher) {
        var connection: HttpURLConnection? = null
        try {
            val endpointUrl = buildEndpointUrl(tourId, shareToken)
            connection = urlOpener(URL(endpointUrl))
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/hal+json, application/json")
            connection.setRequestProperty("User-Agent", "Velo/1.0 (Android Bike Computer)")
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS

            val responseCode = connection.responseCode
            if (responseCode in HTTP_OK_RANGE) {
                val jsonString = connection.inputStream.bufferedReader().use { it.readText() }
                val route = KomootTourParser.parseJson(jsonString, tourId)
                Result.success(route)
            } else {
                val rawError = connection.errorStream?.bufferedReader()?.use { it.readText() }?.trim().orEmpty()
                val errorMsg = buildErrorMessage(responseCode, tourId, rawError)
                Result.failure(IOException(errorMsg))
            }
        } catch (e: IOException) {
            Log.w(TAG, "Network or I/O failure fetching Komoot tour #$tourId", e)
            Result.failure(e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid tour data or parameters for Komoot tour #$tourId", e)
            Result.failure(e)
        } catch (e: SerializationException) {
            Log.w(TAG, "JSON serialization error decoding Komoot tour #$tourId", e)
            Result.failure(e)
        } catch (e: GpxParseException) {
            Log.w(TAG, "GPX parsing failure for Komoot tour #$tourId", e)
            Result.failure(e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Security permission failure accessing network for Komoot tour #$tourId", e)
            Result.failure(e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Illegal connection state for Komoot tour #$tourId", e)
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildErrorMessage(responseCode: Int, tourId: String, rawError: String): String {
        val cleanTourId = tourId.trim().removePrefix("tour/").removePrefix("#").trim()
        val cleanError = if (rawError.startsWith("<") || rawError.length > MAX_ERROR_BODY_LENGTH) {
            ""
        } else {
            rawError
        }
        return when (responseCode) {
            HTTP_NOT_FOUND -> "Komoot tour #$cleanTourId not found. Verify tour link or ID."
            HTTP_UNAUTHORIZED, HTTP_FORBIDDEN ->
                "Access denied for Komoot tour #$cleanTourId. " +
                    "If this is a private tour, ensure share_token is included."
            else -> "Komoot API returned HTTP $responseCode" +
                if (cleanError.isNotBlank()) ": $cleanError" else "."
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val MAX_ERROR_BODY_LENGTH = 200
        private val HTTP_OK_RANGE = 200..299

        @Suppress("SwallowedException")
        fun buildEndpointUrl(tourId: String, shareToken: String?): String {
            val cleanTourId = tourId.trim().removePrefix("tour/").removePrefix("#").trim()
            val safeTourId = cleanTourId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "0" }
            val base = "https://api.komoot.de/v007/tours/$safeTourId?_embedded=coordinates"
            return if (!shareToken.isNullOrBlank()) {
                val trimmedToken = shareToken.trim()
                val rawToken = try {
                    URLDecoder.decode(trimmedToken, "UTF-8")
                } catch (e: IllegalArgumentException) {
                    trimmedToken
                }
                val encodedToken = URLEncoder.encode(rawToken, "UTF-8")
                "$base&share_token=$encodedToken"
            } else {
                base
            }
        }
    }
}

