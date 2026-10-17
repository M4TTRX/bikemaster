# GPX Navigation — Agent Learnings & Course-Correction Log

This living document tracks architectural assumptions, discoveries, library quirks, and steering adjustments across the GPX Map & Breadcrumb Navigation tickets (`041`–`050`).

> [!IMPORTANT]
> **Mandatory Rule for Implementer Agents**:
> 1. **Before starting any ticket (`041`–`050`)**: Read this entire file so you inherit any API discoveries or course corrections from earlier tickets.
> 2. **Before marking your ticket `done`**: Add a concise entry under **Section 2 (Ticket Implementation Learnings)** and update **Section 3 (Downstream Steering Notes)** if anything you discovered affects subsequent tickets.

---

## 1. Baseline Decisions & Invariants

- **Visual Reference Mock**: [`docs/mocks/gpx-navigation-hud.html`](../docs/mocks/gpx-navigation-hud.html)
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../docs/gpx-navigation-architecture.md)
- **Color Rule**: All numeric metric digits are **pure white (`#FFFFFF`)** using `Roboto Flex (width = 65f, weight = 700)`. Only Heart Rate uses physiological zone colors via the 4-bar capsule system (`HeartRateZoneCapsules.kt`).
- **Hero Speed Font**: `Barlow Condensed Italic` (`700` weight) in pure white (`#FFFFFF`).
- **Dynamic Row 1 Fallback**: When no hills remain ahead on the active route (or on a flat GPX), the top-right slot of Row 1 displays **`TIME IN ZONE`** (duration spent in the active heart rate zone).
- **Edge-to-Edge Bars**: Top Android status bar and bottom gesture navigation bar must remain visible with white icons/handle against the `#000000` canvas and top map vignette.

---

### Ticket 041 — GPX domain models, streaming XML parser, and elevation-aware ETA
- **Status**: done
- **Key Decisions / Findings**:
  - Implemented `GpxParser` using Java / Android standard `SAXParserFactory` (`org.xml.sax.helpers.DefaultHandler`). Unlike `XmlPullParserFactory` which returns `null` in unmocked local JVM unit tests when `unitTests.isReturnDefaultValues = true`, standard SAX is available in both Android SDK runtime (API 1+) and the standard JDK, executing fast streaming XML parsing without extra dependencies or Robolectric.
  - Implemented 50m horizontal rolling average elevation smoothing over coordinate distance arrays, calculating smoothed grade percent per point and total smoothed elevation gain.
  - ETA calculation precisely matches formula $\text{ETA} = \frac{\text{dist}}{6.9444} + (\text{gain} \times 6.0)$.
- **Deviations from Blueprint (if any)**:
  - Switched from `XmlPullParser` to `SAXParserFactory` so parser runs cleanly in both Gradle JVM unit tests and Android device runtime.
- **Impact on Downstream Tickets**:
  - Downstream tickets (042 Climb Detector, 043 Route Repository, 044 Breadcrumb Navigation) can consume `GpxParser.parse(inputStream)` and `GpxRoute` directly with guaranteed valid cumulative distances and smoothed grades.

### Ticket 042 — GPX climb and hill detection engine with steep-incline rule
- **Status**: done
- **Key Decisions / Findings**:
  - Implemented `ClimbDetector.detectClimbs(points)` supporting both Standard Climbs ($\ge 400\text{m}$, $\ge 3.0\%$, $\ge 20\text{m}$) and the Steep Incline Rule ($\ge 150\text{m}$, $\ge 6.0\%$, $\text{length} \times \text{grade} \ge 1200$).
  - Corrected crest summit tracking: the peak index is set strictly when altitude increases (`ele > peakEle`). Once climbing ceases, subsequent flat terrain ($< 150\text{m}$) or descent ($< 10\text{m}$) bridges dips, but if a plateau continues beyond $150\text{m}$, the climb terminates at the crest rather than extending across the flat plateau.
  - Wired `ClimbDetector.detectClimbs` into `GpxParser.parse` so all parsed `GpxRoute` instances immediately contain detected `climbs`.
- **Deviations from Blueprint (if any)**:
  - None; algorithm matches specification.
- **Impact on Downstream Tickets**:
  - Ticket 044 (Navigation Engine) and Ticket 049 (Dynamic Row 1) can rely on `route.climbs` containing sorted `ClimbSegment`s with `startDistanceMeters`, `endDistanceMeters`, `lengthMeters`, `elevationGainMeters`, and `avgGradePercent`.

### Ticket 043 — Pluggable GpxRouteSource, local route persistence, and external GPX intents
- **Status**: done
- **Key Decisions / Findings**:
  - Implemented pluggable `GpxRouteSource` interface and `LocalUriGpxRouteSource` using `ContentResolver` + `GpxParser`.
  - Implemented `DefaultRouteRepository` with internal `RouteDiskStorage` persisting `GpxRoute` JSON files in `context.filesDir/routes/` on `Dispatchers.IO`, exposing lightweight `GpxRouteSummary` for listing saved routes.
  - Implemented deterministic preview flow: `importAndPreviewRoute` / `selectSavedRouteForPreview` sets `previewRoute`, `confirmPreviewRoute()` atomically promotes to `activeRoute` and clears `previewRoute`, `clearActiveRoute()` resets `activeRoute` to null.
  - In `AndroidManifest.xml`, file opening intent filters using `content:` and `file:` schemes trigger lint's `AppLinkUrlError` unless annotated with `tools:ignore="AppLinkUrlError"`. `MainActivity` forwards incoming intent URIs directly to `RideViewModel.onImportGpxUri(uri)`.
- **Deviations from Blueprint (if any)**:
  - Added `tools:ignore="AppLinkUrlError"` to the intent filter to satisfy Android Lint since content URIs do not have web host domains.
- **Impact on Downstream Tickets**:
  - Ticket 044 (Navigation Engine) and Ticket 045 (Mock Simulator Replay) can observe `routeRepository.activeRoute: StateFlow<GpxRoute?>` to project real/simulated telemetry against the route.
  - Ticket 048 (Route Picker & Preview Screen) binds directly to `savedRoutes`, `previewRoute`, `onSelectSavedRouteForPreview`, `onConfirmPreviewRoute`, and `onCancelPreviewRoute`.

---

## 3. Downstream Steering Notes (Active Adjustments)

- `routeRepository.activeRoute` is the single source of truth for whether navigation is active. When null, navigation is disabled and HUD runs in Standard / No-Map mode.
- `routeRepository.previewRoute` drives the full-screen modal GPX Route Preview screen (Ticket 048). Confirming the preview promotes it to `activeRoute` and closes the preview sheet.
