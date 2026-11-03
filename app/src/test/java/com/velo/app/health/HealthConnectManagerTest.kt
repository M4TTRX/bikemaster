package com.velo.app.health

import androidx.health.connect.client.records.CyclingPedalingCadenceRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.SpeedRecord
import com.velo.app.model.CompletedRide
import com.velo.app.model.HeartRateZone
import com.velo.app.model.HealthConnectConfig
import com.velo.app.model.RecordedLocationPoint
import com.velo.app.model.TimedSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectManagerTest {

    private fun createSampleRide(): CompletedRide {
        val now = 1700000000000L
        return CompletedRide(
            id = "test-ride-1",
            startTimeEpochMs = now,
            endTimeEpochMs = now + 60000L,
            durationSeconds = 60L,
            distanceMeters = 500.0,
            avgSpeedKmh = 30.0f,
            maxSpeedKmh = 35.0f,
            elevationGainMeters = 25.0f,
            avgHeartRateBpm = 145,
            maxHeartRateBpm = 160,
            avgCadenceRpm = 85,
            avgPowerWatts = 210,
            maxPowerWatts = 300,
            heartRateZoneDurationsSeconds = mapOf(HeartRateZone.AEROBIC to 60L),
            speedSamples = listOf(TimedSample(now + 1000L, 30.0f)),
            cadenceSamples = listOf(TimedSample(now + 1000L, 85)),
            heartRateSamples = listOf(TimedSample(now + 1000L, 145)),
            powerSamples = listOf(TimedSample(now + 1000L, 210)),
            locationPoints = listOf(
                RecordedLocationPoint(
                    latitude = 37.7749,
                    longitude = -122.4194,
                    altitudeMeters = 10.0,
                    speedMps = 8.33f,
                    timestampEpochMs = now + 1000L
                )
            ),
            title = "Morning Test Ride"
        )
    }

    @Test
    fun testPermissionsForConfigDisabledSyncReturnsEmpty() {
        val config = HealthConnectConfig(isSyncEnabled = false)
        val perms = HealthConnectManager.permissionsForConfig(config)
        assertTrue(perms.isEmpty())
    }

    @Test
    fun testPermissionsForConfigFullDefaultsContainsAllPermissions() {
        val config = HealthConnectConfig(isSyncEnabled = true)
        val perms = HealthConnectManager.permissionsForConfig(config)
        // Note: In Health Connect, CyclingPedalingCadenceRecord maps to WRITE_EXERCISE,
        // so there are 7 distinct permission strings in the Set.
        assertEquals(7, perms.size)
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_EXERCISE))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_ROUTE))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_SPEED))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_DISTANCE))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_ELEVATION))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_CADENCE))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_HEART_RATE))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_POWER))
    }

    @Test
    fun testPermissionsForConfigGranularExclusions() {
        val config = HealthConnectConfig(
            isSyncEnabled = true,
            syncExerciseRoute = false,
            syncPower = false,
            syncSpeedAndDistance = false
        )
        val perms = HealthConnectManager.permissionsForConfig(config)
        assertFalse(perms.contains(HealthConnectManager.PERMISSION_WRITE_ROUTE))
        assertFalse(perms.contains(HealthConnectManager.PERMISSION_WRITE_POWER))
        assertFalse(perms.contains(HealthConnectManager.PERMISSION_WRITE_SPEED))
        assertFalse(perms.contains(HealthConnectManager.PERMISSION_WRITE_DISTANCE))
        assertFalse(perms.contains(HealthConnectManager.PERMISSION_WRITE_ELEVATION))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_EXERCISE))
        assertTrue(perms.contains(HealthConnectManager.PERMISSION_WRITE_HEART_RATE))
    }

    @Test
    fun testBuildRecordsForRideDisabledSyncReturnsEmpty() {
        val ride = createSampleRide()
        val records = HealthConnectManager.buildRecordsForRide(
            ride = ride,
            config = HealthConnectConfig(isSyncEnabled = false)
        )
        assertTrue(records.isEmpty())
    }

    @Test
    fun testBuildRecordsForRideMissingExercisePermissionReturnsEmpty() {
        val ride = createSampleRide()
        val records = HealthConnectManager.buildRecordsForRide(
            ride = ride,
            config = HealthConnectConfig(isSyncEnabled = true),
            grantedPermissions = emptySet()
        )
        assertTrue(records.isEmpty())
    }

    @Test
    fun testBuildRecordsForRideRespectsGranularConfig() {
        val ride = createSampleRide()
        val config = HealthConnectConfig(
            isSyncEnabled = true,
            syncExerciseRoute = false,
            syncHeartRate = false,
            syncPower = false,
            syncCadence = false,
            syncSpeedAndDistance = true
        )
        val granted = HealthConnectManager.permissionsForConfig(HealthConnectConfig(isSyncEnabled = true))
        val records = HealthConnectManager.buildRecordsForRide(
            ride = ride,
            config = config,
            grantedPermissions = granted
        )

        val session = records.filterIsInstance<ExerciseSessionRecord>().firstOrNull()
        assertNotNull(session)
        assertTrue(session?.exerciseRouteResult is ExerciseRouteResult.NoData)

        assertFalse(records.any { it is HeartRateRecord })
        assertFalse(records.any { it is PowerRecord })
        assertFalse(records.any { it is CyclingPedalingCadenceRecord })

        assertTrue(records.any { it is DistanceRecord })
        assertTrue(records.any { it is ElevationGainedRecord })
        assertTrue(records.any { it is SpeedRecord })
    }

    @Test
    fun testBuildRecordsForRideAttachesRouteWhenEnabledAndGranted() {
        val ride = createSampleRide()
        val config = HealthConnectConfig(
            isSyncEnabled = true,
            syncExerciseRoute = true
        )
        val granted = HealthConnectManager.permissionsForConfig(config)
        val records = HealthConnectManager.buildRecordsForRide(
            ride = ride,
            config = config,
            grantedPermissions = granted
        )

        val session = records.filterIsInstance<ExerciseSessionRecord>().firstOrNull()
        assertNotNull(session)
        val routeResult = session?.exerciseRouteResult
        assertTrue(routeResult is ExerciseRouteResult.Data)
        val routeData = routeResult as ExerciseRouteResult.Data
        assertEquals(1, routeData.exerciseRoute.route.size)
    }

    @Test
    fun testBuildRecordsForRideOmitsRouteWhenPermissionMissingEvenIfConfigTrue() {
        val ride = createSampleRide()
        val config = HealthConnectConfig(
            isSyncEnabled = true,
            syncExerciseRoute = true
        )
        // Route permission not granted
        val granted = setOf(HealthConnectManager.PERMISSION_WRITE_EXERCISE)
        val records = HealthConnectManager.buildRecordsForRide(
            ride = ride,
            config = config,
            grantedPermissions = granted
        )

        val session = records.filterIsInstance<ExerciseSessionRecord>().firstOrNull()
        assertNotNull(session)
        assertTrue(session?.exerciseRouteResult is ExerciseRouteResult.NoData)
    }
}
