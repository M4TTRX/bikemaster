---
id: "047"
title: Bundle Barlow Condensed Italic speed font and build animated route action controls
type: chore
priority: P1
status: done
area: app
effort: S
audit_ref: []
depends_on: ["043"]
assignee:
---

# 047 — Bundle Barlow Condensed Italic speed font and build animated route action controls

## Problem
Per the finalized visual specification:
1. Hero Speed uses **Barlow Condensed Bold Italic** in pure white (`#FFFFFF`) in both full-cockpit (`156.sp`) and split-screen map HUD (`86.sp`) modes.
2. In `RideStatus.IDLE`, `BottomActionControls` must split into a compact left route button (`Load GPX` when no route is active, morphing into a crimson `Remove` button when a route is active) and a right `Start Ride` button.
3. In `RideStatus.RECORDING`, `BottomActionControls` must smoothly animate into a compact centered `Pause` pill (`height = 36.dp`–`40.dp`) to maximize vertical space for the map and 3×2 metrics grid.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Sections 1 & 5)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (`bottomControlsHtml` & `.speed-font-barlow`)
- **Existing Code**: [`app/src/main/java/com/velo/app/ui/components/BottomActionControls.kt`](../../app/src/main/java/com/velo/app/ui/components/BottomActionControls.kt), [`SpeedDisplay.kt`](../../app/src/main/java/com/velo/app/ui/components/SpeedDisplay.kt)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Bundle `barlow_condensed_bold_italic.ttf` in `app/src/main/res/font/` and expose `BarlowCondensedSpeedFontFamily` in `Theme.kt`.
2. Update `SpeedDisplay.kt` to use `BarlowCondensedSpeedFontFamily` (white `#FFFFFF`) and support a `compactMode: Boolean = false` parameter (or animated font size) so it renders at `156.sp` in full-cockpit mode and `86.sp` left-aligned with top `"SPEED • KM/H"` label in split-screen map mode.
3. Update `BottomActionControls.kt`:
   - Accept `hasActiveRoute: Boolean = false`, `onLoadRouteClick: () -> Unit = {}`, and `onRemoveRouteClick: () -> Unit = {}`.
   - In `RideStatus.IDLE`:
     - Left pill: `AnimatedContent` switching between `Load GPX` (`#1E2125` surface, `#4ADE80` map icon + `"Load GPX"`) when `!hasActiveRoute` and `Remove` (`#3A1D1D` surface, `#FFDAD6` close icon + `"Remove"`) when `hasActiveRoute`.
     - Right pill (`Modifier.weight(1f)`): `Start Ride` button (`#272A30` surface, white text).
   - In `RideStatus.RECORDING`:
     - Smoothly animate via `AnimatedContent` + `animateContentSize` to a compact centered `Pause` pill (`height = 38.dp`, `padding(horizontal = 28.dp)`, `#1E2125` surface).
   - Maintain strict Zero-Border Policy (`Modifier.border` is forbidden).

## Testing & Validation Directives
- Run `./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`.
- Verify zero borders (`Modifier.border`) in `BottomActionControls.kt` and `SpeedDisplay.kt`.

## Acceptance criteria
- [x] `BarlowCondensedSpeedFontFamily` bundled and used in `SpeedDisplay` for both full-cockpit and compact floating HUD modes.
- [x] `BottomActionControls` implements animated `Load GPX` ↔ `Remove` pill on the left + `Start Ride` on the right in `IDLE`, and compact centered `Pause` pill in `RECORDING`.
- [x] All checks pass (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Route Picker sheet and Route Preview screen (covered in ticket `048`).

## Resolution
- Bundled `barlow_condensed_bold_italic.ttf` in `app/src/main/res/font/` and exposed `BarlowCondensedSpeedFontFamily` in `Theme.kt`.
- Updated `SpeedDisplay.kt` to use `BarlowCondensedSpeedFontFamily` in `#FFFFFF`, with `compactMode` parameter rendering `86.sp` with top `"SPEED • KM/H"` label, and full-cockpit mode rendering `156.sp` with bottom unit.
- Updated `BottomActionControls.kt` with `AnimatedContent`: `IDLE` features left `Load GPX` ↔ `Remove` pill and right `Start Ride` button; `RECORDING` animates into a compact centered 38.dp `Pause` pill.
- Maintained zero borders project-wide.
- All verification checks passed (`./gradlew :app:assembleDebug :app:testDebugUnitTest detekt lintDebug`).
