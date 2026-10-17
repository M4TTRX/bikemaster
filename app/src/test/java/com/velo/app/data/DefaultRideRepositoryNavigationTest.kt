package com.velo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.velo.app.data.gpx.SampleGpxRoutes
import com.velo.app.model.RideTelemetry
import com.velo.app.model.gpx.DynamicTopRowState
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DefaultRideRepositoryNavigationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var repository: DefaultRideRepository

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings_${System.nanoTime()}.preferences_pb") }
        )
        settingsRepository = SettingsRepository(dataStore)
        repository = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(),
            wearOsManager = WearOsManager(scope = testScope),
            settingsRepository = settingsRepository,
            scope = testScope
        )
    }

    @After
    fun tearDown() {
        repository.resetRide()
        testScope.cancel()
    }

    private suspend fun awaitTelemetry(condition: (RideTelemetry) -> Boolean): RideTelemetry {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 3000) {
            val current = repository.telemetry.value
            if (condition(current)) return current
            delay(10)
        }
        return repository.telemetry.value
    }

    @Test
    fun testActiveRouteGeneratesNavigationStateInTelemetry() = runBlocking {
        val route = SampleGpxRoutes.galibierLoop()
        assertNull(repository.telemetry.value.navigationState)

        repository.setActiveRoute(route)
        settingsRepository.setMockSimulatorEnabled(true)

        // Start ride in simulator mode so simulator generates GPS coordinates along route
        repository.startRide(useSimulator = true)

        val telemWithNav = awaitTelemetry { it.navigationState != null }
        assertNotNull("Telemetry should contain navigationState when activeRoute is set", telemWithNav.navigationState)
        assertEquals(route.id, telemWithNav.navigationState?.routeId)
        assertEquals(route.name, telemWithNav.navigationState?.routeName)

        val topRow = telemWithNav.navigationState?.topRowState
        assertNotNull(topRow)
        assertTrue(
            "Top row state must be either InClimb or ApproachHill",
            topRow is DynamicTopRowState.InClimb || topRow is DynamicTopRowState.ApproachHill
        )

        // Clear active route and verify navigationState is reset
        repository.setActiveRoute(null)
        val telemWithoutNav = awaitTelemetry { it.navigationState == null }
        assertNull("Navigation state must be null after clearing route", telemWithoutNav.navigationState)
    }
}
