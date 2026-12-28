@file:Suppress("TooManyFunctions")

package com.velo.app.data.gpx

import android.net.Uri
import android.util.Log
import com.velo.app.data.komoot.DefaultKomootRouteFetcher
import com.velo.app.data.komoot.KomootRouteFetcher
import com.velo.app.data.komoot.KomootUrlParser
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxRouteSummary
import com.velo.app.model.gpx.toSummary
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

private const val TAG = "RouteRepository"

interface RouteRepository {
    val savedRoutes: StateFlow<List<GpxRouteSummary>>
    val previewRoute: StateFlow<GpxRoute?>
    val activeRoute: StateFlow<GpxRoute?>

    suspend fun importAndPreviewRoute(uri: Uri): Result<GpxRoute>
    suspend fun importAndPreviewKomootUrl(urlOrText: String): Result<GpxRoute>
    suspend fun saveRoute(route: GpxRoute): Result<Unit>
    suspend fun selectSavedRouteForPreview(routeId: String): Result<GpxRoute>
    fun setPreviewRoute(route: GpxRoute?)
    fun confirmPreviewRoute()
    fun cancelPreview()
    fun clearActiveRoute()
    suspend fun deleteSavedRoute(routeId: String)
    suspend fun getRoute(routeId: String): GpxRoute?
    suspend fun loadSavedRoutes()
}

class DefaultRouteRepository(
    routesDir: File,
    private val routeSource: GpxRouteSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val komootFetcher: KomootRouteFetcher = DefaultKomootRouteFetcher(ioDispatcher = ioDispatcher),
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) : RouteRepository {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val storage = RouteDiskStorage(routesDir)

    private val _savedRoutes = MutableStateFlow<List<GpxRouteSummary>>(emptyList())
    override val savedRoutes: StateFlow<List<GpxRouteSummary>> = _savedRoutes.asStateFlow()

    private val _previewRoute = MutableStateFlow<GpxRoute?>(null)
    override val previewRoute: StateFlow<GpxRoute?> = _previewRoute.asStateFlow()

    private val _activeRoute = MutableStateFlow<GpxRoute?>(null)
    override val activeRoute: StateFlow<GpxRoute?> = _activeRoute.asStateFlow()

    init {
        scope.launch {
            loadSavedRoutes()
            restoreActiveRoute()
        }
    }

    private suspend fun restoreActiveRoute() = withContext(ioDispatcher) {
        val activeId = storage.readActiveRouteId() ?: return@withContext
        val restored = storage.readRoute(activeId)
        if (restored != null) {
            if (_activeRoute.value == null) {
                _activeRoute.value = restored
            }
        } else {
            storage.saveActiveRouteId(null)
        }
    }

    override suspend fun loadSavedRoutes(): Unit = withContext(ioDispatcher) {
        _savedRoutes.value = storage.loadAllSummaries()
    }

    override suspend fun importAndPreviewRoute(uri: Uri): Result<GpxRoute> = withContext(ioDispatcher) {
        val result = routeSource.importRoute(uri)
        result.onSuccess { route ->
            saveRoute(route)
            _previewRoute.value = route
        }.onFailure { error ->
            telemetryLogger.logError(TAG, "Failed to import GPX route", error)
        }
    }

    override suspend fun importAndPreviewKomootUrl(urlOrText: String): Result<GpxRoute> = withContext(ioDispatcher) {
        val tourRef = KomootUrlParser.parse(urlOrText)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Invalid Komoot tour link or text: $urlOrText")
            )
        val result = komootFetcher.fetchRoute(tourRef.tourId, tourRef.shareToken)
        result.onSuccess { route ->
            saveRoute(route)
            _previewRoute.value = route
        }.onFailure { error ->
            telemetryLogger.logError(TAG, "Failed to import Komoot route", error)
        }
    }

    override suspend fun saveRoute(route: GpxRoute): Result<Unit> = withContext(ioDispatcher) {
        val saveResult = storage.writeRoute(route)
        if (saveResult.isSuccess) {
            loadSavedRoutes()
        }
        saveResult
    }

    override suspend fun selectSavedRouteForPreview(routeId: String): Result<GpxRoute> = withContext(ioDispatcher) {
        val route = getRoute(routeId)
        return@withContext if (route != null) {
            _previewRoute.value = route
            Result.success(route)
        } else {
            Result.failure(IllegalArgumentException("Route not found: $routeId"))
        }
    }

    override fun setPreviewRoute(route: GpxRoute?) {
        _previewRoute.value = route
    }

    override fun confirmPreviewRoute() {
        val confirmed = _previewRoute.value
        _activeRoute.value = confirmed
        _previewRoute.value = null
        scope.launch(ioDispatcher) {
            storage.saveActiveRouteId(confirmed?.id)
        }
    }

    override fun cancelPreview() {
        _previewRoute.value = null
    }

    override fun clearActiveRoute() {
        _activeRoute.value = null
        scope.launch(ioDispatcher) {
            storage.saveActiveRouteId(null)
        }
    }

    override suspend fun deleteSavedRoute(routeId: String): Unit = withContext(ioDispatcher) {
        storage.deleteRoute(routeId)
        if (_activeRoute.value?.id == routeId) {
            _activeRoute.value = null
            storage.saveActiveRouteId(null)
        }
        if (_previewRoute.value?.id == routeId) {
            _previewRoute.value = null
        }
        loadSavedRoutes()
    }

    override suspend fun getRoute(routeId: String): GpxRoute? = withContext(ioDispatcher) {
        storage.readRoute(routeId)
    }

    private class RouteDiskStorage(private val routesDir: File) {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

        private val activeRouteFile = File(routesDir, "active_route_id.txt")

        fun readActiveRouteId(): String? {
            return try {
                if (activeRouteFile.exists()) {
                    activeRouteFile.readText().trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            } catch (e: IOException) {
                Log.w(TAG, "Failed to read active route id", e)
                null
            }
        }

        fun saveActiveRouteId(routeId: String?) {
            try {
                if (routeId == null) {
                    if (activeRouteFile.exists()) {
                        activeRouteFile.delete()
                    }
                } else {
                    if (!routesDir.exists()) {
                        routesDir.mkdirs()
                    }
                    activeRouteFile.writeText(routeId)
                }
            } catch (e: IOException) {
                Log.w(TAG, "Failed to persist active route id", e)
            }
        }

        fun loadAllSummaries(): List<GpxRouteSummary> {
            if (!routesDir.exists()) {
                routesDir.mkdirs()
            }
            val summaries = mutableListOf<GpxRouteSummary>()
            val files = routesDir.listFiles { _, name -> name.endsWith(".json") } ?: emptyArray()

            for (file in files) {
                readRouteFromFile(file)?.let { summaries.add(it.toSummary()) }
            }
            return summaries.sortedByDescending { it.importedAtEpochMs }
        }

        fun writeRoute(route: GpxRoute): Result<Unit> {
            return try {
                if (!routesDir.exists()) {
                    routesDir.mkdirs()
                }
                val targetFile = File(routesDir, "${route.id}.json")
                val jsonText = json.encodeToString(GpxRoute.serializer(), route)
                targetFile.writeText(jsonText)
                Result.success(Unit)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to write route ${route.id}", e)
                Result.failure(e)
            } catch (e: SerializationException) {
                Log.w(TAG, "Failed to serialize route ${route.id}", e)
                Result.failure(e)
            }
        }

        fun deleteRoute(routeId: String) {
            val targetFile = File(routesDir, "$routeId.json")
            if (targetFile.exists()) {
                targetFile.delete()
            }
        }

        fun readRoute(routeId: String): GpxRoute? {
            val targetFile = File(routesDir, "$routeId.json")
            return if (targetFile.exists()) readRouteFromFile(targetFile) else null
        }

        private fun readRouteFromFile(file: File): GpxRoute? {
            return try {
                val content = file.readText()
                json.decodeFromString(GpxRoute.serializer(), content)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to read route from ${file.name}", e)
                null
            } catch (e: SerializationException) {
                Log.w(TAG, "Failed to decode route from ${file.name}", e)
                null
            }
        }
    }
}
