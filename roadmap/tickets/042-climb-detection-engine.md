---
id: "042"
title: GPX climb and hill detection engine with steep-incline rule
type: chore
priority: P1
status: done
area: app
effort: S
audit_ref: []
depends_on: ["041"]
assignee:
---

# 042 — GPX climb and hill detection engine with steep-incline rule

## Problem
To drive the Route Preview climb highlights and the dynamic top row in the Split-Screen HUD (`NEXT HILL` distance on approach, and `HILL DISTANCE` + `GRADE %` + vertical height progress bar when climbing), Velo needs a deterministic `ClimbDetector` that identifies hills from a parsed list of `GpxTrackPoint`s—including both longer moderate climbs and shorter, steeper walls.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 3.3)
- **Visual Mock**: [`docs/mocks/gpx-navigation-hud.html`](../../docs/mocks/gpx-navigation-hud.html) (States 3, 5, and 6)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Create `ClimbDetector` in `com.velo.app.data.gpx.ClimbDetector`:
   - Smooth raw point elevations over a rolling $50\text{m}$ horizontal window and populate `smoothedGradePercent` on each `GpxTrackPoint`.
   - Identify contiguous climbing intervals where grade is positive, bridging short flat or false-flat dips (`length < 150m` and `elevationDrop < 10m`) into a single continuous climb so a brief mid-climb leveling doesn't split a hill in two.
   - Qualify a candidate interval as a `ClimbSegment` if it satisfies **either**:
     - **Standard Hill**: `lengthMeters >= 400.0`, `avgGradePercent >= 3.0f`, and `elevationGainMeters >= 20.0`.
     - **Steep Incline Rule**: `lengthMeters >= 150.0`, `avgGradePercent >= 6.0f`, and `lengthMeters * avgGradePercent >= 1200.0` (e.g. a punchy $200\text{m}$ wall at $6.5\%$ or $150\text{m}$ at $8.5\%$).
2. Wire `ClimbDetector.detectClimbs(points)` into `GpxParser` so `GpxRoute.climbs` is populated automatically upon parsing.

## Testing & Validation Directives
- Create `app/src/test/java/com/velo/app/data/gpx/ClimbDetectorTest.kt` testing:
  - Flat/rolling route ($< 2\%$ grade): returns `emptyList()`.
  - Standard climb ($1.2\text{ km}$ at $5.0\%$ grade, $+60\text{m}$): detects 1 `ClimbSegment` with accurate start/end distances and average grade.
  - Short steep wall ($180\text{m}$ at $8.0\%$ grade, $+14.4\text{m}$): detected via the Steep Incline Rule.
  - Climb with a $100\text{m}$ flat bridge in the middle: merged into 1 single `ClimbSegment` rather than split into 2.
  - Route with missing `<ele>` tags: returns `emptyList()`.
- Run `./gradlew :app:testDebugUnitTest detekt lintDebug`.

## Acceptance criteria
- [x] `ClimbDetector` implements 50m smoothing, dip bridging ($< 150\text{m}$), standard hill qualification, and the steep-incline rule.
- [x] `GpxParser` populates `GpxRoute.climbs` using `ClimbDetector`.
- [x] Unit tests in `ClimbDetectorTest` pass (`./gradlew :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Real-time rider position matching along the climb (covered in ticket `044`).

## Resolution
- Created `com.velo.app.data.gpx.ClimbDetector` implementing both Standard Climb qualification ($\ge 400\text{m}$, $\ge 3.0\%$, $\ge 20\text{m}$) and Steep Incline Rule qualification ($\ge 150\text{m}$, $\ge 6.0\%$, $\text{length} \times \text{grade} \ge 1200$).
- Handled dip bridging for brief false flats/descents ($< 150\text{m}$ and $< 10\text{m}$ drop) while terminating cleanly at hill summits.
- Wired `ClimbDetector.detectClimbs` directly into `GpxParser.parse` to populate `GpxRoute.climbs`.
- Added unit tests in `ClimbDetectorTest` covering flat routes, standard climbs, short steep walls, mid-climb dip merging, and missing elevation.
- Verified `./gradlew :app:testDebugUnitTest detekt lintDebug` passes with 0 warnings or errors.
