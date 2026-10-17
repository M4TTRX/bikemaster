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

### Ticket 044: Breadcrumb Navigation Engine, Off-Course Detector, and HR Zone Tracker
- **Key Discoveries**:
  - `RideAccumulator` class function limit: Detekt's `thresholdInClasses` is set to 11 (strict maximum 10 member functions). To respect this limit and avoid parameter sprawl, `onLocationUpdate` was consolidated into `onGpsUpdate` using a typed `RideAccumulator.GpsLocation` value object (preventing `LongParameterList` violation).
  - HR Zone duration is accumulated on 1Hz `onTimerTick` exclusively when `rideStatus == RideStatus.RECORDING`. Switching zones accurately preserves previous zone durations, and pausing or idling freezes accumulation.
  - Perpendicular projection uses Equirectangular projection on local earth radius with a forward-biased local search window (`[last - 5, last + 50]`), automatically falling back to global search if rider deviates $> 100\text{m}$.
  - Off-course hysteresis is cleanly maintained: triggers at $> 35\text{m}$ and clears only when re-entering $\le 25\text{m}$.
- **Deviations from Blueprint (if any)**:
  - Bundled GPS coordinates and bearing in `RideAccumulator.GpsLocation` parameter to adhere to detekt's `LongParameterList` threshold (< 6 parameters).
- **Impact on Downstream Tickets**:
  - Ticket 045 (Mock Simulator Route Replay) can drive simulated rides with realistic coordinates and trigger `DynamicTopRowState` climb transitions.
  - Ticket 049 (Dynamic Top Row HUD) directly renders the `DynamicTopRowState` union (`InClimb`, `ApproachHill`, `NoHillsAhead`).

### Ticket 045: Extend MockRideSimulator and DefaultRideRepository to Replay Active GPX Routes
- **Key Discoveries**:
  - `MockRideSimulator` GPX route replay: Interpolating distance along `route.points` smoothly computes rider `(latitude, longitude, elevation, bearingDegrees)` and applies adaptive kinetics: slower climbing speeds (~14–18 km/h), Zone 4 Threshold HR (~168–176 BPM), and elevated power (~280–350W) when inside a `ClimbSegment`; faster cruising speeds (~32–38 km/h) and Zone 3 Cardio HR on flat/descent sections.
  - Multi-climb sample route `SampleGpxRoutes.galibierLoop()`: To cleanly separate climbs under `ClimbDetector`, stages between climbs must incorporate explicit descent/valley dips (> 10m drop over > 150m) so that the climb detection state machine registers summit crests and starts subsequent climbs independently rather than coalescing them into one continuous climb.
  - Architecture wiring: `DefaultRideRepository.attachRouteRepository(routeRepository)` and `setActiveRoute(route: GpxRoute?)` wire active route updates directly into the simulator and into the `telemetry` StateFlow via `baseWithNavFlow`. This allows both physical rides and synthetic simulator rides to output rich `RouteNavigationState` without adding parameters to `DefaultRideRepository`'s constructor.
- **Deviations from Blueprint (if any)**:
  - Passed `routeRepository` via `attachRouteRepository` to maintain source/binary compatibility with existing tests and satisfy Detekt's strict constructor parameter threshold (`constructorThreshold: 7`).
- **Impact on Downstream Tickets**:
  - Ticket 046 (MapLibre vector style & canvas) and Ticket 049 (Dynamic Top Row HUD) can be tested and demonstrated end-to-end entirely in the emulator with realistic alpine simulation at 1Hz.

### Ticket 046: Integrate MapLibre Native SDK, OLED vector style, and oversized rider puck
- **Key Discoveries**:
  - `org.maplibre.gl:android-sdk:11.5.2` integrates seamlessly with AGP 8.8.0 and Kotlin 2.1.0 without transitively pulling conflicting support fragments. `MapLibre.getInstance(this)` in `VeloApplication` initializes native libraries properly on cold start.
  - GeoJSON styling: `GpxGeoJsonBuilder` constructs lightweight GeoJSON strings for ridden GPX tracks (`#525866` dashed), upcoming tracks (`#4ADE80` emerald flat vs `#F97316` orange climb), off-course tether (`#EF4444` dashed), and rider puck.
  - Using `const val EMPTY_FEATURE_COLLECTION` satisfies Detekt's `FunctionOnlyReturningConstant` rule and eliminates allocations on empty track state updates.
  - File-level suppressions for Jetpack Compose `AndroidView` wrappers need `"FunctionNaming"` and `"LongParameterList"` to align with Velo compose standards.
  - In `DefaultRideRepositoryNavigationTest`, calling `settingsRepository.setMockSimulatorEnabled(true)` prevents the asynchronous SettingsRepository DataStore collector from overriding `_useSimulator.value` back to false during startup.
- **Deviations from Blueprint (if any)**:
  - Used an explicit constant `EMPTY_FEATURE_COLLECTION` instead of helper function for zero-allocation empty GeoJSON states.
- **Impact on Downstream Tickets**:
  - Ticket 048 (Route Preview) and Ticket 050 (Split-Screen Cockpit) can embed `VeloMapLibreCanvas` with either `isOverview = true` (bounding box fit) or `isOverview = false` (heading-up navigation with black vignettes).

### Ticket 047: Bundle Barlow Condensed Italic speed font and build animated route action controls
- **Key Discoveries**:
  - `BarlowCondensed-BoldItalic.ttf` was bundled under `app/src/main/res/font/barlow_condensed_bold_italic.ttf` and mapped to `val BarlowCondensedSpeedFontFamily` in `Theme.kt`.
  - Added `androidx.compose.material:material-icons-extended` dependency to `:app` to provide standard material icons (e.g. `Icons.Default.Map` and `Icons.Default.Close`) across Compose components without hand-crafting path vectors.
  - `SpeedDisplay` parameterization: Added `compactMode: Boolean = false`. In full cockpit mode, speed renders at `156.sp` (or `135.sp` for 3 digits) in `#FFFFFF` with rolling digits and bottom unit label. In compact mode, speed renders at `86.sp` left-aligned with top `"SPEED • KM/H"` label, ready for the split-screen floating HUD.
  - `BottomActionControls`: Implemented animated route action controls using `AnimatedContent`: `IDLE` features the left `Load GPX` (`#1E2125`) ↔ `Remove` (`#3A1D1D`) pill alongside `Start Ride` (`#272A30`); `RECORDING` smoothly morphs into a compact centered 38.dp `Pause` pill (`#1E2125`).
  - Strict compliance with Zero-Border Policy: completely free of outline strokes or border modifiers.
- **Deviations from Blueprint (if any)**:
  - Added `androidx.compose.material:material-icons-extended` to `app/build.gradle.kts` for standard icon access.
- **Impact on Downstream Tickets**:
  - Ticket 048 (Route Picker Sheet & Preview Screen) wires `onLoadRouteClick` and `onRemoveRouteClick`.
  - Ticket 050 (Split-Screen Cockpit) embeds `SpeedDisplay(compactMode = true)` into the floating bottom HUD.

### Ticket 048: Build OLED Route Picker sheet and animated GPX Route Preview screen
- **Key Discoveries**:
  - `RouteSourceSheet`: Modal bottom sheet built on `ModalBottomSheet` with `containerColor = Color(0xFF141416)` and `tonalElevation = 0.dp`. Handles document importing via `ActivityResultContracts.OpenDocument`, sample route injection (`SampleGpxRoutes.galibierLoop()`), and interactive saved route deletion.
  - `ElevationProfileCanvas`: Maps GPX track point distances and elevations to Canvas coordinates, drawing the entire elevation curve with `#4ADE80` emerald (2.5dp) and overdrawing each `ClimbSegment` interval in `#F97316` orange (4dp).
  - `GpxRoutePreviewScreen`: Full-screen preview composable combining top `VeloMapLibreCanvas(isOverviewMode = true, showVignettes = false)` with bottom `#141416` card showing climb count badge, 3-column pure white Roboto Flex metric card (`DISTANCE`, `ELEV GAIN`, `EST. TIME`), `ElevationProfileCanvas`, and `Cancel` / `Confirm Route` buttons.
  - In `RideViewModel`, added `onLoadSampleRouteForPreview()` which loads and saves the built-in Galibier loop for one-click testing in both emulator and field environments.
- **Deviations from Blueprint (if any)**:
  - None; adheres strictly to the interactive mock and zero-border design language.
- **Impact on Downstream Tickets**:
  - Ticket 050 (Split-Screen Cockpit) connects `RouteSourceSheet` to the `BottomActionControls.onLoadRouteClick` callback and toggles `GpxRoutePreviewScreen` whenever `previewRoute != null`.

### Ticket 049: Build Dynamic Row 1 climb/zone components & adaptive 4-bar HR
- **Key Discoveries**:
  - `HeartRateZoneCapsules`: Added `compactHud: Boolean = false` and `isClimbing: Boolean = false`. In compact HUD mode, the 4 zone capsules render horizontally in a tight 24dp row (with 4dp pill heights and active zone expanding to 16dp width) suitable for floating over the map next to the compact speed display.
  - `DynamicRouteTopRow`: Renders Row 1 dynamically based on `DynamicTopRowState`:
    - `ApproachHill`: Displays `"APPROACHING CLIMB"` badge, hill title, distance away (`formatDistance`), elevation gain, and average gradient.
    - `InClimb`: Displays hill name & grade badge (e.g. `"CAT 2 • 8.4%"`), horizontal distance progress bar (distance done / total length), and vertical height progress bar (elevation gained / total gain).
    - `NoHillsAhead`: Displays route name and total remaining distance / remaining elevation.
    - When `DynamicTopRowState` is null or route is inactive, Row 1 displays standard metrics.
  - `BottomMetricsGrid`: Added `navigationState: RouteNavigationState?` and `expandVertically: Boolean = false`. When `expandVertically = true` (during active navigation / map split-screen), metrics cells expand from 52dp to 72dp with larger metric values and balanced padding, occupying the lower section below the map container. Pure white `#FFFFFF` metrics using Roboto Flex font tokens.
  - Detekt thresholds: Top-level composables with rich parameter lists and formatting logic require `@file:Suppress("LongParameterList", "MagicNumber", "LongMethod", "FunctionNaming", "CyclomaticComplexMethod")`.
- **Deviations from Blueprint (if any)**:
  - None; adheres strictly to the interactive mock and zero-border design language.
### Ticket 050: Assemble animated Split-Screen Cockpit HUD and verify end-to-end GPX navigation
- **Key Discoveries**:
  - `WindowCompat.getInsetsController(window, window.decorView)` configured in `MainActivity.kt` with `isAppearanceLightStatusBars = !isDarkTheme` and `isAppearanceLightNavigationBars = !isDarkTheme`, guaranteeing pure `#FFFFFF` system icons and gesture navigation bar over edge-to-edge `#000000` canvas and map vignettes.
  - Layered Box architecture in `RideDashboardScreen.kt`:
    1. Background Layer: `VeloMapLibreCanvas` with spring animated height `animateDpAsState` (`0.dp` No-Map ↔ `445.dp` Split-Screen HUD) bleeding edge-to-edge behind status bar and header row.
    2. Foreground HUD Column: Top Section (Status pills + Route pill + Off-course alert), Hero Section (Colossal Centered Speed ↔ Floating compact speed & HR capsules), and Bottom Section (`BottomMetricsGrid` with `expandVertically = true` and `BottomActionControls`).
    3. Route Preview Overlay: Full-screen `GpxRoutePreviewScreen` with hardware/gesture `BackHandler`.
  - Seamless state flow: Tapping `Load GPX` on `BottomActionControls` opens `RouteSourceSheet`. Selecting/importing a route triggers `GpxRoutePreviewScreen`. Confirming route animates into Split-Screen Navigation. Tapping `Remove` cleanly tears down active navigation back to No-Map cockpit.
  - Verification suite: `./gradlew assembleDebug testDebugUnitTest detekt lintDebug` passed 100% across all 103 actionable tasks.
- **Milestone Complete**:
  - All 10 tickets in the GPX Map & Breadcrumb Navigation milestone (`041`–`050`) are fully implemented, verified, and integrated on branch `v2`.

### Ticket 051: System Dynamic Accent & Strict Physiological/Map Color Discipline
- **Key Discoveries**:
  - Removed all hardcoded emerald green (`#4ADE80`) and teal (`#14B8A6`) accents across UI buttons, sheets, action bars, and pills in favor of `MaterialTheme.colorScheme.primary` / `primaryContainer` / `onPrimary` (which resolves to the user's Material You dynamic system color scheme in `VeloTheme`).
  - Reserved the 4 physiological colors (`#38BDF8` Blue, `#22C55E` Green, `#F97316` Orange, `#EF4444` Red) strictly for Heart Rate zones, with **Orange (`#F97316`)** shared for climb segments/badges and **Blue (`#38BDF8`)** used for the map route baseline (`COLOR_UPCOMING_FLAT`), elevation profile baseline, rider location puck, and the new blue destination/arrival marker (`buildArrivalPointGeoJson` rendered via `LAYER_ARRIVAL_HALO` and `LAYER_ARRIVAL_CORE`).

### Ticket 052: High-Contrast OLED Map Style with City, Park & Street Labels
- **Key Discoveries**:
  - OpenFreeMap (`https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf`) only serves `["Noto Sans Regular"]`, `["Noto Sans Bold"]`, and `["Noto Sans Italic"]`. Omitting `"text-font"` caused MapLibre to request its built-in default `["Open Sans Regular", "Arial Unicode MS Regular"]` which 404s on OpenFreeMap. Explicitly setting `"text-font"` fixed all label rendering.
  - Added `place-city-town` (`Noto Sans Bold`, `#F1F5F9`), `place-village-suburb` (`Noto Sans Regular`, `#CBD5E1`), `park-label` (`Noto Sans Italic`, `#7FA896`), `poi-park-label`, `mountain-peak-label` (`#F97316`), and `road-label` (`#94A3B8`) with crisp `#000000` halos.
  - Boosted contrast of `roads-minor` (`#2C3442`), `roads-secondary-tertiary` (`#3D4758`), `roads-major` (`#526077`), `water` (`#0E2439`), `park` (`#0F291E`), and `building` (`#161A22`) while keeping the `#000000` OLED canvas intact.


---

## 3. Downstream Steering Notes (Active Adjustments)

- `routeRepository.activeRoute` is the single source of truth for whether navigation is active. When null, navigation is disabled and HUD runs in Standard / No-Map mode.
- `routeRepository.previewRoute` drives the full-screen modal GPX Route Preview screen (Ticket 048). Confirming the preview promotes it to `activeRoute` and closes the preview sheet.
- `DefaultRideRepository.telemetry` already includes `navigationState` computed via `RouteNavigationEngine`. `RideViewModel.navigationState` is mapped directly from `rideRepository.telemetry.map { it.navigationState }`.
- Built-in `SampleGpxRoutes.galibierLoop()` provides a reliable zero-setup multi-climb alpine track available to tests, simulator, and route selection fallbacks.
- All code and tickets are maintained on branch `v2` as requested by user.
