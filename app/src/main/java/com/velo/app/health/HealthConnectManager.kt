package com.velo.app.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.CyclingPedalingCadenceRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Power
import androidx.health.connect.client.units.Velocity
import com.velo.app.model.CompletedRide
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.max

private const val TAG = "HealthConnectManager"
private const val MIN_DURATION_MS = 1000L
private const val KMH_TO_MPS_DIVISOR = 3.6

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    NOT_SUPPORTED
}

@Suppress("TooGenericExceptionCaught", "LongMethod")
class HealthConnectManager(private val context: Context) {

    val requiredPermissions: Set<String> by lazy {
        setOf(
            HealthPermission.getWritePermission(ExerciseSessionRecord::class),
            HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE,
            HealthPermission.getWritePermission(SpeedRecord::class),
            HealthPermission.getWritePermission(CyclingPedalingCadenceRecord::class),
            HealthPermission.getWritePermission(HeartRateRecord::class),
            HealthPermission.getWritePermission(PowerRecord::class),
            HealthPermission.getWritePermission(ElevationGainedRecord::class),
            HealthPermission.getWritePermission(DistanceRecord::class)
        )
    }

    fun getAvailability(): HealthConnectAvailability {
        return try {
            val status = HealthConnectClient.getSdkStatus(context)
            when (status) {
                HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                    HealthConnectAvailability.UPDATE_REQUIRED
                }
                else -> HealthConnectAvailability.NOT_SUPPORTED
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error checking Health Connect availability", e)
            HealthConnectAvailability.NOT_SUPPORTED
        }
    }

    suspend fun hasAllPermissions(): Boolean {
        if (getAvailability() != HealthConnectAvailability.AVAILABLE) return false
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            granted.containsAll(requiredPermissions)
        } catch (e: Exception) {
            Log.e(TAG, "Error checking granted Health Connect permissions", e)
            false
        }
    }

    suspend fun uploadRide(ride: CompletedRide): Result<Unit> {
        if (getAvailability() != HealthConnectAvailability.AVAILABLE) {
            return Result.failure(IllegalStateException("Health Connect is not available on this device."))
        }

        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val startInstant = Instant.ofEpochMilli(ride.startTimeEpochMs)
            val endEpoch = max(ride.startTimeEpochMs + MIN_DURATION_MS, ride.endTimeEpochMs)
            val endInstant = Instant.ofEpochMilli(endEpoch)
            val zoneOffset = ZoneId.systemDefault().rules.getOffset(startInstant)

            // 1. Build ExerciseRoute if GPS data exists
            val exerciseRoute = if (ride.locationPoints.isNotEmpty()) {
                val routeLocations = ride.locationPoints.map { pt ->
                    val clampedTime = pt.timestampEpochMs.coerceIn(ride.startTimeEpochMs, endEpoch)
                    val pointTime = Instant.ofEpochMilli(clampedTime)
                    ExerciseRoute.Location(
                        time = pointTime,
                        latitude = pt.latitude,
                        longitude = pt.longitude,
                        horizontalAccuracy = pt.horizontalAccuracyMeters?.let { Length.meters(it.toDouble()) },
                        verticalAccuracy = pt.verticalAccuracyMeters?.let { Length.meters(it.toDouble()) },
                        altitude = pt.altitudeMeters?.let { Length.meters(it) }
                    )
                }
                ExerciseRoute(route = routeLocations)
            } else {
                null
            }

            // 2. Exercise Session Record
            val sessionRecord = ExerciseSessionRecord(
                startTime = startInstant,
                startZoneOffset = zoneOffset,
                endTime = endInstant,
                endZoneOffset = zoneOffset,
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
                title = ride.title,
                notes = "Tracked with Velo Cycling Computer",
                exerciseRoute = exerciseRoute
            )

            val recordsToInsert = mutableListOf<Record>(sessionRecord)

            // 3. Distance Record
            if (ride.distanceMeters > 0.0) {
                recordsToInsert.add(
                    DistanceRecord(
                        startTime = startInstant,
                        startZoneOffset = zoneOffset,
                        endTime = endInstant,
                        endZoneOffset = zoneOffset,
                        distance = Length.meters(ride.distanceMeters)
                    )
                )
            }

            // 4. Elevation Gained Record
            if (ride.elevationGainMeters > 0.0f) {
                recordsToInsert.add(
                    ElevationGainedRecord(
                        startTime = startInstant,
                        startZoneOffset = zoneOffset,
                        endTime = endInstant,
                        endZoneOffset = zoneOffset,
                        elevation = Length.meters(ride.elevationGainMeters.toDouble())
                    )
                )
            }

            // 5. Speed Record
            if (ride.speedSamples.isNotEmpty()) {
                val samples = ride.speedSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, endEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    val mps = (sample.value / KMH_TO_MPS_DIVISOR).coerceAtLeast(0.0)
                    SpeedRecord.Sample(
                        time = sampleTime,
                        speed = Velocity.metersPerSecond(mps)
                    )
                }
                recordsToInsert.add(
                    SpeedRecord(
                        startTime = startInstant,
                        startZoneOffset = zoneOffset,
                        endTime = endInstant,
                        endZoneOffset = zoneOffset,
                        samples = samples
                    )
                )
            }

            // 6. Cadence Record
            if (ride.cadenceSamples.isNotEmpty()) {
                val samples = ride.cadenceSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, endEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    CyclingPedalingCadenceRecord.Sample(
                        time = sampleTime,
                        revolutionsPerMinute = sample.value.toDouble()
                    )
                }
                recordsToInsert.add(
                    CyclingPedalingCadenceRecord(
                        startTime = startInstant,
                        startZoneOffset = zoneOffset,
                        endTime = endInstant,
                        endZoneOffset = zoneOffset,
                        samples = samples
                    )
                )
            }

            // 7. Heart Rate Record
            if (ride.heartRateSamples.isNotEmpty()) {
                val samples = ride.heartRateSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, endEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    HeartRateRecord.Sample(
                        time = sampleTime,
                        beatsPerMinute = sample.value.toLong()
                    )
                }
                recordsToInsert.add(
                    HeartRateRecord(
                        startTime = startInstant,
                        startZoneOffset = zoneOffset,
                        endTime = endInstant,
                        endZoneOffset = zoneOffset,
                        samples = samples
                    )
                )
            }

            // 8. Power Record
            if (ride.powerSamples.isNotEmpty()) {
                val samples = ride.powerSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, endEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    PowerRecord.Sample(
                        time = sampleTime,
                        power = Power.watts(sample.value.toDouble())
                    )
                }
                recordsToInsert.add(
                    PowerRecord(
                        startTime = startInstant,
                        startZoneOffset = zoneOffset,
                        endTime = endInstant,
                        endZoneOffset = zoneOffset,
                        samples = samples
                    )
                )
            }

            val response = client.insertRecords(recordsToInsert)
            Log.i(
                TAG,
                "Successfully inserted ${recordsToInsert.size} records into Health Connect " +
                    "(${response.recordIdsList.size} IDs)"
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to upload ride to Health Connect", e)
            Result.failure(e)
        }
    }
}
