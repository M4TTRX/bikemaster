package com.velo.app.data

import com.velo.app.model.RideStatus
import com.velo.app.model.WheelSample
import com.velo.app.sensors.LocationTracker
import com.velo.app.sensors.MockRideSimulator
import com.velo.app.sensors.WearOsManager
import com.velo.app.sensors.parser.CscMeasurementParser
import com.velo.app.sensors.parser.CyclingPowerMeasurementParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class RidePipelineConcurrencyTest {

    @Test
    fun testRideAccumulator10kConcurrentSamplesGivesDeterministicTotals() = runBlocking {
        val accumulator = RideAccumulator()
        accumulator.setRideStatus(RideStatus.RECORDING)

        val totalCoroutines = 10
        val samplesPerJob = 1000
        val sample = WheelSample(speedKmh = 30.0f, distanceDeltaM = 2.0)

        // Run across Dispatchers.Default and Dispatchers.IO concurrently
        val jobs = (0 until totalCoroutines).map { index ->
            val dispatcher = if (index % 2 == 0) Dispatchers.Default else Dispatchers.IO
            launch(dispatcher) {
                repeat(samplesPerJob) {
                    accumulator.onWheelSample(sample)
                }
            }
        }
        jobs.joinAll()

        assertEquals(20000.0, accumulator.distanceMeters, 0.0001)
        assertEquals(30.0f, accumulator.currentSpeedKmh, 0.0001f)
        assertEquals(30.0f, accumulator.maxSpeedKmh, 0.0001f)
    }

    @Test
    fun testMixedTelemetryConcurrencyWithAtomicSnapshots() = runBlocking {
        val accumulator = RideAccumulator()
        accumulator.setRideStatus(RideStatus.RECORDING)

        val isRunning = AtomicBoolean(true)
        val wheelSample = WheelSample(speedKmh = 36.0f, distanceDeltaM = 1.0) // 1m per sample

        // 10 coroutines pumping 1,000 wheel samples each = 10,000m
        val wheelJobs = (1..10).map {
            launch(Dispatchers.Default) {
                repeat(1000) {
                    accumulator.onWheelSample(wheelSample)
                }
            }
        }

        // 5 coroutines pumping 1,000 power samples of 250W each
        val powerJobs = (1..5).map {
            launch(Dispatchers.Default) {
                repeat(1000) {
                    accumulator.onPowerSample(250)
                }
            }
        }

        // 10 coroutines each pumping 10 timer ticks = 100 ticks total
        val timerJobs = (1..10).map {
            launch(Dispatchers.Default) {
                repeat(10) {
                    accumulator.onTimerTick()
                }
            }
        }

        // Concurrent reader thread continually inspecting atomic snapshots
        val readerJob = launch(Dispatchers.IO) {
            while (isRunning.get()) {
                val snap = accumulator.snapshot()
                assertTrue(snap.distanceMeters >= 0.0)
                assertTrue(snap.currentSpeedKmh >= 0.0f)
                assertTrue(snap.avgSpeedKmh >= 0.0f)
                assertTrue(snap.avgPowerWatts >= 0)
                assertTrue(snap.elapsedTimeSeconds >= 0L)
            }
        }

        (wheelJobs + powerJobs + timerJobs).joinAll()
        isRunning.set(false)
        readerJob.join()

        val finalSnap = accumulator.snapshot()
        assertEquals(10000.0, finalSnap.distanceMeters, 0.0001)
        assertEquals(100L, finalSnap.elapsedTimeSeconds)
        assertEquals(250, finalSnap.currentPowerWatts)
        assertEquals(250, finalSnap.maxPowerWatts)
        assertEquals(25000L, finalSnap.energyJoules)
        assertEquals(250, finalSnap.avgPowerWatts)
        // 10,000m in 100s = 100 m/s = 360 km/h
        assertEquals(360.0f, finalSnap.avgSpeedKmh, 0.01f)
    }

    @Test
    fun testCscParserMultiThreadedParseAndResets() = runBlocking {
        val parser = CscMeasurementParser()
        // Flags: 0x03 (both wheel and crank present)
        // Cumulative Wheel Revs: 100, Last Wheel Time: 1024
        // Cumulative Crank Revs: 50, Last Crank Time: 1024
        val rawBytes = byteArrayOf(
            0x03,
            100, 0, 0, 0,
            0, 4,
            50, 0,
            0, 4
        )

        val totalThreads = 16
        val iterationsPerThread = 500

        val jobs = (1..totalThreads).map { index ->
            val dispatcher = if (index % 2 == 0) Dispatchers.Default else Dispatchers.IO
            launch(dispatcher) {
                repeat(iterationsPerThread) { i ->
                    if (i % 50 == 0) {
                        parser.clearWheelState()
                    } else if (i % 70 == 0) {
                        parser.clearCrankState()
                    } else if (i % 100 == 0) {
                        parser.reset()
                    } else {
                        val result = parser.parse(rawBytes)
                        assertNotNull(result)
                    }
                }
            }
        }
        jobs.joinAll()
    }

    @Test
    fun testCyclingPowerParserMultiThreadedParseAndResets() = runBlocking {
        val parser = CyclingPowerMeasurementParser()
        // Flags: 0x0020 (Crank Data Present)
        // Instantaneous Power: 250W (0x00FA)
        // Cumulative Crank Revs: 80, Last Crank Time: 1024
        val rawBytes = byteArrayOf(
            0x20, 0x00,
            0xFA.toByte(), 0x00,
            80, 0,
            0, 4
        )

        val totalThreads = 16
        val iterationsPerThread = 500

        val jobs = (1..totalThreads).map { index ->
            val dispatcher = if (index % 2 == 0) Dispatchers.Default else Dispatchers.IO
            launch(dispatcher) {
                repeat(iterationsPerThread) { i ->
                    if (i % 60 == 0) {
                        parser.reset()
                    } else {
                        val result = parser.parse(rawBytes)
                        assertNotNull(result)
                        assertEquals(250, result?.instantaneousPowerWatts)
                    }
                }
            }
        }
        jobs.joinAll()
    }

    @Test
    fun testMockRideSimulatorConcurrentControls() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val simulator = MockRideSimulator(testScope)

        val totalThreads = 16
        val operationsPerThread = 200

        val jobs = (1..totalThreads).map { index ->
            val dispatcher = if (index % 2 == 0) Dispatchers.Default else Dispatchers.IO
            launch(dispatcher) {
                repeat(operationsPerThread) { i ->
                    when (i % 3) {
                        0 -> simulator.start()
                        1 -> simulator.stop()
                        else -> simulator.reset()
                    }
                }
            }
        }
        jobs.joinAll()

        simulator.reset()
        val tel = simulator.telemetry.value
        assertEquals(0.0, tel.distanceMeters, 0.0001)
        assertEquals(0L, tel.elapsedTimeSeconds)

        testScope.cancel()
    }

    @Test
    fun testDefaultRideRepositoryConcurrentLifecycleTransitions() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val fakeBle = RideRepositorySensorReconnectTest.FakeBleSensorManager()
        val locationTracker = LocationTracker()
        val wearOsManager = WearOsManager(scope = testScope)
        val repository = DefaultRideRepository(
            locationTracker = locationTracker,
            bleSensorManager = fakeBle,
            wearOsManager = wearOsManager,
            scope = testScope
        )

        val totalCallers = 8
        val cyclesPerCaller = 50

        val jobs = (1..totalCallers).map { index ->
            val dispatcher = if (index % 2 == 0) Dispatchers.Default else Dispatchers.IO
            launch(dispatcher) {
                repeat(cyclesPerCaller) { i ->
                    when (i % 4) {
                        0 -> repository.startRide(useSimulator = false)
                        1 -> repository.pauseRide()
                        2 -> repository.resumeRide(useSimulator = false)
                        else -> repository.resetRide()
                    }
                    delay(2L)
                }
            }
        }
        jobs.joinAll()

        repository.resetRide()
        assertEquals(RideStatus.IDLE, repository.rideStatus.value)
        assertEquals(0.0, repository.telemetry.value.distanceMeters, 0.0001)

        testScope.cancel()
    }
}
