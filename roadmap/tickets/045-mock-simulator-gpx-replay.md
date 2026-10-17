---
id: "045"
title: Extend MockRideSimulator and DefaultRideRepository to replay active GPX routes
type: chore
priority: P1
status: done
area: app
effort: S
audit_ref: []
depends_on: ["043", "044"]
assignee:
---

# 045 — Extend MockRideSimulator and DefaultRideRepository to replay active GPX routes

## Problem
Per Velo's core invariant in [`AGENTS.md`](../../AGENTS.md), when `mock_simulator_enabled` is ON, `DefaultRideRepository` uses `MockRideSimulator` on any device (emulator or physical phone). To test and verify GPX breadcrumb navigation, climb transitions (`ApproachHill` → `InClimb` → `NoHillsAhead`), heading-up map rotation, and off-course alerts without physically riding outdoors, `MockRideSimulator` must automatically traverse the active `GpxRoute` when one is loaded.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 2)
- **Core Invariant**: [`AGENTS.md`](../../AGENTS.md) ("Mock Simulator on Hardware")
- **Existing Code**: [`app/src/main/java/com/velo/app/sensors/MockRideSimulator.kt`](../../app/src/main/java/com/velo/app/sensors/MockRideSimulator.kt)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Update `MockRideSimulator`:
   - Add `setActiveRoute(route: GpxRoute?)` guarded by `stateLock`.
   - When an active `GpxRoute` is present, interpolate the simulated rider's `(latitude, longitude, elevation, bearingDegrees)` along `route.points` based on `newDistance % route.totalDistanceMeters`.
   - Adjust simulated speed realistically based on the current point's `smoothedGradePercent` (e.g., slower ~14–18 km/h and higher HR Zone 4 Peak `168–176 BPM` when inside a `ClimbSegment`, and faster ~32–38 km/h in Zone 3 Cardio on flat/descent segments).
   - Provide a built-in sample fallback alpine route (`SampleGpxRoutes.galibierLoop()`) so developers and automated UI tests can load a realistic 3-climb route with one tap even on a fresh emulator with no local `.gpx` files on `/sdcard`.
2. Wire `RouteRepository.activeRoute` into `DefaultRideRepository` and `RouteNavigationEngine` so both real GPS rides and simulated rides emit complete `RouteNavigationState` updates inside `RideTelemetry`.

## Testing & Validation Directives
- Add unit tests in `app/src/test/java/com/velo/app/sensors/MockRideSimulatorTest.kt` and `DefaultRideRepositoryTest.kt`:
  - Verify that with `activeRoute` set, `MockRideSimulator` advances `(latitude, longitude, bearingDegrees)` along the GPX track and triggers `ApproachHill` and `InClimb` states in `RouteNavigationState`.
  - Verify that without `activeRoute`, `MockRideSimulator` preserves its existing behavior without regression.
- Run `./gradlew :app:testDebugUnitTest detekt lintDebug`.

## Acceptance criteria
- [x] `MockRideSimulator` interpolates position, bearing, slope-adjusted speed, and climb HR along `activeRoute` when a GPX route is loaded.
- [x] Built-in sample GPX route (`Col du Galibier` / multi-climb test track) is available via a `SampleGpxRouteSource` for instant emulator/device testing.
- [x] `DefaultRideRepository` combines `RouteRepository.activeRoute` and `RouteNavigationEngine` into `RideTelemetry`.
- [x] Unit tests pass (`./gradlew :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Resolution
- Extended `MockRideSimulator` with `setActiveRoute`, interpolating coordinates, heading, altitude, and applying realistic grade-aware cycling kinetics (slower climbing speed, Zone 4 HR, higher watts during climbs).
- Created `SampleGpxRoutes.galibierLoop()` and `SampleGpxRouteSource` providing a zero-setup 24km / 3-climb alpine route.
- Wired `DefaultRideRepository.attachRouteRepository` and `setActiveRoute` to synchronize routes across simulator and the navigation pipeline, emitting live `RouteNavigationState` in `telemetry`.
- Created and passed unit test suites in `MockRideSimulatorTest` and `DefaultRideRepositoryNavigationTest`. Verified `./gradlew :app:testDebugUnitTest detekt lintDebug`.

## Out of scope
MapLibre View rendering (covered in ticket `046`).

