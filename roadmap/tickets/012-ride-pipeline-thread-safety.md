---
id: "012"
title: Thread-safety of ride pipeline mutable state
type: bug
priority: P2
status: done
area: app
effort: M
audit_ref: [B10]
depends_on: ["004", "005"]
assignee: matthieu.roux
---

# 012 — Thread-safety of ride pipeline mutable state

## Problem
Plain `var` fields are read and written from several threads with no synchronisation:
- `DefaultRideRepository`: `totalPowerJoules`, `lastLocation`, `locationJob`/`speedSensorJob`/`timerJob`. Coroutines on `Dispatchers.Default` (multi-threaded) touch them, as do UI-thread calls (`startRide`, `resetRide`).
- `SingleSensorBleManager`: `lastWheelRevs`, `lastCrankRevs`, etc. Nordic BLE callbacks write them, and main-looper timeout runnables reset them.
- `MockRideSimulator`: `tick`, `totalPowerJoules`.

This can cause lost updates, torn reads and occasional wrong deltas.

## Resolution
- Documented explicit thread-safety models and owning execution contexts/locks for all mutable fields across `DefaultRideRepository`, `RideAccumulator`, `SingleSensorBleManager`, `CscMeasurementParser`, `CyclingPowerMeasurementParser`, and `MockRideSimulator`.
- Configured a dedicated serial coroutine dispatcher (`pipelineDispatcher = Dispatchers.Default.limitedParallelism(1)`) in `DefaultRideRepository` to serialize all asynchronous telemetry flow collections (`wheelSampleFlow`, `getLocationFlow`, `powerFlow`, `cadenceFlow`, `speedFlow`, `timerJob`), eliminating race conditions between concurrent sample streams.
- Guarded `DefaultRideRepository` tracking jobs (`locationJob`, `speedSensorJob`, `timerJob`) and `lastLocation` under `trackingLock` across external caller/UI threads and pipeline coroutines, and guarded paired devices mapping with `pairedDevicesLock`.
- Added atomic `Snapshot` capture in `RideAccumulator` under the instance monitor lock, enabling atomic, consistent multi-metric telemetry updates with zero torn reads.
- Synchronized `CscMeasurementParser` and `CyclingPowerMeasurementParser` state mutations, marked state properties as `@Volatile`, and guarded parser operations in `SingleSensorBleManager` with `parserLock` across Nordic BLE worker threads, `Looper.getMainLooper` timeout handlers, and lifecycle resets.
- Serialized `MockRideSimulator` simulation ticks onto `Dispatchers.Default.limitedParallelism(1)` and guarded `tick`, `totalPowerJoules`, and `simulationJob` under `stateLock`.
- Added multi-threaded stress unit tests in `RideAccumulatorTest` (10k concurrent samples) and a dedicated `RidePipelineConcurrencyTest` suite verifying deterministic accumulation, multi-threaded parser concurrency, and repo lifecycle stability across `Dispatchers.Default` and `Dispatchers.IO`.

## Evidence
- [`RideRepository.kt#L57`](../../app/src/main/java/com/velo/app/data/RideRepository.kt), [`#L90-L95`](../../app/src/main/java/com/velo/app/data/RideRepository.kt)
- [`SingleSensorBleManager.kt#L56-L90`](../../app/src/main/java/com/velo/app/sensors/SingleSensorBleManager.kt)

## Proposed fix
- Run all ride-state mutation on one serial context, e.g. `Dispatchers.Default.limitedParallelism(1)`, or an actor/`Channel` feeding the `RideAccumulator` (tickets 004/005).
- In `SingleSensorBleManager`, post the timeout resets onto the same handler/thread the BLE callbacks run on, or protect the fields with a lock.

## Acceptance criteria
- [x] Every mutable ride-state field has a single, documented owning thread/context
- [x] A stress unit test (e.g. 10k concurrent samples via `runTest` + multiple dispatchers) gives deterministic totals

## Out of scope
Changing the BLE library.
