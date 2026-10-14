package com.velo.app.data

import com.velo.app.model.RideStatus
import com.velo.app.model.WheelSample
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RideAccumulatorTest {

    private lateinit var accumulator: RideAccumulator

    @Before
    fun setUp() {
        accumulator = RideAccumulator()
    }

    @Test
    fun hundredIdenticalWheelSamplesAccumulateExactDistance() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        val sample = WheelSample(
            speedKmh = 25.0f,
            distanceDeltaM = 2.1
        )

        repeat(100) {
            accumulator.onWheelSample(sample)
        }

        assertEquals(210.0, accumulator.distanceMeters, 0.001)
        assertEquals(25.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(25.0f, accumulator.maxSpeedKmh, 0.001f)
    }

    @Test
    fun speedOnlyChangeDoesNotAddDistance() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // Initial sample with distance
        accumulator.onWheelSample(WheelSample(speedKmh = 20.0f, distanceDeltaM = 50.0))
        assertEquals(50.0, accumulator.distanceMeters, 0.001)
        assertEquals(20.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(20.0f, accumulator.maxSpeedKmh, 0.001f)

        // Speed increases with 0 distance delta (e.g. speed-only notification)
        accumulator.onWheelSample(WheelSample(speedKmh = 35.0f, distanceDeltaM = 0.0))
        assertEquals(50.0, accumulator.distanceMeters, 0.001)
        assertEquals(35.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(35.0f, accumulator.maxSpeedKmh, 0.001f)

        // Direct speed update without distance (e.g. timeout or display update)
        accumulator.onSpeedUpdate(42.0f)
        assertEquals(50.0, accumulator.distanceMeters, 0.001)
        assertEquals(42.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(42.0f, accumulator.maxSpeedKmh, 0.001f)

        // Speed drop to 0 (e.g. bike stopped) does not add distance
        accumulator.onSpeedUpdate(0.0f)
        assertEquals(50.0, accumulator.distanceMeters, 0.001)
        assertEquals(0.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(42.0f, accumulator.maxSpeedKmh, 0.001f)
    }

    @Test
    fun samplesArrivingWhileNotRecordingAreNotCounted() {
        val sample = WheelSample(speedKmh = 25.0f, distanceDeltaM = 2.1)

        // 1. While IDLE: samples are ignored
        assertEquals(RideStatus.IDLE, accumulator.rideStatus)
        accumulator.onWheelSample(sample)
        assertEquals(0.0, accumulator.distanceMeters, 0.001)
        assertEquals(0.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(0.0f, accumulator.maxSpeedKmh, 0.001f)

        // 2. While RECORDING: samples are counted
        accumulator.setRideStatus(RideStatus.RECORDING)
        accumulator.onWheelSample(WheelSample(speedKmh = 20.0f, distanceDeltaM = 10.0))
        assertEquals(10.0, accumulator.distanceMeters, 0.001)
        assertEquals(20.0f, accumulator.maxSpeedKmh, 0.001f)

        // 3. While PAUSED: samples are ignored
        accumulator.setRideStatus(RideStatus.PAUSED)
        accumulator.onWheelSample(WheelSample(speedKmh = 30.0f, distanceDeltaM = 5.0))
        assertEquals(10.0, accumulator.distanceMeters, 0.001)
        assertEquals(20.0f, accumulator.maxSpeedKmh, 0.001f)

        // 4. While FINISHED: samples are ignored
        accumulator.setRideStatus(RideStatus.FINISHED)
        accumulator.onWheelSample(WheelSample(speedKmh = 40.0f, distanceDeltaM = 8.0))
        assertEquals(10.0, accumulator.distanceMeters, 0.001)
        assertEquals(20.0f, accumulator.maxSpeedKmh, 0.001f)
    }

    @Test
    fun averageSpeedCalculationWithTimerTicks() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // 1000m accumulated
        accumulator.onWheelSample(WheelSample(speedKmh = 36.0f, distanceDeltaM = 1000.0))
        assertEquals(0.0f, accumulator.avgSpeedKmh, 0.001f) // elapsed = 0 -> avg = 0

        // 100 seconds elapsed: 1000m in 100s = 10 m/s = 36 km/h
        repeat(100) {
            accumulator.onTimerTick()
        }
        assertEquals(100L, accumulator.elapsedTimeSeconds)
        assertEquals(36.0f, accumulator.avgSpeedKmh, 0.01f)

        // While PAUSED, timer ticks do not increment time or affect average speed
        accumulator.setRideStatus(RideStatus.PAUSED)
        repeat(50) {
            accumulator.onTimerTick()
        }
        assertEquals(100L, accumulator.elapsedTimeSeconds)
        assertEquals(36.0f, accumulator.avgSpeedKmh, 0.01f)
    }

    @Test
    fun maxSpeedTracksHighestObservedSpeed() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        accumulator.onWheelSample(WheelSample(speedKmh = 12.0f, distanceDeltaM = 2.0))
        assertEquals(12.0f, accumulator.maxSpeedKmh, 0.001f)

        accumulator.onWheelSample(WheelSample(speedKmh = 28.5f, distanceDeltaM = 2.0))
        assertEquals(28.5f, accumulator.maxSpeedKmh, 0.001f)

        accumulator.onWheelSample(WheelSample(speedKmh = 19.0f, distanceDeltaM = 2.0))
        assertEquals(28.5f, accumulator.maxSpeedKmh, 0.001f)

        accumulator.onWheelSample(WheelSample(speedKmh = 32.1f, distanceDeltaM = 2.0))
        assertEquals(32.1f, accumulator.maxSpeedKmh, 0.001f)
    }

    @Test
    fun gpsUpdateAccumulatesOnlyWhileRecording() {
        // While IDLE
        accumulator.onGpsUpdate(distanceDeltaM = 15.0, speedKmh = 20.0f)
        assertEquals(0.0, accumulator.distanceMeters, 0.001)

        // While RECORDING
        accumulator.setRideStatus(RideStatus.RECORDING)
        accumulator.onGpsUpdate(distanceDeltaM = 15.5, speedKmh = 22.0f)
        assertEquals(15.5, accumulator.distanceMeters, 0.001)
        assertEquals(22.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(22.0f, accumulator.maxSpeedKmh, 0.001f)

        // GPS speed-only update (no distance)
        accumulator.onGpsUpdate(distanceDeltaM = 0.0, speedKmh = 25.0f)
        assertEquals(15.5, accumulator.distanceMeters, 0.001)
        assertEquals(25.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(25.0f, accumulator.maxSpeedKmh, 0.001f)
    }

    @Test
    fun resetClearsAllMetrics() {
        accumulator.setRideStatus(RideStatus.RECORDING)
        accumulator.onWheelSample(WheelSample(speedKmh = 30.0f, distanceDeltaM = 500.0))
        repeat(50) { accumulator.onTimerTick() }

        assertEquals(500.0, accumulator.distanceMeters, 0.001)
        assertEquals(50L, accumulator.elapsedTimeSeconds)

        accumulator.reset()

        assertEquals(0.0, accumulator.distanceMeters, 0.001)
        assertEquals(0.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(0.0f, accumulator.maxSpeedKmh, 0.001f)
        assertEquals(0.0f, accumulator.avgSpeedKmh, 0.001f)
        assertEquals(0L, accumulator.elapsedTimeSeconds)
        assertEquals(RideStatus.IDLE, accumulator.rideStatus)
    }

    @Test
    fun consecutiveIdenticalDeltasDoNotDropDistance() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // Simulating steady-state cycling where every CSC notification has the exact same delta
        val sample = WheelSample(speedKmh = 28.0f, distanceDeltaM = 1.75)
        repeat(50) {
            accumulator.onWheelSample(sample)
        }

        assertEquals(87.5, accumulator.distanceMeters, 0.001)
    }
}
