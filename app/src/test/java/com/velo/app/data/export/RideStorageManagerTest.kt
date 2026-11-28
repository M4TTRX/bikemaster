package com.velo.app.data.export

import android.content.Context
import android.content.ContextWrapper
import com.velo.app.model.CompletedRide
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.RideExportFormat
import com.velo.app.model.TimedSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RideStorageManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testContext: Context
    private lateinit var filesRoot: File
    private lateinit var cacheRoot: File
    private lateinit var manager: RideStorageManager

    @Before
    fun setUp() {
        filesRoot = tempFolder.newFolder("files")
        cacheRoot = tempFolder.newFolder("cache")
        testContext = object : ContextWrapper(null) {
            override fun getFilesDir(): File = filesRoot
            override fun getCacheDir(): File = cacheRoot
        }
        manager = RideStorageManager(testContext, ioDispatcher = Dispatchers.Unconfined)
    }

    @Test
    fun testSaveRefreshLoadShareAndDeleteLifecycle() = runBlocking {
        val olderRide = buildSampleRide(
            id = "older-gps",
            title = "Morning / Hill Loop!",
            startTimeMs = 1700000000000L,
            withGps = true
        )
        val newerIndoorRide = buildSampleRide(
            id = "newer-indoor",
            title = "Evening Trainer",
            startTimeMs = 1700100000000L,
            withGps = false
        )

        val gpxFile = manager.saveRideAsGpx(olderRide)
        val tcxFile = manager.saveRideAsGpx(newerIndoorRide)

        assertNotNull(gpxFile)
        assertEquals("gpx", gpxFile?.extension)
        assertNotNull(tcxFile)
        assertEquals("tcx", tcxFile?.extension)

        assertEquals(2, manager.getSavedRides().size)
        assertEquals(listOf("newer-indoor", "older-gps"), manager.savedRides.value.map { it.id })

        val freshManager = RideStorageManager(testContext, ioDispatcher = Dispatchers.Unconfined)
        freshManager.refreshRides()
        assertEquals(listOf("newer-indoor", "older-gps"), freshManager.savedRides.value.map { it.id })
        assertFalse(freshManager.savedRides.value[0].hasGpsTrack)
        assertTrue(freshManager.savedRides.value[1].hasGpsTrack)

        val loadedOlder = freshManager.loadCompletedRide("older-gps")
        assertNotNull(loadedOlder)
        assertEquals("Morning / Hill Loop!", loadedOlder?.title)
        assertEquals(205, loadedOlder?.avgPowerWatts)

        val shareGps = freshManager.prepareShareFile(olderRide)
        assertNotNull(shareGps)
        assertEquals(RideExportFormat.GPX, shareGps?.format)
        assertEquals("application/gpx+xml", shareGps?.mimeType)
        assertTrue(shareGps?.fileName?.endsWith("_Morning_Hill_Loop.gpx") == true)
        assertTrue(shareGps?.file?.exists() == true)

        val shareTcx = freshManager.prepareShareFile(newerIndoorRide)
        assertNotNull(shareTcx)
        assertEquals(RideExportFormat.TCX, shareTcx?.format)
        assertEquals("application/vnd.garmin.tcx+xml", shareTcx?.mimeType)
        assertTrue(shareTcx?.fileName?.endsWith("_Evening_Trainer.tcx") == true)

        assertTrue(freshManager.deleteRide("older-gps"))
        assertEquals(listOf("newer-indoor"), freshManager.savedRides.value.map { it.id })
        assertNull(freshManager.loadCompletedRide("older-gps"))
        assertFalse(freshManager.deleteRide("non-existent"))
    }

    @Test
    fun testLegacyGpxOnlyFallbackOnRefreshAndLoad() = runBlocking {
        val legacyRide = buildSampleRide(
            id = "legacy-42",
            title = "Legacy Canyon Ride",
            startTimeMs = 1699000000000L,
            withGps = true
        )
        val ridesDir = File(filesRoot, "rides").apply { mkdirs() }
        File(ridesDir, "ride_legacy-42.gpx").writeText(GpxSerializer.serializeToGpx(legacyRide))

        manager.refreshRides()

        val summaries = manager.savedRides.value
        assertEquals(1, summaries.size)
        assertEquals("legacy-42", summaries[0].id)
        assertEquals("Legacy Canyon Ride", summaries[0].title)
        assertTrue(summaries[0].hasGpsTrack)
        assertTrue(summaries[0].sparklinePoints.isNotEmpty())

        val loaded = manager.loadCompletedRide("legacy-42")
        assertNotNull(loaded)
        assertEquals("Legacy Canyon Ride", loaded?.title)
        assertEquals(2, loaded?.locationPoints?.size)
    }

    private fun buildSampleRide(
        id: String,
        title: String,
        startTimeMs: Long,
        withGps: Boolean
    ): CompletedRide {
        val points = if (withGps) {
            listOf(
                RecordedLocationPoint(startTimeMs, 45.50, -73.50, altitudeMeters = 50.0, speedMps = 7.0f),
                RecordedLocationPoint(startTimeMs + 1000L, 45.51, -73.51, altitudeMeters = 55.0, speedMps = 7.5f)
            )
        } else {
            emptyList()
        }
        return CompletedRide(
            id = id,
            title = title,
            startTimeEpochMs = startTimeMs,
            endTimeEpochMs = startTimeMs + 1000L,
            durationSeconds = 1L,
            distanceMeters = 15.0,
            avgSpeedKmh = 26.0f,
            maxSpeedKmh = 27.0f,
            avgPowerWatts = 205,
            avgHeartRateBpm = 142,
            elevationGainMeters = 5.0f,
            locationPoints = points,
            powerSamples = listOf(TimedSample(startTimeMs, 205)),
            heartRateSamples = listOf(TimedSample(startTimeMs, 142))
        )
    }
}
