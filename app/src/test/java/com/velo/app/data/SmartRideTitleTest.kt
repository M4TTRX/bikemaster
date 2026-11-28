package com.velo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.velo.app.model.gpx.GpxRoute
import com.velo.app.model.gpx.GpxTrackPoint
import com.velo.app.sensors.BleSensorManager
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.WearOsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Calendar

class SmartRideTitleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var repository: DefaultRideRepository

    @Before
    fun setUp() {
        testScope = CoroutineScope(Dispatchers.IO + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("title_test_${System.nanoTime()}.preferences_pb") }
        )
        repository = DefaultRideRepository(
            locationTracker = LocationTracker(),
            bleSensorManager = BleSensorManager(),
            wearOsManager = WearOsManager(scope = testScope),
            settingsRepository = SettingsRepository(dataStore),
            scope = testScope
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun testDeriveTimeOfDayRideTitleCoversAllBuckets() {
        assertEquals("Morning Ride", deriveTimeOfDayRideTitle(epochForHour(5)))
        assertEquals("Morning Ride", deriveTimeOfDayRideTitle(epochForHour(10)))
        assertEquals("Lunch Ride", deriveTimeOfDayRideTitle(epochForHour(11)))
        assertEquals("Lunch Ride", deriveTimeOfDayRideTitle(epochForHour(13)))
        assertEquals("Afternoon Ride", deriveTimeOfDayRideTitle(epochForHour(14)))
        assertEquals("Afternoon Ride", deriveTimeOfDayRideTitle(epochForHour(17)))
        assertEquals("Evening Ride", deriveTimeOfDayRideTitle(epochForHour(18)))
        assertEquals("Evening Ride", deriveTimeOfDayRideTitle(epochForHour(21)))
        assertEquals("Night Ride", deriveTimeOfDayRideTitle(epochForHour(22)))
        assertEquals("Night Ride", deriveTimeOfDayRideTitle(epochForHour(4)))
    }

    @Test
    fun testFinishRideUsesActiveRouteNameWhenPresent() {
        val route = GpxRoute(
            id = "route-1",
            name = "Mont Royal Loop",
            points = listOf(
                GpxTrackPoint(45.50, -73.58),
                GpxTrackPoint(45.51, -73.59, cumulativeDistanceMeters = 1500.0)
            ),
            totalDistanceMeters = 1500.0,
            totalElevationGainMeters = 120.0,
            estimatedDurationSeconds = 300L
        )
        repository.setActiveRoute(route)
        repository.startRide(useSimulator = true)
        repository.finishRide()

        val completed = repository.lastCompletedRide.value
        assertNotNull(completed)
        assertEquals("Mont Royal Loop", completed?.title)
    }

    private fun epochForHour(hourOfDay: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.JUNE)
            set(Calendar.DAY_OF_MONTH, 15)
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
