---
id: "044"
title: Breadcrumb navigation engine, off-course detector, and HR zone time tracker
type: chore
priority: P1
status: done
area: app
effort: M
audit_ref: []
depends_on: ["041", "042"]
assignee:
---

# 044 — Breadcrumb navigation engine, off-course detector, and HR zone time tracker

## Problem
When riding with an active `GpxRoute`, Velo must continuously match the rider's GPS coordinates against the GPX polyline to compute:
1. Ridden vs upcoming track split point,
2. Off-course status (`> 35m` threshold with `<= 25m` rejoin hysteresis),
3. Dynamic Row 1 state (`ApproachHill` with `NEXT HILL` distance, `InClimb` with hill distance/height progress and current grade %, or `FlatOrPostHills` with `TIME IN ZONE`), and
4. Time spent in the active Heart Rate Zone (`timeInCurrentHrZoneSeconds`).

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 3.4)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (States 5, 6, and 7)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Extend `RideAccumulator` (and `RideTelemetry`) to track:
   - Current GPS position & heading (`latitude: Double?`, `longitude: Double?`, `bearingDegrees: Float`).
   - Cumulative seconds spent per `HeartRateZone` during `RideStatus.RECORDING` (`hrZoneSeconds: Map<HeartRateZone, Long>` and `activeHrZoneSeconds: Long`), incremented on each 1Hz `onTimerTick` when `heartRateZone != null` and not paused.
2. Create `RouteNavigationEngine` in `com.velo.app.data.gpx.RouteNavigationEngine`:
   - Projects `(latitude, longitude)` onto the nearest segment of `GpxRoute.points` (using a forward-biased search window around `lastMatchedSegmentIndex` to handle out-and-back or figure-8 routes, falling back to global search if $> 100\text{m}$ away).
   - Evaluates off-course state: triggers `isOffCourse = true` when perpendicular distance $> 35.0\text{m}$ and clears when $\le 25.0\text{m}$, computing `offCourseDistanceMeters`, `nearestTrackLatitude`, `nearestTrackLongitude`, and relative rejoin direction (`Left` / `Right` / `Ahead` / `Behind`).
   - Produces `DynamicTopRowState`:
     - `InClimb(climbIndex, totalClimbs, hillDistanceDoneMeters, hillLengthMeters, distanceProgressFraction, hillHeightDoneMeters, hillTotalGainMeters, heightProgressFraction, currentGradePercent)` when matched route distance is inside a `ClimbSegment`.
     - `ApproachHill(distanceDoneMeters, nextHillDistanceAwayMeters, nextHillGainMeters)` when a `ClimbSegment` lies ahead.
     - `NoHillsAhead(distanceDoneMeters, timeInHrZoneSeconds)` when no hills remain ahead (or route is flat).

## Testing & Validation Directives
- Create `app/src/test/java/com/velo/app/data/gpx/RouteNavigationEngineTest.kt`:
  - Verify point-to-segment projection accuracy and monotonic progress along a multi-point track.
  - Verify off-course trigger at `45m` ($> 35\text{m}$), persistence at `30m`, and clearing at `20m` ($\le 25\text{m}$ hysteresis).
  - Verify transition from `ApproachHill` → `InClimb` (checking horizontal distance fraction, vertical height fraction, and grade %) → `NoHillsAhead` (checking `timeInHrZoneSeconds`).
- Add unit tests in `RideAccumulatorTest.kt` verifying `timeInCurrentHrZoneSeconds` accumulates accurately across HR zones during `RECORDING` and pauses during `PAUSED`.
- Run `./gradlew :app:testDebugUnitTest detekt lintDebug`.

## Acceptance criteria
- [x] `RideTelemetry` exposes rider coordinates, bearing, `timeInHrZoneSeconds`, and `RouteNavigationState?`.
- [x] `RouteNavigationEngine` computes track split index, off-course hysteresis ($35\text{m} / 25\text{m}$), and `DynamicTopRowState` (`ApproachHill`, `InClimb`, `NoHillsAhead`).
- [x] Unit tests in `RouteNavigationEngineTest` and `RideAccumulatorTest` pass (`./gradlew :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Resolution
- Implemented `DynamicTopRowState` and `RouteNavigationState` in `NavigationModels.kt`.
- Extended `RideAccumulator` with GPS location coordinates, bearing, and 1Hz HR zone time tracking.
- Created `RouteNavigationEngine` with Equirectangular point-to-segment projection, forward search window, $35\text{m} / 25\text{m}$ off-course hysteresis, and `ApproachHill` / `InClimb` / `NoHillsAhead` state machine.
- Exposed `navigationState: StateFlow<RouteNavigationState?>` on `RideViewModel`.
- Verified with comprehensive unit test suites in `RouteNavigationEngineTest` and `RideAccumulatorTest`. Passed `./gradlew :app:testDebugUnitTest detekt lintDebug`.

## Out of scope
UI rendering of the progress bars or map layers (covered in tickets `046` and `049`).
