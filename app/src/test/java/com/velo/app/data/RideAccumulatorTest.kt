package com.velo.app.data

import com.velo.app.model.RideStatus
import com.velo.app.model.WheelSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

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
        accumulator.onPowerSample(250)
        repeat(50) { accumulator.onTimerTick() }
        // 600-step climb produces ~96m gain
        for (i in 0..600) {
            accumulator.onAltitudeSample(100.0 + (100.0 * i / 600.0))
        }

        assertEquals(500.0, accumulator.distanceMeters, 0.001)
        assertEquals(50L, accumulator.elapsedTimeSeconds)
        assertEquals(250, accumulator.currentPowerWatts)
        assertEquals(250, accumulator.maxPowerWatts)
        assertEquals(250, accumulator.avgPowerWatts)
        assertEquals(12500L, accumulator.energyJoules)
        assertTrue(accumulator.elevationGainMeters > 90.0f)

        accumulator.reset()

        assertEquals(0.0, accumulator.distanceMeters, 0.001)
        assertEquals(0.0f, accumulator.currentSpeedKmh, 0.001f)
        assertEquals(0.0f, accumulator.maxSpeedKmh, 0.001f)
        assertEquals(0.0f, accumulator.avgSpeedKmh, 0.001f)
        assertEquals(0, accumulator.currentPowerWatts)
        assertEquals(0, accumulator.maxPowerWatts)
        assertEquals(0, accumulator.avgPowerWatts)
        assertEquals(0L, accumulator.energyJoules)
        assertEquals(0L, accumulator.elapsedTimeSeconds)
        assertEquals(0.0f, accumulator.elevationGainMeters, 0.001f)
        assertNull(accumulator.smoothedAltitudeMeters)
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

    @Test
    fun constant200WAt1HzYields200WAvgAfter60Ticks() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // 1 Hz notification rate: 1 power sample per 1-second timer tick
        repeat(60) {
            accumulator.onPowerSample(200)
            accumulator.onTimerTick()
        }

        assertEquals(60L, accumulator.elapsedTimeSeconds)
        assertEquals(12000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)
        assertEquals(200, accumulator.maxPowerWatts)
        assertEquals(200, accumulator.currentPowerWatts)
    }

    @Test
    fun constant200WAt2HzYields200WAvgAfter60Ticks() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // 2 Hz notification rate: 2 power samples per 1-second timer tick
        repeat(60) {
            accumulator.onPowerSample(200)
            accumulator.onPowerSample(200)
            accumulator.onTimerTick()
        }

        assertEquals(60L, accumulator.elapsedTimeSeconds)
        assertEquals(12000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)
        assertEquals(200, accumulator.maxPowerWatts)
        assertEquals(200, accumulator.currentPowerWatts)
    }

    @Test
    fun constant200WAt4HzYields200WAvgAfter60Ticks() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // 4 Hz notification rate: 4 power samples per 1-second timer tick
        repeat(60) {
            repeat(4) {
                accumulator.onPowerSample(200)
            }
            accumulator.onTimerTick()
        }

        assertEquals(60L, accumulator.elapsedTimeSeconds)
        assertEquals(12000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)
        assertEquals(200, accumulator.maxPowerWatts)
        assertEquals(200, accumulator.currentPowerWatts)
    }

    @Test
    fun constant200WWithRepeatedConflatedValuesYields200WAvgAfter60Ticks() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // Simulating StateFlow dropping repeated values: only a single emission at start
        accumulator.onPowerSample(200)

        repeat(60) {
            accumulator.onTimerTick()
        }

        assertEquals(60L, accumulator.elapsedTimeSeconds)
        assertEquals(12000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)
        assertEquals(200, accumulator.maxPowerWatts)
        assertEquals(200, accumulator.currentPowerWatts)
    }

    @Test
    fun pausedTimeDoesNotCountTowardsPowerMetrics() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // 30 seconds at 200W while RECORDING
        accumulator.onPowerSample(200)
        repeat(30) {
            accumulator.onTimerTick()
        }
        assertEquals(30L, accumulator.elapsedTimeSeconds)
        assertEquals(6000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)

        // Pause ride for 30 ticks; incoming power samples and ticks during pause are ignored
        accumulator.setRideStatus(RideStatus.PAUSED)
        repeat(30) {
            accumulator.onPowerSample(350)
            accumulator.onTimerTick()
        }
        assertEquals(30L, accumulator.elapsedTimeSeconds)
        assertEquals(6000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)
        // Max power remains from the recording interval, not the paused interval
        assertEquals(200, accumulator.maxPowerWatts)

        // Resume ride: 30 more seconds at 200W while RECORDING
        accumulator.setRideStatus(RideStatus.RECORDING)
        accumulator.onPowerSample(200)
        repeat(30) {
            accumulator.onTimerTick()
        }
        assertEquals(60L, accumulator.elapsedTimeSeconds)
        assertEquals(12000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)
        assertEquals(200, accumulator.maxPowerWatts)
    }

    @Test
    fun coastingZerosCountTowardsAveragePower() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // 30 seconds at 200W = 6000 Joules
        accumulator.onPowerSample(200)
        repeat(30) {
            accumulator.onTimerTick()
        }
        assertEquals(30L, accumulator.elapsedTimeSeconds)
        assertEquals(6000L, accumulator.energyJoules)
        assertEquals(200, accumulator.avgPowerWatts)

        // 30 seconds coasting (0W) = 0 additional Joules
        accumulator.onPowerSample(0)
        repeat(30) {
            accumulator.onTimerTick()
        }
        assertEquals(60L, accumulator.elapsedTimeSeconds)
        assertEquals(6000L, accumulator.energyJoules)
        // Industry standard: zeros count -> 6000 J / 60 s = 100 W
        assertEquals(100, accumulator.avgPowerWatts)
    }

    @Test
    fun powerSamplesWhileIdleDoNotUpdateMaxPowerOrEnergy() {
        assertEquals(RideStatus.IDLE, accumulator.rideStatus)

        // Power sample before ride starts (e.g. clipping in, calibration)
        accumulator.onPowerSample(500)
        assertEquals(500, accumulator.currentPowerWatts)
        assertEquals(0, accumulator.maxPowerWatts)
        assertEquals(0L, accumulator.energyJoules)
        assertEquals(0, accumulator.avgPowerWatts)

        // Timer ticks while IDLE do not accumulate
        repeat(10) {
            accumulator.onTimerTick()
        }
        assertEquals(0L, accumulator.elapsedTimeSeconds)
        assertEquals(0L, accumulator.energyJoules)
        assertEquals(0, accumulator.avgPowerWatts)
    }

    @Test
    fun maxPowerTracksPeakDuringRecording() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        accumulator.onPowerSample(150)
        assertEquals(150, accumulator.maxPowerWatts)

        accumulator.onPowerSample(380)
        assertEquals(380, accumulator.maxPowerWatts)

        accumulator.onPowerSample(220)
        assertEquals(380, accumulator.maxPowerWatts)

        accumulator.onPowerSample(420)
        assertEquals(420, accumulator.maxPowerWatts)
    }

    @Test
    fun flatRouteWithAltitudeNoiseOver30MinGivesLessThan10mGain() {
        accumulator.setRideStatus(RideStatus.RECORDING)
        // 30 minutes at 1 Hz GPS update rate = 1800 samples
        val random = Random(42)
        repeat(1800) {
            val noise = (random.nextDouble() * 16.0) - 8.0 // [-8.0, +8.0]
            accumulator.onAltitudeSample(100.0 + noise)
        }

        assertTrue(
            "Expected elevation gain < 10m on flat road with noise, but was ${accumulator.elevationGainMeters}m",
            accumulator.elevationGainMeters < 10.0f
        )
    }

    @Test
    fun steady100mClimbGivesBetween95And105mGain() {
        accumulator.setRideStatus(RideStatus.RECORDING)
        // 10-minute steady climb (600 GPS fixes at 1 Hz) from 100m to 200m
        for (i in 0..600) {
            val altitude = 100.0 + (100.0 * i / 600.0)
            accumulator.onAltitudeSample(altitude)
        }

        assertTrue(
            "Expected elevation gain between 95m and 105m, but was ${accumulator.elevationGainMeters}m",
            accumulator.elevationGainMeters in 95.0f..105.0f
        )
    }

    @Test
    fun steady100mClimbWithAltitudeNoiseGivesBetween95And105mGain() {
        accumulator.setRideStatus(RideStatus.RECORDING)
        val random = Random(12345)
        for (i in 0..600) {
            val noise = (random.nextDouble() * 16.0) - 8.0
            val altitude = 100.0 + (100.0 * i / 600.0) + noise
            accumulator.onAltitudeSample(altitude)
        }
        // Rider reaches summit and continues riding on flat plateau
        repeat(30) {
            val noise = (random.nextDouble() * 16.0) - 8.0
            accumulator.onAltitudeSample(200.0 + noise)
        }

        assertTrue(
            "Expected elevation gain between 95m and 105m on noisy climb, but was ${accumulator.elevationGainMeters}m",
            accumulator.elevationGainMeters in 95.0f..105.0f
        )
    }

    @Test
    fun altitudeSamplesWhileNotRecordingAreIgnored() {
        // While IDLE
        accumulator.onAltitudeSample(100.0)
        assertEquals(0.0f, accumulator.elevationGainMeters, 0.001f)
        assertNull(accumulator.smoothedAltitudeMeters)

        // While RECORDING
        accumulator.setRideStatus(RideStatus.RECORDING)
        for (i in 0..600) {
            accumulator.onAltitudeSample(100.0 + (100.0 * i / 600.0))
        }
        val recordedGain = accumulator.elevationGainMeters
        assertTrue(recordedGain > 90.0f)

        // While PAUSED
        accumulator.setRideStatus(RideStatus.PAUSED)
        for (i in 0..100) {
            accumulator.onAltitudeSample(300.0 + i)
        }
        assertEquals(recordedGain, accumulator.elevationGainMeters, 0.001f)

        // While FINISHED
        accumulator.setRideStatus(RideStatus.FINISHED)
        for (i in 0..100) {
            accumulator.onAltitudeSample(500.0 + i)
        }
        assertEquals(recordedGain, accumulator.elevationGainMeters, 0.001f)
    }

    @Test
    fun poorVerticalAccuracySamplesAreDiscarded() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // Good fix accepted
        repeat(5) {
            accumulator.onAltitudeSample(100.0, verticalAccuracyMeters = 5.0f)
        }
        assertEquals(100.0, accumulator.smoothedAltitudeMeters ?: 0.0, 0.001)

        // Poor vertical accuracy (> 25m) discarded
        accumulator.onAltitudeSample(200.0, verticalAccuracyMeters = 35.0f)
        assertEquals(100.0, accumulator.smoothedAltitudeMeters ?: 0.0, 0.001)
        assertEquals(0.0f, accumulator.elevationGainMeters, 0.001f)

        // Negative vertical accuracy discarded
        accumulator.onAltitudeSample(200.0, verticalAccuracyMeters = -1.0f)
        assertEquals(100.0, accumulator.smoothedAltitudeMeters ?: 0.0, 0.001)

        // NaN vertical accuracy discarded
        accumulator.onAltitudeSample(200.0, verticalAccuracyMeters = Float.NaN)
        assertEquals(100.0, accumulator.smoothedAltitudeMeters ?: 0.0, 0.001)
    }

    @Test
    fun nonFiniteAltitudesAreDiscarded() {
        accumulator.setRideStatus(RideStatus.RECORDING)
        accumulator.onAltitudeSample(Double.NaN)
        accumulator.onAltitudeSample(Double.POSITIVE_INFINITY)
        accumulator.onAltitudeSample(Double.NEGATIVE_INFINITY)

        assertEquals(0.0f, accumulator.elevationGainMeters, 0.001f)
        assertNull(accumulator.smoothedAltitudeMeters)
    }

    @Test
    fun subHysteresisOscillationsDoNotAccumulateGain() {
        accumulator.setRideStatus(RideStatus.RECORDING)
        // Oscillating +/- 1.5m around 100m (below 4.5m hysteresis threshold)
        repeat(100) { step ->
            val alt = if (step % 2 == 0) 98.5 else 101.5
            accumulator.onAltitudeSample(alt)
        }
        assertEquals(0.0f, accumulator.elevationGainMeters, 0.001f)
    }

    @Test
    fun steadyClimbFollowedByDescentDoesNotCountDescentTowardsGain() {
        accumulator.setRideStatus(RideStatus.RECORDING)

        // Climb 100m to 160m (60m climb)
        for (i in 0..600) {
            accumulator.onAltitudeSample(100.0 + (60.0 * i / 600.0))
        }
        repeat(100) {
            accumulator.onAltitudeSample(160.0)
        }
        val climbGain = accumulator.elevationGainMeters
        assertTrue("Climb gain should be around 60m, was $climbGain", climbGain in 58.0f..62.0f)

        // Descent 160m down to 120m (40m descent)
        for (i in 0..600) {
            accumulator.onAltitudeSample(160.0 - (40.0 * i / 600.0))
        }
        repeat(100) {
            accumulator.onAltitudeSample(120.0)
        }
        // Elevation gain must not increase during descent
        assertEquals(climbGain, accumulator.elevationGainMeters, 0.01f)

        // Second climb from 120m to 180m (60m climb)
        for (i in 0..600) {
            accumulator.onAltitudeSample(120.0 + (60.0 * i / 600.0))
        }
        repeat(100) {
            accumulator.onAltitudeSample(180.0)
        }
        val totalGain = accumulator.elevationGainMeters
        assertTrue("Total gain should be around 120m (60+60), was $totalGain", totalGain in 116.0f..124.0f)
    }

    @Test
    fun concurrentStress10kSamplesGivesDeterministicTotals() = runBlocking {
        accumulator.setRideStatus(RideStatus.RECORDING)

        val coroutinesCount = 10
        val samplesPerCoroutine = 1000
        val sample = WheelSample(speedKmh = 25.0f, distanceDeltaM = 2.0)

        val jobs = (1..coroutinesCount).map {
            launch(Dispatchers.Default) {
                repeat(samplesPerCoroutine) {
                    accumulator.onWheelSample(sample)
                }
            }
        }
        jobs.joinAll()

        assertEquals(20000.0, accumulator.distanceMeters, 0.0001)
        assertEquals(25.0f, accumulator.currentSpeedKmh, 0.0001f)
        assertEquals(25.0f, accumulator.maxSpeedKmh, 0.0001f)
    }

    @Test
    fun testHeartRateZoneTimeAccumulatesDuringRecordingAndPausesDuringPause() {
        val acc = RideAccumulator()

        // IDLE: 120 bpm (Aerobic) for 5 ticks -> should NOT accumulate
        acc.onHeartRateSample(120)
        repeat(5) { acc.onTimerTick(isRecording = false) }
        assertEquals(0L, acc.activeHrZoneSeconds)
        assertTrue(acc.hrZoneSeconds.isEmpty())

        // RECORDING: 120 bpm (Aerobic) for 10 ticks -> 10s Aerobic
        acc.setRideStatus(RideStatus.RECORDING)
        repeat(10) { acc.onTimerTick(isRecording = true) }
        assertEquals(10L, acc.activeHrZoneSeconds)
        assertEquals(10L, acc.hrZoneSeconds[com.velo.app.model.HeartRateZone.AEROBIC])

        // Switch to 150 bpm (Cardio) for 5 ticks -> 5s Cardio, Aerobic stays at 10s
        acc.onHeartRateSample(150)
        repeat(5) { acc.onTimerTick(isRecording = true) }
        assertEquals(5L, acc.activeHrZoneSeconds)
        assertEquals(10L, acc.hrZoneSeconds[com.velo.app.model.HeartRateZone.AEROBIC])
        assertEquals(5L, acc.hrZoneSeconds[com.velo.app.model.HeartRateZone.CARDIO])

        // PAUSED: 5 ticks -> should not increment
        acc.setRideStatus(RideStatus.PAUSED)
        repeat(5) { acc.onTimerTick(isRecording = false) }
        assertEquals(5L, acc.activeHrZoneSeconds)
        assertEquals(5L, acc.hrZoneSeconds[com.velo.app.model.HeartRateZone.CARDIO])

        // Reset clears zone time
        acc.reset()
        assertEquals(0L, acc.activeHrZoneSeconds)
        assertTrue(acc.hrZoneSeconds.isEmpty())
    }

    @Test
    fun testGpsLocationAndBearingUpdates() {
        val acc = RideAccumulator()
        assertNull(acc.latitude)
        assertNull(acc.longitude)
        assertEquals(0.0f, acc.bearingDegrees, 0.001f)

        acc.onGpsUpdate(
            location = RideAccumulator.GpsLocation(
                latitude = 45.123,
                longitude = 5.456,
                bearingDegrees = 180.5f
            )
        )
        assertEquals(45.123, acc.latitude!!, 0.0001)
        assertEquals(5.456, acc.longitude!!, 0.0001)
        assertEquals(180.5f, acc.bearingDegrees, 0.01f)

        val snap = acc.snapshot()
        assertEquals(45.123, snap.latitude!!, 0.0001)
        assertEquals(5.456, snap.longitude!!, 0.0001)
        assertEquals(180.5f, snap.bearingDegrees, 0.01f)
    }
}
