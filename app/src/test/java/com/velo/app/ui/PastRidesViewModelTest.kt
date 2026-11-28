package com.velo.app.ui

import android.app.Application
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.velo.app.data.DefaultRideRepository
import com.velo.app.data.SettingsRepository
import com.velo.app.data.export.RideStorageManager
import com.velo.app.data.gpx.DefaultRouteRepository
import com.velo.app.data.gpx.GpxRouteSource
import com.velo.app.model.CompletedRide
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.RideExportFormat
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import com.velo.app.viewmodel.PastRideDetailState
import com.velo.app.viewmodel.PastRideShareState
import com.velo.app.viewmodel.RideViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PastRidesViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun selectShareAndDeletePastRideUpdatesViewModelState() = runBlocking {
        val filesDir = tempFolder.newFolder("files")
        val cacheDir = tempFolder.newFolder("cache")
        val storageContext = object : ContextWrapper(Application()) {
            override fun getFilesDir(): File = filesDir
            override fun getCacheDir(): File = cacheDir
        }
        val rideStorageManager = RideStorageManager(storageContext, Dispatchers.IO)
        val ride = sampleRide()
        assertNotNull(rideStorageManager.saveRideAsGpx(ride))

        val testScope = CoroutineScope(Dispatchers.IO + Job())
        val viewModel = buildViewModel(testScope, rideStorageManager)

        awaitUntil { viewModel.pastRides.value.any { it.id == ride.id } }
        assertEquals(1, viewModel.pastRides.value.size)

        viewModel.onSelectPastRide(ride.id)
        awaitUntil { viewModel.pastRideDetailState.value is PastRideDetailState.Content }
        val detail = viewModel.pastRideDetailState.value as PastRideDetailState.Content
        assertEquals("Col de Porte", detail.ride.title)
        assertNotNull(detail.route)
        assertEquals(3, detail.route?.points?.size)

        viewModel.onOpenPastRideShare(ride.id)
        awaitUntil { viewModel.pastRideShareState.value is PastRideShareState.Ready }
        val shareReady = viewModel.pastRideShareState.value as PastRideShareState.Ready
        assertEquals(RideExportFormat.GPX, shareReady.payload.shareFile.format)
        assertTrue(shareReady.payload.shareFile.file.exists())

        viewModel.onDeletePastRide(ride.id)
        awaitUntil {
            viewModel.pastRideDetailState.value is PastRideDetailState.Closed &&
                viewModel.pastRideShareState.value is PastRideShareState.Closed &&
                viewModel.pastRides.value.isEmpty()
        }

        testScope.cancel()
    }

    private fun sampleRide(): CompletedRide = CompletedRide(
        id = "vm-ride-1",
        title = "Col de Porte",
        startTimeEpochMs = 1_700_000_000_000L,
        endTimeEpochMs = 1_700_003_600_000L,
        durationSeconds = 3600L,
        distanceMeters = 28500.0,
        avgSpeedKmh = 28.5f,
        maxSpeedKmh = 54.0f,
        elevationGainMeters = 920f,
        locationPoints = listOf(
            RecordedLocationPoint(1_700_000_000_000L, 45.20, 5.75, 450.0),
            RecordedLocationPoint(1_700_001_800_000L, 45.25, 5.78, 950.0),
            RecordedLocationPoint(1_700_003_600_000L, 45.29, 5.80, 1370.0)
        )
    )

    private fun buildViewModel(
        testScope: CoroutineScope,
        rideStorageManager: RideStorageManager
    ): RideViewModel {
        val routesDir = tempFolder.newFolder("routes")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("settings_${System.nanoTime()}.preferences_pb") }
        )
        val settingsRepository = SettingsRepository(dataStore)
        val rideRepository = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(),
            wearOsManager = WearOsManager(scope = testScope),
            settingsRepository = settingsRepository,
            scope = testScope
        )
        val routeRepository = DefaultRouteRepository(
            routesDir = routesDir,
            routeSource = object : GpxRouteSource {
                override val id: String = "TEST"
                override val displayName: String = "Test"
                override suspend fun importRoute(uri: android.net.Uri): Result<GpxRoute> {
                    return Result.failure(UnsupportedOperationException("unused"))
                }
            },
            ioDispatcher = Dispatchers.IO
        )
        return RideViewModel(
            application = Application(),
            settingsRepository = settingsRepository,
            rideRepository = rideRepository,
            routeRepository = routeRepository,
            rideStorageManager = rideStorageManager
        )
    }

    private suspend fun awaitUntil(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!predicate()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("Timed out waiting for condition")
            }
            delay(20L)
        }
    }
}
