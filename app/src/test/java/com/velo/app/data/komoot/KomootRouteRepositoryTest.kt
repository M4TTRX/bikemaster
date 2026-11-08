package com.velo.app.data.komoot

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.velo.app.data.DefaultRideRepository
import com.velo.app.data.RideRepository
import com.velo.app.data.SettingsRepository
import com.velo.app.data.gpx.DefaultRouteRepository
import com.velo.app.data.gpx.GpxRouteSource
import com.velo.app.model.MetricType
import com.velo.app.model.RideStatus
import com.velo.app.model.RideTelemetry
import com.velo.app.model.SpeedSource
import com.velo.app.model.ThemeMode
import com.velo.app.model.UnitSystem
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import com.velo.app.viewmodel.RideViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class KomootRouteRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = Dispatchers.IO

    private fun createFakeKomootRoute(tourId: String, name: String): GpxRoute {
        val points = listOf(
            GpxTrackPoint(
                latitude = 45.0,
                longitude = 6.0,
                elevationMeters = 500.0,
                cumulativeDistanceMeters = 0.0,
                smoothedGradePercent = 0.0f
            ),
            GpxTrackPoint(
                latitude = 45.01,
                longitude = 6.01,
                elevationMeters = 550.0,
                cumulativeDistanceMeters = 1000.0,
                smoothedGradePercent = 5.0f
            )
        )
        return GpxRoute(
            id = "komoot-$tourId",
            name = name,
            sourceType = "KOMOOT",
            points = points,
            totalDistanceMeters = 1000.0,
            totalElevationGainMeters = 50.0,
            estimatedDurationSeconds = 444,
            climbs = emptyList(),
            importedAtEpochMs = System.currentTimeMillis()
        )
    }

    private class FakeGpxRouteSource : GpxRouteSource {
        override val id: String = "LOCAL_URI"
        override val displayName: String = "Local File"
        override suspend fun importRoute(uri: Uri): Result<GpxRoute> =
            Result.failure(UnsupportedOperationException())
    }

    private class FakeKomootFetcher(
        private val routeToReturn: GpxRoute? = null,
        private val shouldFail: Boolean = false
    ) : KomootRouteFetcher {
        var lastRequestedTourId: String? = null
        var lastRequestedShareToken: String? = null

        override suspend fun fetchRoute(tourId: String, shareToken: String?): Result<GpxRoute> {
            lastRequestedTourId = tourId
            lastRequestedShareToken = shareToken
            return if (shouldFail || routeToReturn == null) {
                Result.failure(IOException("Failed to fetch tour #$tourId"))
            } else {
                Result.success(routeToReturn)
            }
        }
    }

    @Test
    fun importAndPreviewKomootUrlSavesRouteAndPopulatesPreview() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val fakeRoute = createFakeKomootRoute("3353470157", "Col du Galibier Loop")
        val fakeFetcher = FakeKomootFetcher(routeToReturn = fakeRoute)
        val repository = DefaultRouteRepository(
            routesDir = routesDir,
            routeSource = FakeGpxRouteSource(),
            ioDispatcher = testDispatcher,
            komootFetcher = fakeFetcher
        )

        assertNull(repository.previewRoute.value)
        assertEquals(0, repository.savedRoutes.value.size)

        val url = "https://www.komoot.com/tour/3353470157?share_token=secretToken123"
        val result = repository.importAndPreviewKomootUrl(url)

        assertTrue(result.isSuccess)
        assertEquals("3353470157", fakeFetcher.lastRequestedTourId)
        assertEquals("secretToken123", fakeFetcher.lastRequestedShareToken)

        // Verify preview route is populated
        assertNotNull(repository.previewRoute.value)
        assertEquals("komoot-3353470157", repository.previewRoute.value?.id)
        assertEquals("Col du Galibier Loop", repository.previewRoute.value?.name)
        assertEquals("KOMOOT", repository.previewRoute.value?.sourceType)

        // Verify route is saved to disk and savedRoutes is updated
        val file = File(routesDir, "komoot-3353470157.json")
        assertTrue("Route file must exist on disk", file.exists())
        assertEquals(1, repository.savedRoutes.value.size)
        assertEquals("Col du Galibier Loop", repository.savedRoutes.value.first().name)
    }

    @Test
    fun importAndPreviewKomootUrlReturnsFailureOnInvalidUrl() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val fakeFetcher = FakeKomootFetcher()
        val repository = DefaultRouteRepository(
            routesDir = routesDir,
            routeSource = FakeGpxRouteSource(),
            ioDispatcher = testDispatcher,
            komootFetcher = fakeFetcher
        )

        val result = repository.importAndPreviewKomootUrl("https://strava.com/routes/123")
        assertTrue("Invalid URL should return failure", result.isFailure)
        assertNull("Preview route should remain null", repository.previewRoute.value)
        assertEquals(0, repository.savedRoutes.value.size)
    }

    @Test
    fun importAndPreviewKomootUrlReturnsFailureWhenFetcherFails() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val fakeFetcher = FakeKomootFetcher(shouldFail = true)
        val repository = DefaultRouteRepository(
            routesDir = routesDir,
            routeSource = FakeGpxRouteSource(),
            ioDispatcher = testDispatcher,
            komootFetcher = fakeFetcher
        )

        val result = repository.importAndPreviewKomootUrl("https://komoot.de/tour/998877")
        assertTrue("Failed fetcher should return failure", result.isFailure)
        assertNull(repository.previewRoute.value)
    }

    @Test
    fun rideViewModelImportKomootRouteSuccessPopulatesPreviewRoute() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val fakeRoute = createFakeKomootRoute("3353470157", "Col du Lautaret")
        val fakeFetcher = FakeKomootFetcher(routeToReturn = fakeRoute)
        val routeRepository = DefaultRouteRepository(
            routesDir = routesDir,
            routeSource = FakeGpxRouteSource(),
            ioDispatcher = testDispatcher,
            komootFetcher = fakeFetcher
        )

        val testScope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings_${System.nanoTime()}.preferences_pb") }
        )
        val settingsRepository = SettingsRepository(dataStore)
        val rideRepository = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(),
            wearOsManager = WearOsManager(scope = testScope),
            settingsRepository = settingsRepository,
            scope = testScope
        )

        val viewModel = RideViewModel(
            application = Application(),
            settingsRepository = settingsRepository,
            rideRepository = rideRepository,
            routeRepository = routeRepository
        )

        assertNull(viewModel.previewRoute.value)

        val result = viewModel.importKomootRoute("https://www.komoot.com/tour/3353470157?share_token=abc")
        assertTrue(result.isSuccess)

        assertNotNull(viewModel.previewRoute.value)
        assertEquals("komoot-3353470157", viewModel.previewRoute.value?.id)
        assertEquals("Col du Lautaret", viewModel.previewRoute.value?.name)
        assertEquals(1, viewModel.savedRoutes.value.size)

        testScope.cancel()
    }

    @Test
    fun rideViewModelImportKomootRouteFailureReportsError() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val fakeFetcher = FakeKomootFetcher(shouldFail = true)
        val routeRepository = DefaultRouteRepository(
            routesDir = routesDir,
            routeSource = FakeGpxRouteSource(),
            ioDispatcher = testDispatcher,
            komootFetcher = fakeFetcher
        )

        val testScope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings_${System.nanoTime()}.preferences_pb") }
        )
        val settingsRepository = SettingsRepository(dataStore)
        val rideRepository = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(),
            wearOsManager = WearOsManager(scope = testScope),
            settingsRepository = settingsRepository,
            scope = testScope
        )

        val viewModel = RideViewModel(
            application = Application(),
            settingsRepository = settingsRepository,
            rideRepository = rideRepository,
            routeRepository = routeRepository
        )

        assertNull(viewModel.errorMessage.value)
        assertNull(viewModel.previewRoute.value)

        val result = viewModel.importKomootRoute("invalid-url")
        assertTrue(result.isFailure)
        assertNull(viewModel.previewRoute.value)
        assertNotNull(viewModel.errorMessage.value)

        testScope.cancel()
    }
}
