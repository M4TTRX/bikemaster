package com.velo.app.data.gpx

import android.net.Uri
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DefaultRouteRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = Dispatchers.IO

    private fun createSampleRoute(id: String, name: String): GpxRoute {
        val points = listOf(
            GpxTrackPoint(
                latitude = 45.0,
                longitude = 6.0,
                elevationMeters = 100.0,
                cumulativeDistanceMeters = 0.0
            ),
            GpxTrackPoint(
                latitude = 45.01,
                longitude = 6.01,
                elevationMeters = 150.0,
                cumulativeDistanceMeters = 1000.0
            )
        )
        return GpxRoute(
            id = id,
            name = name,
            sourceType = "TEST",
            points = points,
            totalDistanceMeters = 1000.0,
            totalElevationGainMeters = 50.0,
            estimatedDurationSeconds = 444,
            climbs = emptyList(),
            importedAtEpochMs = System.currentTimeMillis()
        )
    }

    private class FakeRouteSource(val routeToReturn: GpxRoute) : GpxRouteSource {
        override val id: String = "FAKE"
        override val displayName: String = "Fake Source"
        override suspend fun importRoute(uri: Uri): Result<GpxRoute> = Result.success(routeToReturn)
    }

    @Test
    fun saveRoutePersistsFileAndUpdatesSavedRoutes() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val sampleRoute = createSampleRoute("route-1", "Mont Ventoux")
        val repository = DefaultRouteRepository(routesDir, FakeRouteSource(sampleRoute), testDispatcher)

        repository.saveRoute(sampleRoute)

        val file = File(routesDir, "route-1.json")
        assertTrue("JSON route file should exist on disk", file.exists())
        assertEquals(1, repository.savedRoutes.value.size)
        assertEquals("Mont Ventoux", repository.savedRoutes.value.first().name)

        val loaded = repository.getRoute("route-1")
        assertNotNull(loaded)
        assertEquals("route-1", loaded?.id)
        assertEquals(2, loaded?.points?.size)
    }

    @Test
    fun previewAndConfirmFlowTransitionsStateDeterministically() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val sampleRoute = createSampleRoute("route-2", "Col du Tourmalet")
        val repository = DefaultRouteRepository(routesDir, FakeRouteSource(sampleRoute), testDispatcher)

        repository.saveRoute(sampleRoute)
        assertNull(repository.previewRoute.value)
        assertNull(repository.activeRoute.value)

        // Select for preview
        val previewResult = repository.selectSavedRouteForPreview("route-2")
        assertTrue(previewResult.isSuccess)
        assertEquals("Col du Tourmalet", repository.previewRoute.value?.name)
        assertNull(repository.activeRoute.value)

        // Confirm preview -> activeRoute
        repository.confirmPreviewRoute()
        assertNull(repository.previewRoute.value)
        assertEquals("Col du Tourmalet", repository.activeRoute.value?.name)

        // Clear active route
        repository.clearActiveRoute()
        assertNull(repository.activeRoute.value)
    }

    @Test
    fun deleteSavedRouteRemovesFileAndClearsActiveState() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val sampleRoute = createSampleRoute("route-3", "Galibier")
        val repository = DefaultRouteRepository(routesDir, FakeRouteSource(sampleRoute), testDispatcher)

        repository.saveRoute(sampleRoute)
        repository.selectSavedRouteForPreview("route-3")
        repository.confirmPreviewRoute()
        assertEquals("Galibier", repository.activeRoute.value?.name)

        repository.deleteSavedRoute("route-3")

        val file = File(routesDir, "route-3.json")
        assertFalse("Route file should be deleted", file.exists())
        assertTrue("Saved routes should be empty", repository.savedRoutes.value.isEmpty())
        assertNull("Active route should be cleared when deleted", repository.activeRoute.value)
    }

    @Test
    fun activeRouteIsPersistedAndRestoredAcrossRepositoryInstances() = runBlocking {
        val routesDir = tempFolder.newFolder("routes")
        val sampleRoute = createSampleRoute("route-persist", "Alpe d'Huez")
        val repo1 = DefaultRouteRepository(routesDir, FakeRouteSource(sampleRoute), testDispatcher)

        repo1.saveRoute(sampleRoute)
        repo1.selectSavedRouteForPreview("route-persist")
        repo1.confirmPreviewRoute()
        // Wait briefly for IO persistence
        kotlinx.coroutines.delay(100)

        // Simulate process death by creating a fresh repository on the same routesDir
        val repo2 = DefaultRouteRepository(routesDir, FakeRouteSource(sampleRoute), testDispatcher)
        kotlinx.coroutines.delay(100)
        assertEquals("route-persist", repo2.activeRoute.value?.id)
        assertEquals("Alpe d'Huez", repo2.activeRoute.value?.name)

        // Clearing active route also clears persisted state
        repo2.clearActiveRoute()
        kotlinx.coroutines.delay(100)
        val repo3 = DefaultRouteRepository(routesDir, FakeRouteSource(sampleRoute), testDispatcher)
        kotlinx.coroutines.delay(100)
        assertNull(repo3.activeRoute.value)
    }
}
