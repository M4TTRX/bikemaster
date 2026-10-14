---
id: "008"
title: Elevation gain inflated by GPS altitude noise
type: bug
priority: P1
status: done
area: app
effort: M
audit_ref: [B6]
depends_on: ["004"]
assignee: matthieu.roux
---

# 008 — Elevation gain inflated by GPS altitude noise

## Problem
Every positive altitude delta above 0.5 m between consecutive GPS fixes is added to elevation gain. GPS vertical error is typically ±5–15 m, so jitter on flat roads adds up to tens or hundreds of metres of gain that didn't happen.

## Resolution
- Implemented `onAltitudeSample(altitudeMeters, verticalAccuracyMeters)` in `RideAccumulator`:
  - Discards poor fixes (`verticalAccuracyMeters > 25.0f`, negative, or NaN) and non-finite altitudes.
  - Smooths altitude using an exponential moving average (EMA with alpha = 0.04) initialized with a 5-sample buffer.
  - Applies hysteresis (4.5 m threshold) to only count climbs once smoothed altitude rises >= 4.5 m above the last valley.
  - Resets all altitude and elevation state on `RideAccumulator.reset()`.
- Routed GPS altitude and vertical accuracy in `DefaultRideRepository` through `RideAccumulator.onAltitudeSample` and updated `RideTelemetry.elevationGainMeters` from the accumulator.
- Removed naive positive altitude delta accumulation from `RideRepository`.
- Added unit tests in `RideAccumulatorTest` covering flat route with noise, steady climb, climb with noise, descent hysteresis, discarded poor vertical accuracy, non-finite values, and lifecycle state gating.

## Evidence
- [`RideRepository.kt#L299-L302`](../../app/src/main/java/com/velo/app/data/RideRepository.kt)

## Proposed fix
In `RideAccumulator` (ticket 004):
- Smooth altitude (e.g. exponential moving average or a 5-sample median).
- Apply hysteresis: only count a climb once smoothed altitude rises ≥ 3–5 m above the last low point.
- Prefer barometric altitude (`Sensor.TYPE_PRESSURE` → `SensorManager.getAltitude`) when available, falling back to GPS. The barometer can be a follow-up ticket.
- Use `Location.verticalAccuracyMeters` (API 26+) to discard poor fixes.

## Acceptance criteria
- [x] Unit test: a flat route with ±8 m random altitude noise over 30 min gives < 10 m gain
- [x] Unit test: a steady 100 m climb gives 95–105 m gain

## Out of scope
Elevation loss, grade %.
