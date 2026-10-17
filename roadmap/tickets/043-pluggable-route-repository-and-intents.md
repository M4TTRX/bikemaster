---
id: "043"
title: Pluggable GpxRouteSource, local route persistence, and external GPX intents
type: chore
priority: P1
status: done
area: app
effort: S
audit_ref: []
depends_on: ["041", "042"]
assignee:
---

# 043 — Pluggable GpxRouteSource, local route persistence, and external GPX intents

## Problem
Users need to load GPX files both from an in-app picker (which also lists previously imported routes for one-tap reuse) and by opening `.gpx` files from external apps (`"Open with Velo"`). Additionally, the architecture must support adding future GPX route providers (e.g., cloud sync, Strava/Komoot, URL import) without refactoring the repository or UI.

## References & Context
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../../docs/gpx-navigation-architecture.md) (Section 2)
- **Learnings Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md) — **Read before starting; update before marking `done`.**

## Proposed fix
1. Define a pluggable `GpxRouteSource` interface in `com.velo.app.data.gpx.GpxRouteSource` (`val id: String`, `val displayName: String`, `suspend fun importRoute(uri: Uri): Result<GpxRoute>`) and provide `LocalUriGpxRouteSource` backed by `ContentResolver` + `GpxParser`.
2. Create `RouteRepository` (`DefaultRouteRepository`) in `com.velo.app.data.gpx.RouteRepository`:
   - Stores imported `GpxRoute` JSON files inside `context.filesDir/routes/` on `Dispatchers.IO`.
   - Exposes `savedRoutes: StateFlow<List<GpxRouteSummary>>`, `previewRoute: StateFlow<GpxRoute?>`, and `activeRoute: StateFlow<GpxRoute?>`.
   - Supports `importAndPreviewRoute(uri: Uri)`, `selectSavedRouteForPreview(routeId: String)`, `confirmPreviewRoute()` (promotes `previewRoute` to `activeRoute` and clears `previewRoute`), `cancelPreview()`, `clearActiveRoute()`, and `deleteSavedRoute(routeId: String)`.
3. Add an `<intent-filter>` in `app/src/main/AndroidManifest.xml` on `MainActivity` for `ACTION_VIEW` with schemes `content` and `file`, mimeTypes `application/gpx+xml`, `application/xml`, `text/xml`, `application/octet-stream`, and pathPattern `.*\.gpx`, forwarding incoming URIs to `RideViewModel.onImportGpxUri(uri)` so the Route Preview screen opens automatically.

## Testing & Validation Directives
- Create `app/src/test/java/com/velo/app/data/gpx/DefaultRouteRepositoryTest.kt`:
  - Verify importing a GPX stream saves it to the local directory, updates `savedRoutes`, and sets `previewRoute`.
  - Verify `confirmPreviewRoute()` transitions `previewRoute -> activeRoute` and `clearActiveRoute()` resets `activeRoute` to `null`.
  - Verify `deleteSavedRoute()` removes the persisted file and updates `savedRoutes`.
- Run `./gradlew :app:testDebugUnitTest detekt lintDebug`.

## Acceptance criteria
- [x] `GpxRouteSource` abstraction and `DefaultRouteRepository` implemented with off-main-thread disk persistence.
- [x] `previewRoute` -> `confirmPreviewRoute()` -> `activeRoute` -> `clearActiveRoute()` state transitions work deterministically.
- [x] `AndroidManifest.xml` and `MainActivity` handle external `.gpx` `ACTION_VIEW` intents by opening the Route Preview.
- [x] Unit tests in `DefaultRouteRepositoryTest` pass (`./gradlew :app:testDebugUnitTest detekt lintDebug`).
- [x] Findings and any downstream notes recorded in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../GPX_NAVIGATION_LEARNINGS.md).

## Out of scope
Map rendering and Compose bottom sheets (covered in tickets `046`–`048`).

## Resolution
- Implemented `GpxRouteSource` and `LocalUriGpxRouteSource` in `com.velo.app.data.gpx`.
- Created `RouteRepository` and `DefaultRouteRepository` with `RouteDiskStorage` isolating JSON file persistence in `context.filesDir/routes/` on `Dispatchers.IO`.
- Exposed `savedRoutes`, `previewRoute`, and `activeRoute` StateFlows, along with `confirmPreviewRoute()`, `cancelPreview()`, `clearActiveRoute()`, and `deleteSavedRoute()`.
- Wired `RouteRepository` into `VeloApplication` and `RideViewModel`.
- Added `<intent-filter>` for GPX files to `MainActivity` in `AndroidManifest.xml` (with `tools:ignore="AppLinkUrlError"` for content schemes) and handled intents in `MainActivity.kt`.
- Added unit tests in `DefaultRouteRepositoryTest` and verified `./gradlew :app:testDebugUnitTest detekt lintDebug` passes with 0 warnings or errors.
