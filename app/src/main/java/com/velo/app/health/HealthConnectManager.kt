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
import com.velo.app.model.HealthConnectConfig
import com.velo.app.telemetry.NoOpTelemetryLogger
import com.velo.app.telemetry.TelemetryLogger
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId

private const val TAG = "HealthConnectManager"
private const val MIN_DURATION_MS = 1000L
private const val KMH_TO_MPS_DIVISOR = 3.6
private const val MIN_LATITUDE = -90.0
private const val MAX_LATITUDE = 90.0
private const val MIN_LONGITUDE = -180.0
private const val MAX_LONGITUDE = 180.0

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    NOT_SUPPORTED
}

@Suppress("TooGenericExceptionCaught", "LongMethod", "CyclomaticComplexMethod")
class HealthConnectManager @JvmOverloads constructor(
    private val context: Context,
    private val telemetryLogger: TelemetryLogger = NoOpTelemetryLogger
) {

    val requiredPermissions: Set<String> by lazy {
        permissionsForConfig(HealthConnectConfig())
    }

    fun permissionsForConfig(config: HealthConnectConfig): Set<String> =
        Companion.permissionsForConfig(config)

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
            telemetryLogger.logWarning(
                TAG,
                "Error checking Health Connect availability",
                mapOf("error_type" to e.javaClass.simpleName)
            )
            HealthConnectAvailability.NOT_SUPPORTED
        }
    }

    suspend fun hasAllPermissions(): Boolean = hasRequiredPermissions(HealthConnectConfig())

    suspend fun hasRequiredPermissions(config: HealthConnectConfig = HealthConnectConfig()): Boolean {
        if (getAvailability() != HealthConnectAvailability.AVAILABLE) return false
        val required = permissionsForConfig(config)
        return if (required.isEmpty()) {
            true
        } else {
            try {
                val client = HealthConnectClient.getOrCreate(context)
                val granted = client.permissionController.getGrantedPermissions()
                granted.containsAll(required)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error checking granted Health Connect permissions", e)
                telemetryLogger.logError(TAG, "Error checking granted Health Connect permissions", e)
                false
            }
        }
    }

    internal fun buildRecordsForRide(
        ride: CompletedRide,
        config: HealthConnectConfig = HealthConnectConfig(),
        grantedPermissions: Set<String> = permissionsForConfig(config)
    ): List<Record> = Companion.buildRecordsForRide(ride, config, grantedPermissions)

    suspend fun uploadRide(
        ride: CompletedRide,
        config: HealthConnectConfig = HealthConnectConfig()
    ): Result<Unit> {
        if (getAvailability() != HealthConnectAvailability.AVAILABLE) {
            return Result.failure(IllegalStateException("Health Connect is not available on this device."))
        }
        return if (!config.isSyncEnabled) {
            Result.success(Unit)
        } else {
            try {
                val client = HealthConnectClient.getOrCreate(context)
                val granted = client.permissionController.getGrantedPermissions()
                val recordsToInsert = buildRecordsForRide(ride, config, granted)
                if (recordsToInsert.isEmpty()) {
                    Result.failure(SecurityException("Missing Health Connect exercise write permission."))
                } else {
                    val response = client.insertRecords(recordsToInsert)
                    Log.i(
                        TAG,
                        "Successfully inserted ${recordsToInsert.size} records into Health Connect " +
                            "(${response.recordIdsList.size} IDs)"
                    )
                    Result.success(Unit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to upload ride to Health Connect", e)
                telemetryLogger.logError(TAG, "Failed to upload ride to Health Connect", e)
                Result.failure(e)
            }
        }
    }

    companion object {
        val PERMISSION_WRITE_EXERCISE: String =
            HealthPermission.getWritePermission(ExerciseSessionRecord::class)
        val PERMISSION_WRITE_ROUTE: String =
            HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE
        val PERMISSION_WRITE_SPEED: String =
            HealthPermission.getWritePermission(SpeedRecord::class)
        val PERMISSION_WRITE_DISTANCE: String =
            HealthPermission.getWritePermission(DistanceRecord::class)
        val PERMISSION_WRITE_ELEVATION: String =
            HealthPermission.getWritePermission(ElevationGainedRecord::class)
        val PERMISSION_WRITE_CADENCE: String =
            HealthPermission.getWritePermission(CyclingPedalingCadenceRecord::class)
        val PERMISSION_WRITE_HEART_RATE: String =
            HealthPermission.getWritePermission(HeartRateRecord::class)
        val PERMISSION_WRITE_POWER: String =
            HealthPermission.getWritePermission(PowerRecord::class)

        fun permissionsForConfig(config: HealthConnectConfig): Set<String> {
            if (!config.isSyncEnabled) return emptySet()
            return buildSet {
                add(PERMISSION_WRITE_EXERCISE)
                if (config.syncExerciseRoute) {
                    add(PERMISSION_WRITE_ROUTE)
                }
                if (config.syncSpeedAndDistance) {
                    add(PERMISSION_WRITE_SPEED)
                    add(PERMISSION_WRITE_DISTANCE)
                    add(PERMISSION_WRITE_ELEVATION)
                }
                if (config.syncCadence) {
                    add(PERMISSION_WRITE_CADENCE)
                }
                if (config.syncHeartRate) {
                    add(PERMISSION_WRITE_HEART_RATE)
                }
                if (config.syncPower) {
                    add(PERMISSION_WRITE_POWER)
                }
            }
        }

        internal fun buildRecordsForRide(
            ride: CompletedRide,
            config: HealthConnectConfig = HealthConnectConfig(),
            grantedPermissions: Set<String> = permissionsForConfig(config)
        ): List<Record> {
            if (!config.isSyncEnabled || !grantedPermissions.contains(PERMISSION_WRITE_EXERCISE)) {
                return emptyList()
            }

            val maxRecordedTimestamp = maxOf(
                ride.endTimeEpochMs,
                ride.locationPoints.maxOfOrNull { it.timestampEpochMs } ?: 0L,
                ride.speedSamples.maxOfOrNull { it.timestampEpochMs } ?: 0L,
                ride.cadenceSamples.maxOfOrNull { it.timestampEpochMs } ?: 0L,
                ride.heartRateSamples.maxOfOrNull { it.timestampEpochMs } ?: 0L,
                ride.powerSamples.maxOfOrNull { it.timestampEpochMs } ?: 0L
            )
            val endEpoch = maxOf(
                ride.endTimeEpochMs,
                ride.startTimeEpochMs + MIN_DURATION_MS,
                maxRecordedTimestamp + 1L
            )
            val maxRouteEpoch = (endEpoch - 1L).coerceAtLeast(ride.startTimeEpochMs)

            val startInstant = Instant.ofEpochMilli(ride.startTimeEpochMs)
            val endInstant = Instant.ofEpochMilli(endEpoch)
            val zoneOffset = ZoneId.systemDefault().rules.getOffset(startInstant)

            val canWriteRoute = config.syncExerciseRoute &&
                grantedPermissions.contains(PERMISSION_WRITE_ROUTE)

            // 1. Build ExerciseRoute if GPS data exists and route sync is enabled
            val exerciseRoute = if (canWriteRoute && ride.locationPoints.isNotEmpty()) {
                val routeLocations = ride.locationPoints.map { pt ->
                    val clampedTime = pt.timestampEpochMs.coerceIn(ride.startTimeEpochMs, maxRouteEpoch)
                    val pointTime = Instant.ofEpochMilli(clampedTime)
                    ExerciseRoute.Location(
                        time = pointTime,
                        latitude = pt.latitude.coerceIn(MIN_LATITUDE, MAX_LATITUDE),
                        longitude = pt.longitude.coerceIn(MIN_LONGITUDE, MAX_LONGITUDE),
                        horizontalAccuracy = pt.horizontalAccuracyMeters?.let { Length.meters(it.toDouble()) },
                        verticalAccuracy = pt.verticalAccuracyMeters?.let { Length.meters(it.toDouble()) },
                        altitude = pt.altitudeMeters?.let { Length.meters(it) }
                    )
                }.sortedBy { it.time }.distinctBy { it.time }
                if (routeLocations.isNotEmpty()) ExerciseRoute(route = routeLocations) else null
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

            // 3. Speed, Distance & Elevation Records
            if (config.syncSpeedAndDistance) {
                if (ride.distanceMeters > 0.0 && grantedPermissions.contains(PERMISSION_WRITE_DISTANCE)) {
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

                if (ride.elevationGainMeters > 0.0f && grantedPermissions.contains(PERMISSION_WRITE_ELEVATION)) {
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

                if (ride.speedSamples.isNotEmpty() && grantedPermissions.contains(PERMISSION_WRITE_SPEED)) {
                    val samples = ride.speedSamples.map { sample ->
                        val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, maxRouteEpoch)
                        val sampleTime = Instant.ofEpochMilli(clampedTime)
                        val mps = (sample.value / KMH_TO_MPS_DIVISOR).coerceAtLeast(0.0)
                        SpeedRecord.Sample(
                            time = sampleTime,
                            speed = Velocity.metersPerSecond(mps)
                        )
                    }.sortedBy { it.time }.distinctBy { it.time }
                    if (samples.isNotEmpty()) {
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
                }
            }

            // 4. Cadence Record
            if (
                config.syncCadence &&
                ride.cadenceSamples.isNotEmpty() &&
                grantedPermissions.contains(PERMISSION_WRITE_CADENCE)
            ) {
                val samples = ride.cadenceSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, maxRouteEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    CyclingPedalingCadenceRecord.Sample(
                        time = sampleTime,
                        revolutionsPerMinute = sample.value.toDouble()
                    )
                }.sortedBy { it.time }.distinctBy { it.time }
                if (samples.isNotEmpty()) {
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
            }

            // 5. Heart Rate Record
            if (
                config.syncHeartRate &&
                ride.heartRateSamples.isNotEmpty() &&
                grantedPermissions.contains(PERMISSION_WRITE_HEART_RATE)
            ) {
                val samples = ride.heartRateSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, maxRouteEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    HeartRateRecord.Sample(
                        time = sampleTime,
                        beatsPerMinute = sample.value.toLong()
                    )
                }.sortedBy { it.time }.distinctBy { it.time }
                if (samples.isNotEmpty()) {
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
            }

            // 6. Power Record
            if (
                config.syncPower &&
                ride.powerSamples.isNotEmpty() &&
                grantedPermissions.contains(PERMISSION_WRITE_POWER)
            ) {
                val samples = ride.powerSamples.map { sample ->
                    val clampedTime = sample.timestampEpochMs.coerceIn(ride.startTimeEpochMs, maxRouteEpoch)
                    val sampleTime = Instant.ofEpochMilli(clampedTime)
                    PowerRecord.Sample(
                        time = sampleTime,
                        power = Power.watts(sample.value.toDouble())
                    )
                }.sortedBy { it.time }.distinctBy { it.time }
                if (samples.isNotEmpty()) {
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
            }

            return recordsToInsert
        }
    }
}
