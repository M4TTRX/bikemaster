---
id: "048"
title: Build OLED Route Picker sheet and animated GPX Route Preview screen
type: chore
priority: P1
status: done
area: app
effort: M
audit_ref: []
depends_on: ["043", "046", "047"]
assignee:
---

# 048 — Build OLED Route Picker sheet and animated GPX Route Preview screen

## Problem
When the cyclist taps `Load GPX`, they need a zero-border OLED bottom sheet (`RouteSourceSheet`) to pick a saved/recent route, load the built-in sample alpine route, or import a `.gpx` file via the Android system file picker (`ACTION_OPEN_DOCUMENT`). Once selected, the app must transition to the **Route Preview** screen showing the full route on the `#000000` map, climb count, total distance, total elevation gain, elevation-aware ETA, an elevation profile curve with orange climb highlights, and `Cancel` / `Confirm Route` controls.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 5, State 2)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (`renderRoutePreviewScreen` & `#anim-preview-sheet`)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Create `RouteSourceSheet` in `com.velo.app.ui.navigation.RouteSourceSheet`:
   - Zero-border OLED `ModalBottomSheet` (`containerColor = Color(0xFF141416)`, `tonalElevation = 0.dp`).
   - Action pill to `"Import GPX File (.gpx)"` launching `ActivityResultContracts.OpenDocument(arrayOf("*/*"))`.
   - Quick-load card for the built-in `"Col du Galibier Alpine Loop (Sample)"` route so users and emulators can test immediately.
   - List of previously imported `savedRoutes` with distance, elevation gain, and a delete button.
2. Create `GpxRoutePreviewSheet` (and `ElevationProfileCanvas`) in `com.velo.app.ui.navigation.GpxRoutePreviewSheet`:
   - Slides up over the bottom half of the screen (`AnimatedVisibility` with `slideInVertically + fadeIn`) while `VeloMapLibreCanvas` displays the full route bounding box at the top.
   - Displays route title, `"X Climbs"` badge, and the 3-column summary card (`#1E2125` tonal surface) with pure white `Roboto Flex (width = 65f, weight = 700)` digits for `DISTANCE`, `ELEV GAIN`, and `EST. TIME`.
   - Renders `ElevationProfileCanvas`: smooth `Canvas` path of altitude vs distance in `#4ADE80` emerald with detected `ClimbSegment` intervals overdrawn in `#F97316` orange (`4.dp` stroke).
   - Bottom row with `Cancel` (`#1E2125` pill) and `Confirm Route` (`#4ADE80` pill with `#000000` bold text).

## Testing & Validation Directives
- Run `./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`.
- Verify zero borders (`Modifier.border` is forbidden) across `RouteSourceSheet` and `GpxRoutePreviewSheet`.

## Acceptance criteria
- [x] `RouteSourceSheet` allows importing `.gpx` files via `OpenDocument`, selecting saved routes, or loading the sample alpine route.
- [x] `GpxRoutePreviewSheet` displays map overview, climb count, white Roboto Flex summary stats (`DISTANCE`, `ELEV GAIN`, `EST. TIME`), and `ElevationProfileCanvas` with orange climb highlights.
- [x] `Cancel` returns to the previous state; `Confirm Route` promotes the route to `activeRoute`.
- [x] Build, unit tests, Detekt, and Lint pass (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Active in-ride climb progress bars (covered in ticket `049`).

## Resolution
- Created `RouteSourceSheet` with zero-border OLED `ModalBottomSheet` (`#141416`), `OpenDocument` GPX file picker, quick-load Galibier sample card, and saved route list with delete action.
- Built `ElevationProfileCanvas` rendering altitude baseline in `#4ADE80` emerald with detected climb segments highlighted in bold `#F97316` orange.
- Implemented `GpxRoutePreviewScreen` with top `VeloMapLibreCanvas(isOverviewMode = true)`, 3-column white Roboto Flex summary card (`DISTANCE`, `ELEV GAIN`, `EST. TIME`), climb count pill, and `Cancel` / `Confirm Route` controls.
- Added `onLoadSampleRouteForPreview` in `RideViewModel`.
- Verified all checks pass (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
