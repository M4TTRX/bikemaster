---
id: "049"
title: Build Dynamic Row 1 climb/zone components and adaptive 4-bar climbing HR
type: chore
priority: P1
status: done
area: app
effort: M
audit_ref: []
depends_on: ["044", "047"]
assignee:
---

# 049 — Build Dynamic Row 1 climb/zone components and adaptive 4-bar climbing HR

## Problem
In the Split-Screen Map HUD:
1. The 3×2 metrics grid must grow vertically (`Modifier.weight(1f)`, `Arrangement.SpaceEvenly`) so there is zero dead whitespace, with all numeric values in **pure white (`#FFFFFF`)** `Roboto Flex (width = 65f, weight = 700)`.
2. **Row 1 (Top Row)** is context-aware based on the current part of the route (`DynamicTopRowState`) and must animate smoothly between:
   - **Approach (`ApproachHill`)**: Left = `DISTANCE DONE`, Right = `NEXT HILL` distance.
   - **In Climb (`InClimb`)**: Left = `HILL DISTANCE` (`done / total km`) with a **horizontal white progress bar** underneath; Right = large `GRADE %` (`7.4%`) with a **small vertical white progress bar** alongside showing the percentage of the hill's height completed.
   - **No Hills Ahead (`NoHillsAhead`)**: Left = `DISTANCE DONE`, Right = `TIME IN ZONE` (formatted time spent in the active heart rate zone).
3. **Rows 2 & 3 (Bottom 4 Slots)** remain user-customizable via long-press (`cockpitTiles`).
4. **Floating 4-Bar Heart Rate (`HeartRateZoneCapsules`)** is the sole colored readout and must animate to a larger stance when `DynamicTopRowState is InClimb`.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Sections 1, 3.4 & 5)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (States 5, 6, and 7)
- **Existing Code**: [`BottomMetricsGrid.kt`](../../app/src/main/java/com/velo/app/ui/components/BottomMetricsGrid.kt), [`HeartRateZoneCapsules.kt`](../../app/src/main/java/com/velo/app/ui/components/HeartRateZoneCapsules.kt)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Update `HeartRateZoneCapsules.kt`:
   - Add support for floating HUD placement (`compactHud: Boolean = false`, `isClimbing: Boolean = false`).
   - Animate BPM font size (`animateFloatAsState`) and capsule bar dimensions smoothly between standard floating HUD (`34.sp` BPM, `96.dp x 8.dp` 4-bar row) and enlarged In-Climb HUD (`46.sp` BPM, `128.dp x 12.dp` 4-bar row), keeping the 4-bar physiological zone color system (`#38BDF8`, `#22C55E`, `#F97316`, `#EF4444`, `#444444`).
2. Create `DynamicRouteTopRow` in `com.velo.app.ui.components.DynamicRouteTopRow`:
   - Uses `AnimatedContent` with vertical slide + fade and `SizeTransform` to transition smoothly between `ApproachHill`, `InClimb`, and `NoHillsAhead`.
   - Renders all digits in pure `#FFFFFF` (`getRobotoFlexFont(width = 65f, weight = 700)`), horizontal distance progress bar (`#1E2125` track, `#FFFFFF` fill, `height = 10.dp`), and vertical height progress bar (`#1E2125` track, `#FFFFFF` bottom-up fill, `width = 12.dp, height = 44.dp`).
3. Update `BottomMetricsGrid.kt`:
   - When `navigationState != null`, render `DynamicRouteTopRow` as Row 1 and the 4 user-customizable sensor slots as Rows 2 & 3, using `Arrangement.SpaceEvenly` so the 3 rows expand to fill all available vertical height.

## Testing & Validation Directives
- Run `./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`.
- Verify that all metric numbers in `DynamicRouteTopRow` and `BottomMetricsGrid` use `#FFFFFF` (`Color.White` / `onSurface`) and that only `HeartRateZoneCapsules` uses zone colors.

## Acceptance criteria
- [x] `DynamicRouteTopRow` animates between `ApproachHill`, `InClimb` (with horizontal distance bar & vertical height bar), and `NoHillsAhead` (`TIME IN ZONE`).
- [x] All metric digits are pure white `#FFFFFF` (`Roboto Flex wdth=65, wght=700`); only `HeartRateZoneCapsules` uses zone colors and enlarges when climbing.
- [x] `BottomMetricsGrid` expands vertically to use all available space and preserves long-press customization on the 4 user sensor slots.
- [x] Build, unit tests, Detekt, and Lint pass (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Top-level `RideDashboardScreen` map/no-map container transition (covered in ticket `050`).

## Resolution
- Updated `HeartRateZoneCapsules` with `compactHud` and `isClimbing` parameters, animating dimensions (96dp -> 128dp width, 8dp -> 12dp height) and BPM font size (34sp -> 46sp) on climbs.
- Created `DynamicRouteTopRow` transitioning between `ApproachHill` (Distance Done + Next Hill), `InClimb` (Hill Distance with horizontal progress bar + Grade with vertical height bar), and `NoHillsAhead` (Distance Done + Time in Zone).
- Updated `BottomMetricsGrid` to seamlessly integrate `DynamicRouteTopRow` when `navigationState != null` while maintaining slots 2-5 customizable via long-press, expanding with `Arrangement.SpaceEvenly`.
- Verified pure white `#FFFFFF` metric readouts and zero borders. All tests and checks passed (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
