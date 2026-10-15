package com.velo.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideTelemetryTest {

    @Test
    fun testHeartRateZoneClassification() {
        val zeroHr = RideTelemetry(heartRateBpm = 0)
        assertNull(zeroHr.heartRateZone)

        val warmupHr = RideTelemetry(heartRateBpm = 110)
        assertEquals(HeartRateZone.WARMUP, warmupHr.heartRateZone)

        val aerobicHr = RideTelemetry(heartRateBpm = 135)
        assertEquals(HeartRateZone.AEROBIC, aerobicHr.heartRateZone)

        val cardioHr = RideTelemetry(heartRateBpm = 155)
        assertEquals(HeartRateZone.CARDIO, cardioHr.heartRateZone)

        val peakHr = RideTelemetry(heartRateBpm = 175)
        assertEquals(HeartRateZone.PEAK, peakHr.heartRateZone)
    }

    @Test
    fun testDistanceAndSpeedImperialCalculations() {
        val speedKmh = 30.0f
        val speedMph = speedKmh * 0.621371f
        assertEquals(18.64f, speedMph, 0.01f)

        val distanceMeters = 10000.0 // 10 km
        val distanceKm = distanceMeters / 1000.0
        val distanceMiles = distanceKm * 0.621371
        assertEquals(10.0, distanceKm, 0.001)
        assertEquals(6.213, distanceMiles, 0.001)
    }

    @Test
    fun testSpeedSourceEnumValues() {
        assertEquals("AUTO", SpeedSource.AUTO.name)
        assertEquals("SPEED_SENSOR", SpeedSource.SPEED_SENSOR.name)
        assertEquals("GPS", SpeedSource.GPS.name)
        assertEquals("Auto (Sensor Priority)", SpeedSource.AUTO.title)
    }

    @Test
    fun testRideTelemetryDefaults() {
        val telemetry = RideTelemetry()
        assertEquals(0.0f, telemetry.speedKmh, 0.001f)
        assertEquals(0.0f, telemetry.maxSpeedKmh, 0.001f)
        assertEquals(0, telemetry.heartRateBpm)
        assertEquals(0.0, telemetry.distanceMeters, 0.001)
        assertEquals(0L, telemetry.elapsedTimeSeconds)
        assertEquals(0, telemetry.cadenceRpm)
        assertEquals(0.0f, telemetry.avgSpeedKmh, 0.001f)
        assertEquals(false, telemetry.isGpsActive)
        assertEquals(false, telemetry.isHeartRateConnected)
        assertEquals(SpeedSource.AUTO, telemetry.speedSource)
    }

    @Test
    fun testGpsAndWatchConnectionStates() {
        val connectedTelemetry = RideTelemetry(
            isGpsActive = true,
            isHeartRateConnected = true,
            heartRateBpm = 145
        )
        assertEquals(true, connectedTelemetry.isGpsActive)
        assertEquals(true, connectedTelemetry.isHeartRateConnected)
        assertEquals(HeartRateZone.CARDIO, connectedTelemetry.heartRateZone)

        val disconnectedWatchTelemetry = connectedTelemetry.copy(
            isHeartRateConnected = false
        )
        assertEquals(false, disconnectedWatchTelemetry.isHeartRateConnected)
    }

    @Test
    fun testRideTelemetryInitialFactory() {
        val initialTelemetry = RideTelemetry.initial()
        assertEquals(RideTelemetry(), initialTelemetry)
        val customSource = RideTelemetry.initial(speedSource = SpeedSource.GPS)
        assertEquals(SpeedSource.GPS, customSource.speedSource)
    }

    @Test
    fun testDefaultWheelCircumferenceConstant() {
        assertEquals(2105, DEFAULT_WHEEL_CIRCUMFERENCE_MM)
    }

    @Test
    fun testBleSensorConnectionStates() {
        val telemetry = RideTelemetry(
            isGpsActive = true,
            isHeartRateConnected = true,
            isBleCadenceConnected = true,
            isBleSpeedConnected = true,
            isBlePowerConnected = true,
            cadenceRpm = 85,
            powerWatts = 220
        )
        assertEquals(true, telemetry.isGpsActive)
        assertEquals(true, telemetry.isHeartRateConnected)
        assertEquals(true, telemetry.isBleCadenceConnected)
        assertEquals(true, telemetry.isBleSpeedConnected)
        assertEquals(true, telemetry.isBlePowerConnected)
        assertEquals(85, telemetry.cadenceRpm)
        assertEquals(220, telemetry.powerWatts)
    }
}
