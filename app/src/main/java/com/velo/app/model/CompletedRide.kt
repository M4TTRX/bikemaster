package com.velo.app.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import java.util.UUID

@Keep
@Serializable
data class RecordedLocationPoint(
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val horizontalAccuracyMeters: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val speedMps: Float? = null
)

@Keep
@Serializable
data class TimedSample<T>(
    val timestampEpochMs: Long,
    val value: T
)

@Keep
@Serializable
data class CompletedRide(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Velo Ride",
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val durationSeconds: Long,
    val distanceMeters: Double,
    val avgSpeedKmh: Float,
    val maxSpeedKmh: Float,
    val avgCadenceRpm: Int? = null,
    val maxCadenceRpm: Int? = null,
    val avgPowerWatts: Int? = null,
    val maxPowerWatts: Int? = null,
    val elevationGainMeters: Float = 0.0f,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    val heartRateZoneDurationsSeconds: Map<HeartRateZone, Long> = emptyMap(),
    val locationPoints: List<RecordedLocationPoint> = emptyList(),
    val speedSamples: List<TimedSample<Float>> = emptyList(),
    val cadenceSamples: List<TimedSample<Int>> = emptyList(),
    val powerSamples: List<TimedSample<Int>> = emptyList(),
    val heartRateSamples: List<TimedSample<Int>> = emptyList()
)
