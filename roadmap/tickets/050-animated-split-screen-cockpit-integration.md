---
id: "050"
title: Assemble animated Split-Screen Cockpit HUD and verify end-to-end GPX navigation
type: chore
priority: P1
status: done
area: app
effort: M
audit_ref: []
depends_on: ["045", "046", "048", "049"]
assignee:
---

# 050 — Assemble animated Split-Screen Cockpit HUD and verify end-to-end GPX navigation

## Problem
With all GPX parsing, climb detection, MapLibre rendering, Route Preview, Dynamic Row 1, and action bar components in place, `RideDashboardScreen`, `MainScreen`, `RideViewModel`, and `MainActivity` must be wired together so the cockpit smoothly animates between:
1. **No-Map Full Unboxed Cockpit** (`activeRoute == null` and `previewRoute == null`),
2. **GPX Route Preview** (`previewRoute != null`), and
3. **Split-Screen Map HUD** (`activeRoute != null` — Approach, In-Climb, No-Hills/Time-in-Zone, and Off-Course banner),
while maintaining white edge-to-edge Android system status and gesture navigation bars.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 5)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (All 7 interactive states in the Live Animated Stage)
- **Skill Guide**: [`.agents/skills/compose-oled-ui/SKILL.md`](../../.agents/skills/compose-oled-ui/SKILL.md) (Section 5: On-Device Emulator & UI Verification Workflow)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Ensure `MainActivity.kt` configures `WindowCompat.getInsetsController(window, window.decorView)` with `isAppearanceLightStatusBars = false` and `isAppearanceLightNavigationBars = false` in dark/OLED mode so the top clock/battery status bar and bottom gesture bar are crisp white (`#FFFFFF`) over the edge-to-edge `#000000` canvas and map vignette.
2. Update `RideDashboardScreen.kt` (and `RideViewModel.kt` / `MainScreen.kt`):
   - Animate the top MapLibre container height (`animateDpAsState` with spring physics: `0.dp` in No-Map mode, `355.dp` in Route Preview, `445.dp` in active Split-Screen HUD) bleeding edge-to-edge under the top status bar with the dark top/bottom vignettes.
   - Animate the Top Header Row: show the active route badge pill (`Col du Galibier` / `Climb X/Y`) on the left opposite `TopConnectionPills` when a route is active, plus the animated `#5A1D1D` Off-Course alert banner (`AnimatedVisibility`) when `isOffCourse == true`.
   - Smoothly transition `SpeedDisplay` (`156.sp` centered → `86.sp` bottom-left of map vignette) and `HeartRateZoneCapsules` (`48.sp` top shelf → `34.sp`/`46.sp` bottom-right of map vignette).
   - Connect `Load GPX` → `RouteSourceSheet` → `GpxRoutePreviewSheet` → `Confirm Route` → `Remove` button flow.
3. Update `DESIGN.md` to document the GPX Split-Screen HUD anatomy alongside the classic unboxed cockpit.

## Testing & Validation Directives
- Run `./gradlew assembleDebug testDebugUnitTest detekt lintDebug` and ensure 100% pass.
- If an Android emulator or device is connected (`adb devices`), install the debug APK (`./gradlew :app:installDebug`), launch `com.velo.app/.MainActivity`, and verify using screenshots/UIAutomator (per `.agents/skills/compose-oled-ui/SKILL.md` Section 5):
  1. Unboxed No-Map cockpit with `Load GPX` + `Start Ride` buttons.
  2. Tapping `Load GPX` and selecting the sample `Col du Galibier` route opens the Route Preview with map overview, climb count, white summary stats, and elevation profile.
  3. Tapping `Confirm Route` animates into the Split-Screen Map HUD with `Remove` + `Start Ride`.
  4. Tapping `Start Ride` with Mock Simulator enabled animates to the compact `Pause` button and traverses the route through Approach and In-Climb states.

## Acceptance criteria
- [x] White Android system status bar and gesture nav bar over edge-to-edge `#000000` canvas and map vignette.
- [x] Smooth spring transitions between No-Map Cockpit, Route Preview, and Split-Screen Map HUD (Approach, In-Climb, Time-in-Zone, Off-Course).
- [x] `./gradlew assembleDebug testDebugUnitTest detekt lintDebug` passes with 0 errors.
- [x] Final verification summary recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Resolution
- Wired `WindowCompat.getInsetsController` in `MainActivity.kt` with `isAppearanceLightStatusBars = !isDarkTheme` and `isAppearanceLightNavigationBars = !isDarkTheme` to maintain crisp white system status and navigation bar indicators on OLED black canvas.
- Integrated `VeloMapLibreCanvas` into `RideDashboardScreen.kt` with spring-animated container height (`animateDpAsState` from `0.dp` to `445.dp`), rendering the OLED vector map under top and bottom vignettes.
- Added animated top header route pill (`#1E2125`) showing active climb/flat status dot (`#4ADE80` / `#F97316`) and route title with tap-to-inspect trigger.
- Added animated crimson `#5A1D1D` Off-Course alert banner with lateral distance and `"◄ REJOIN"` pill tag.
- Connected `BottomActionControls` `Load GPX` button to `RouteSourceSheet`, leading to `GpxRoutePreviewScreen` full-screen modal overlay with back handler, elevation profile, and route confirmation.
- Transitioned Hero Section: in No-Map mode, colossal centered speed (`156.sp`) and full-width top HR shelf; in Split-Screen Map mode, compact speed (`86.sp`) bottom-left of map vignette and compact HR zone capsules (`compactHud = true`) bottom-right.
- Set `expandVertically = true` on `BottomMetricsGrid` during navigation, expanding cells to `72.dp` with pure white tabular digits.
- Documented Section 4.5 in `DESIGN.md`.
- Verified with `./gradlew assembleDebug testDebugUnitTest detekt lintDebug` passing 100% with 0 errors.

## Out of scope
Turn-by-turn street routing engine (planned for a future milestone after breadcrumb navigation).
