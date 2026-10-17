---
id: "051"
title: "Replace hardcoded emerald green with system dynamic accent, blue route/arrival, and orange climbs"
status: done
priority: high
depends_on: ["050"]
---

# 051 — System Dynamic Accent & Strict Physiological/Map Color Discipline

## Objective
Eliminate the overuse of hardcoded emerald green (`#4ADE80` and `#14B8A6`) across the Velo UI and GPX map. Enforce strict color discipline:
1. **System Dynamic Accent (`MaterialTheme.colorScheme.primary` / `primaryContainer` / `onPrimary` / `onPrimaryContainer`)** for all general UI interactive accents (buttons, action icons, route source icons, active indicators, active sensor badges).
2. **Physiological 4-Color Palette** (`#38BDF8` Blue, `#22C55E` Green, `#F97316` Orange, `#EF4444` Red) strictly reserved for Heart Rate zones, with:
   - **Orange (`#F97316`)** also used for **climbs/hills** (map climb segments, elevation profile climb fills/strokes, climb badges).
   - **Blue (`#38BDF8`)** used for the **map route baseline, elevation profile baseline, rider puck, and map arrival marker** (`buildArrivalPointGeoJson`).

## Exact File Changes

### 1. `app/src/main/java/com/velo/app/ui/map/GpxGeoJsonBuilder.kt`
- Change `COLOR_UPCOMING_FLAT` from `"#4ADE80"` to `"#38BDF8"` (Blue).
- Keep `COLOR_UPCOMING_CLIMB = "#F97316"` (Orange) and `COLOR_OFF_COURSE_TETHER = "#EF4444"` (Red).
- Add `const val COLOR_ARRIVAL = "#38BDF8"`.
- Add `fun buildArrivalPointGeoJson(route: GpxRoute): String`:
  - If `route.points.isEmpty()`, return `EMPTY_FEATURE_COLLECTION`.
  - Otherwise take `val last = route.points.last()` and return a GeoJSON `FeatureCollection` with a single `Point` feature at `[${last.longitude},${last.latitude}]` and properties `{"color":"$COLOR_ARRIVAL"}`.

### 2. `app/src/main/java/com/velo/app/ui/map/VeloMapLibreCanvas.kt`
- Add constants:
  - `private const val SOURCE_ARRIVAL = "source-gpx-arrival"`
  - `private const val LAYER_ARRIVAL_HALO = "layer-gpx-arrival-halo"`
  - `private const val LAYER_ARRIVAL_CORE = "layer-gpx-arrival-core"`
- In `initMapLayers(style: Style)`:
  - Add `GeoJsonSource(SOURCE_ARRIVAL)` and two `CircleLayer`s for the arrival destination marker in **Blue (`#38BDF8`)**:
    - `LAYER_ARRIVAL_HALO`: `circleRadius(14f)`, `circleColor(GpxGeoJsonBuilder.COLOR_ARRIVAL)`, `circleOpacity(0.35f)`
    - `LAYER_ARRIVAL_CORE`: `circleRadius(7f)`, `circleColor(GpxGeoJsonBuilder.COLOR_ARRIVAL)`, `circleStrokeWidth(2.5f)`, `circleStrokeColor("#FFFFFF")`
  - Update the Rider location puck (`LAYER_PUCK_HALO` and `LAYER_PUCK_DISC`) from `"#14B8A6"` to `GpxGeoJsonBuilder.COLOR_ARRIVAL` (`"#38BDF8"`).
- In `updateMapSources(...)`:
  - Populate `SOURCE_ARRIVAL` using `if (route != null) GpxGeoJsonBuilder.buildArrivalPointGeoJson(route) else GpxGeoJsonBuilder.EMPTY_FEATURE_COLLECTION`.

### 3. `app/src/main/java/com/velo/app/ui/navigation/ElevationProfileCanvas.kt`
- Replace `val emeraldColor = Color(0xFF4ADE80)` with `val baselineBlueColor = Color(0xFF38BDF8)` so the baseline elevation curve and fill use `#38BDF8` Blue while climbs remain `Color(0xFFF97316)` Orange.

### 4. `app/src/main/java/com/velo/app/ui/navigation/GpxRoutePreviewSheet.kt`
- Line 143: Change `val climbBadgeColor = if (route.climbs.isNotEmpty()) Color(0xFFF97316) else Color(0xFF4ADE80)` to use `MaterialTheme.colorScheme.primary` when `route.climbs.isEmpty()`.
- Line 319: Change the "Confirm Route" button background from `Color(0xFF4ADE80)` to `MaterialTheme.colorScheme.primary` and its text/icon tint from `Color(0xFF000000)` to `MaterialTheme.colorScheme.onPrimary`.

### 5. `app/src/main/java/com/velo/app/ui/navigation/RouteSourceSheet.kt`
- Replace all `Color(0xFF4ADE80)` icon tints and backgrounds (`0xFF4ADE80.copy(alpha = 0.14f)`) with `MaterialTheme.colorScheme.primary` and `MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)`.

### 6. `app/src/main/java/com/velo/app/ui/components/BottomActionControls.kt`
- Replace `Color(0xFF4ADE80)` on the "Load GPX" ripple/icon and the "START RIDE" play icon with `MaterialTheme.colorScheme.primary`.

### 7. `app/src/main/java/com/velo/app/ui/dashboard/RideDashboardScreen.kt`
- Line 272: In `ActiveRouteTopPill`, change `val dotColor = if (isClimbing) Color(0xFFF97316) else Color(0xFF4ADE80)` to `val dotColor = if (isClimbing) Color(0xFFF97316) else MaterialTheme.colorScheme.primary`.

### 8. `app/src/main/java/com/velo/app/ui/components/SensorStatusDialog.kt`
- Lines 436 & 443: Replace hardcoded green active sensor badge (`Color(0xFF1B3828)` / `Color(0xFF4ADE80)`) with `MaterialTheme.colorScheme.primaryContainer` and `MaterialTheme.colorScheme.onPrimaryContainer`.

### 9. Unit Tests (`app/src/test/java/com/velo/app/ui/map/GpxGeoJsonBuilderTest.kt`)
- Verify `COLOR_UPCOMING_FLAT == "#38BDF8"` and `COLOR_ARRIVAL == "#38BDF8"`.
- Add `testArrivalPointGeoJson()` testing empty route and non-empty route arrival point coordinates and `#38BDF8` color property.
- Note: Do NOT touch `testMapStyleOledJsonIsValidAndContainsRequiredLayers` in `051` if `052` is updating `map_style_oled.json`, or coordinate with `052`.

## Acceptance Criteria & Verification
- Zero occurrences of `0xFF4ADE80`, `#4ADE80`, or `#14B8A6` remain in `app/src/main/java/`.
- `./gradlew :app:testDebugUnitTest :app:detekt` passes cleanly.
