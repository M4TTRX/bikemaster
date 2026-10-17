---
id: "041"
title: GPX domain models, streaming XML parser, and elevation-aware ETA
type: chore
priority: P1
status: done
area: app
effort: S
audit_ref: []
depends_on: []
assignee:
---

# 041 — GPX domain models, streaming XML parser, and elevation-aware ETA

## Problem
Velo needs a lightweight, allocation-safe, dependency-free GPX parser capable of ingesting `<trkpt>` (track points) and `<rtept>` (route points) with optional `<ele>` (elevation) tags, computing cumulative Haversine distances, total elevation gain, and an elevation-aware ride time estimate (`ETA`) for the Route Preview screen.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Sections 3.1 & 3.2)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (State 3: GPX Route Preview)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Create `com.velo.app.model.gpx` models (`GpxTrackPoint`, `ClimbSegment`, `GpxRoute`) marked `@Keep` and `@Serializable`.
2. Implement `GpxParser` in `com.velo.app.data.gpx.GpxParser` using Android's `XmlPullParser` (`org.xmlpull.v1.XmlPullParserFactory` so it runs in both JVM unit tests and on Android without Robolectric):
   - Parse `<name>` from `<metadata>` or `<trk>` (fallback to filename if absent).
   - Extract `<trkpt lat="..." lon="...">` (and fallback to `<rtept>` if `<trkpt>` is empty) along with nested `<ele>`.
   - Compute cumulative Haversine distance (`cumulativeDistanceMeters`) across consecutive points.
   - Compute smoothed elevation gain (using a 50m horizontal rolling window so noisy DEM elevations do not inflate total gain).
   - Calculate `estimatedDurationSeconds` using the elevation-aware formula:
     $$\text{ETA}_{\text{seconds}} = \frac{\text{totalDistanceMeters}}{6.9444} + (\text{totalElevationGainMeters} \times 6.0)$$
     (corresponding to $25\text{ km/h}$ flat speed + $+1\text{ min}$ per $10\text{m}$ climbed / $600\text{ m/h}$ VAM).
   - Reject malformed XML or GPX files with fewer than 2 valid coordinate points by throwing a descriptive `GpxParseException`.

## Testing & Validation Directives
- Create `app/src/test/java/com/velo/app/data/gpx/GpxParserTest.kt` covering:
  - Standard `<trk><trkseg><trkpt>` GPX with `<ele>` tags: verify point count, cumulative distance, total elevation gain, and `estimatedDurationSeconds`.
  - Route-only `<rte><rtept>` GPX without `<ele>` tags: verify `totalElevationGainMeters == 0.0` and flat ETA calculation.
  - Malformed XML, out-of-range coordinates (`lat > 90` or `lon > 180`), and `< 2` points: verify `GpxParseException` is thrown cleanly (never swallowed).
- Run `./gradlew :app:testDebugUnitTest detekt lintDebug` and ensure 0 errors/warnings.

## Acceptance criteria
- [x] `GpxTrackPoint`, `ClimbSegment`, and `GpxRoute` data classes created and serializable.
- [x] `GpxParser` parses `<trkpt>` and `<rtept>` streams off the main thread and computes cumulative distance, smoothed elevation gain, and elevation-aware ETA.
- [x] Unit tests in `GpxParserTest` pass (`./gradlew :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Climb segment categorization (covered in ticket `042`) and file storage/SAF picker (covered in ticket `043`).

## Resolution
- Created `GpxTrackPoint`, `ClimbSegment`, and `GpxRoute` in `com.velo.app.model.gpx` with `@Keep` and `@Serializable`.
- Implemented streaming XML parsing in `com.velo.app.data.gpx.GpxParser` using SAX (`SAXParserFactory`) with 50m rolling altitude smoothing, cumulative Haversine distance, and elevation-aware ETA.
- Added comprehensive unit tests in `com.velo.app.data.gpx.GpxParserTest` verifying tracks, elevation smoothing, routes, ETA formulas, coordinate validation, and malformed XML handling.
- Verified `./gradlew :app:testDebugUnitTest detekt lintDebug` passes with 0 warnings or errors.
