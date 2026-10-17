package com.velo.app.sensors

import com.velo.app.data.gpx.SampleGpxRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MockRideSimulatorTest {

    @Test
    fun testDefaultSimulationWithoutActiveRoute() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val simulator = MockRideSimulator(testScope)

        assertNull(simulator.getActiveRoute())
        assertEquals(0.0, simulator.telemetry.value.distanceMeters, 0.001)
        assertNull(simulator.telemetry.value.latitude)
        assertNull(simulator.telemetry.value.longitude)

        simulator.start()
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 3500 && simulator.telemetry.value.elapsedTimeSeconds < 2) {
            delay(50)
        }

        val telem = simulator.telemetry.value
        assertTrue(telem.elapsedTimeSeconds >= 1L)
        assertTrue(telem.distanceMeters > 0.0)
        assertNull("Latitude should be null when no active route is set", telem.latitude)
        assertNull("Longitude should be null when no active route is set", telem.longitude)
        assertEquals(0.0f, telem.bearingDegrees, 0.001f)
        assertTrue(telem.heartRateBpm in 90..185)
        assertTrue(telem.powerWatts in 120..380)

        simulator.reset()
        assertEquals(0L, simulator.telemetry.value.elapsedTimeSeconds)
        assertEquals(0.0, simulator.telemetry.value.distanceMeters, 0.001)
        testScope.cancel()
    }

    @Test
    fun testSimulationWithActiveRouteInterpolatesCoordinates() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val simulator = MockRideSimulator(testScope)
        val route = SampleGpxRoutes.galibierLoop()

        simulator.setActiveRoute(route)
        assertEquals(route.id, simulator.getActiveRoute()?.id)

        simulator.start()
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 3500 && simulator.telemetry.value.elapsedTimeSeconds < 2) {
            delay(50)
        }

        val telem = simulator.telemetry.value
        assertTrue(telem.elapsedTimeSeconds >= 1L)
        assertTrue("Distance should have progressed", telem.distanceMeters > 0.0)
        assertNotNull("Latitude should be populated along route", telem.latitude)
        assertNotNull("Longitude should be populated along route", telem.longitude)
        assertTrue(
            "Bearing degrees should be in [0, 360)",
            telem.bearingDegrees in 0.0f..360.0f
        )
        assertTrue(
            "Latitude should be in French Alps region",
            telem.latitude!! in 44.0..46.0
        )
        assertTrue(
            "Longitude should be in French Alps region",
            telem.longitude!! in 5.0..7.0
        )

        simulator.stop()
        testScope.cancel()
    }

    @Test
    fun testSampleGpxRoutesProperties() {
        val route = SampleGpxRoutes.galibierLoop()
        assertEquals("sample_galibier_loop", route.id)
        assertEquals("Col du Galibier Loop", route.name)
        assertTrue("Total distance should exceed 20km", route.totalDistanceMeters > 20000.0)
        assertTrue("Total elevation gain should exceed 1000m", route.totalElevationGainMeters > 1000.0)
        assertEquals("Should detect exactly 3 distinct climbs", 3, route.climbs.size)

        // Verify climbs are ordered
        for (i in 0 until route.climbs.size - 1) {
            assertTrue(
                "Climbs must be in sequential order",
                route.climbs[i].endDistanceMeters < route.climbs[i + 1].startDistanceMeters
            )
        }
    }
}
