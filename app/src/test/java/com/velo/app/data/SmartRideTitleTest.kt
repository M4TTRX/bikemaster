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
import org.junit.Assert.assertTrue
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

    @Test
    fun testSmartRideTitleReflectsRideDistanceElevationAndSpeedAccurately() {
        val saturdayMorning = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 28) // Saturday
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val epicTitle = deriveSmartRideTitle(
            startTimeEpochMs = saturdayMorning,
            distanceMeters = 95_000.0,
            durationSeconds = 12_000L,
            elevationGainMeters = 450f,
            avgSpeedKmh = 28.5f
        )
        assertTrue(
            "Expected epic/long ride title, got: $epicTitle",
            epicTitle.contains("Epic") || epicTitle.contains("Long") ||
                epicTitle.contains("Endurance") || epicTitle.contains("Big")
        )

        val hillyTitle = deriveSmartRideTitle(
            startTimeEpochMs = saturdayMorning,
            distanceMeters = 40_000.0,
            durationSeconds = 5_400L,
            elevationGainMeters = 1_200f,
            avgSpeedKmh = 22f
        )
        assertTrue(
            "Expected climbing/hilly title, got: $hillyTitle",
            hillyTitle.contains("Climbing") || hillyTitle.contains("Hilly") ||
                hillyTitle.contains("Mountain") || hillyTitle.contains("Elevation")
        )

        val shortTitle = deriveSmartRideTitle(
            startTimeEpochMs = saturdayMorning,
            distanceMeters = 6_000.0,
            durationSeconds = 900L,
            elevationGainMeters = 30f,
            avgSpeedKmh = 24f
        )
        assertTrue(
            "Expected short/quick/easy/brief title, got: $shortTitle",
            shortTitle.contains("Short") || shortTitle.contains("Quick") ||
                shortTitle.contains("Easy") || shortTitle.contains("Brief")
        )
    }

    @Test
    fun testSmartRideTitleCoversFastAndStandardRides() {
        val saturdayMorning = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 28)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val fastTitle = deriveSmartRideTitle(
            startTimeEpochMs = saturdayMorning,
            distanceMeters = 35_000.0,
            durationSeconds = 3_600L,
            elevationGainMeters = 200f,
            avgSpeedKmh = 35f
        )
        assertTrue(
            "Expected fast/tempo/brisk title, got: $fastTitle",
            fastTitle.contains("Fast") || fastTitle.contains("Tempo") ||
                fastTitle.contains("Brisk")
        )

        val standardTitle = deriveSmartRideTitle(
            startTimeEpochMs = saturdayMorning,
            distanceMeters = 30_000.0,
            durationSeconds = 4_500L,
            elevationGainMeters = 250f,
            avgSpeedKmh = 24f
        )
        assertTrue(
            "Expected standard Saturday/Morning title, got: $standardTitle",
            standardTitle.contains("Saturday") || standardTitle.contains("Morning")
        )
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
