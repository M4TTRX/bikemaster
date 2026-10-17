---
id: "046"
title: Integrate MapLibre Native SDK, OLED vector style, and oversized rider puck
type: chore
priority: P1
status: done
area: app
effort: M
audit_ref: []
depends_on: ["041"]
assignee:
---

# 046 — Integrate MapLibre Native SDK, OLED vector style, and oversized rider puck

## Problem
Velo needs a battery-saving, pitch-black (`#000000`) OpenStreetMap vector map component (`VeloMapLibreCanvas`) powered by MapLibre Native and OpenFreeMap vector tiles, displaying dark botanical parks (`#081B12`), dashed teal bike lanes (`#14B8A6`), dark slate roads (`#181C23` / `#2A303C`), dual-tone GPX breadcrumbs, top/bottom legibility vignettes, and an oversized rider location puck.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 4)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (`mapSvgHtml` & `.map-vignette-top` / `.map-vignette-bottom`)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Add `org.maplibre.gl:android-sdk` to `gradle/libs.versions.toml` and `app/build.gradle.kts`, and ensure `INTERNET` permission is declared in `app/src/main/AndroidManifest.xml` for downloading OpenFreeMap vector tiles.
2. Create `app/src/main/assets/map_style_oled.json` referencing OpenFreeMap vector tiles (`https://tiles.openfreemap.org/planet`) with:
   - `background`: `#000000`
   - `park` / woodland polygons: `#081B12` with `#17422E` labels
   - Minor roads: `#181C23`, primary/main roads: `#2A303C`
   - Bike lanes / cycleways (`class=track` / `subclass=cycleway` / `bicycle=designated`): dashed teal `#14B8A6`
3. Build `VeloMapLibreCanvas` in `com.velo.app.ui.map.VeloMapLibreCanvas`:
   - Manages `MapView` lifecycle (`DisposableEffect` with `LocalLifecycleOwner`) safely and disables MapLibre's default compass/attribution/logo clutter or styles attribution subtly in dark grey.
   - Renders GeoJSON layers for:
     - **Ridden GPX track** (`#525866` dashed line),
     - **Upcoming GPX track** (`#4ADE80` emerald on flat/approach, `#F97316` orange along active climb segments) with directional chevrons,
     - **Off-course tether** (`#EF4444` dashed line when `isOffCourse == true`), and
     - **Oversized Rider Location Puck** (pulsing outer halo + forward heading cone + `30dp` disc with directional navigation arrow).
   - Supports two camera modes:
     - **Preview Overview Mode**: fits the full `GpxRoute` bounding box (`CameraUpdateFactory.newLatLngBounds`).
     - **Active Heading-Up Navigation Mode**: follows `(latitude, longitude)` with course-up camera bearing (`bearingDegrees`) and zoom `16.0`, plus top (`96.dp`) and bottom (`144.dp`) pitch-black `#000000` legibility gradient vignettes.

## Testing & Validation Directives
- Write unit tests for `GpxGeoJsonBuilder` (`app/src/test/java/com/velo/app/ui/map/GpxGeoJsonBuilderTest.kt`) verifying GeoJSON feature generation for ridden vs upcoming segments, climb segment coloring, and off-course tether coordinates.
- Verify `app/src/main/assets/map_style_oled.json` is valid JSON and contains `#000000` background, park layers, road layers, and bike lane layers.
- Run `./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`.

## Acceptance criteria
- [x] MapLibre Native SDK added and compiles cleanly in `:app`.
- [x] `map_style_oled.json` defines `#000000` background, `#081B12` parks, `#181C23`/`#2A303C` roads, and `#14B8A6` dashed bike lanes.
- [x] `VeloMapLibreCanvas` renders ridden/upcoming GPX tracks, climb highlights, oversized rider puck, and top/bottom black vignettes.
- [x] Unit tests in `GpxGeoJsonBuilderTest` and build checks pass (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Connecting `VeloMapLibreCanvas` to the Route Preview sheet or Split-Screen Dashboard (covered in tickets `048` and `050`).

## Resolution
- Integrated `org.maplibre.gl:android-sdk:11.5.2` into `gradle/libs.versions.toml` and `app/build.gradle.kts`.
- Declared `android.permission.INTERNET` in `app/src/main/AndroidManifest.xml` and initialized `MapLibre.getInstance(this)` in `VeloApplication.kt`.
- Built `map_style_oled.json` with pure black background `#000000`, muted park fills (`#081B12`), dark slate road network (`#181C23` / `#2A303C`), and dashed teal bike lanes (`#14B8A6`).
- Created `GpxGeoJsonBuilder` converting GPX routes and rider telemetry into GeoJSON layers (ridden dashed `#525866`, upcoming emerald `#4ADE80` / climb orange `#F97316`, off-course tether `#EF4444`, and rider puck).
- Implemented `VeloMapLibreCanvas` with Compose `AndroidView`, lifecycle observer, overview/heading-up camera updates, and top/bottom pitch-black legibility gradient overlays.
- Verified all unit tests and static analysis with `./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`.
