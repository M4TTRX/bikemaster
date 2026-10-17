# GPX Map & Breadcrumb Navigation — Architecture & Implementation Blueprint

This document is the authoritative architectural and design specification for Velo's **GPX Map & Breadcrumb Navigation** subsystem (Tickets `041`–`050`).

Implementer agents **must** consult both this blueprint and the interactive visual reference mock before writing code:
- **Interactive HTML Reference Mock**: [`docs/mocks/gpx-navigation-hud.html`](mocks/gpx-navigation-hud.html)
- **Live Agent Learnings & Course-Correction Log**: [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../roadmap/GPX_NAVIGATION_LEARNINGS.md)
- **Core OLED Design System**: [`DESIGN.md`](../DESIGN.md) and [`.agents/skills/compose-oled-ui/SKILL.md`](../.agents/skills/compose-oled-ui/SKILL.md)

---

## 1. Non-Negotiable Visual & Engineering Invariants

1. **True Pitch-Black `#000000` OLED Canvas**:
   - Both the unboxed cockpit and the MapLibre vector map background MUST use pure `#000000` (`Color(0xFF000000)`).
   - Map vignettes (`top` and `bottom` multi-stop gradients) fade smoothly between `#000000` and transparent so floating HUD elements and system status bars are 100% legible without boxed containers or borders.
2. **Strict Zero-Border Policy**:
   - Never apply `Modifier.border(...)` or 1px/2px stroke outlines to any map overlay, route preview sheet, progress bar, pill, or button. Use tonal surface differentiation (`#141416`, `#1E2125`, `#272A30`, `#3A1D1D`).
3. **Typography & Pure White Numeric Hierarchy**:
   - **All Numeric Data Readouts** (Distance Done, Next Hill, Hill Distance, Climb Grade %, Time in Zone, Cadence, Power, Avg Speed, Max Speed, Elapsed Time) MUST be rendered in **pure white (`#FFFFFF`)** using Velo's activity-tracker `Roboto Flex` configuration: `getRobotoFlexFont(width = 65f, weight = 700)` with `tabular-nums`.
   - **Hero Speed Readout**: Rendered in **Barlow Condensed Italic** (`FontWeight.Bold`, `FontStyle.Italic`) in pure white (`#FFFFFF`).
   - **Metric Category Labels**: Rendered in neutral grey (`#A3A3A3` / `MaterialTheme.colorScheme.onSurfaceVariant`) using `getRobotoFlexFont(width = 100f, weight = 600)`, uppercase, `11.sp`, `letterSpacing = 1.sp`.
4. **Heart Rate 4-Bar Colored Capsule System**:
   - Heart Rate is the **only** physiological metric that uses zone color (`#38BDF8` Warmup, `#22C55E` Aerobic, `#F97316` Cardio, `#EF4444` Peak, `#444444` inactive bar) via the 4-bar capsule system (`HeartRateZoneCapsules`).
   - When actively climbing a hill (**State B: In Climb**), the floating 4-bar Heart Rate display scales up larger (`34.sp -> 46.sp` BPM digits, wider/thicker 4-bar capsules) so effort is immediately visible.
5. **Edge-to-Edge System Bars in White**:
   - The Android system status bar icons/clock (top) and gesture navigation bar handle (bottom) must use light/white appearance (`WindowInsetsControllerCompat.isAppearanceLightStatusBars = false`) over the `#000000` background and top map vignette.
6. **Material You Dynamic Color**:
   - Uses Android 12+ system `dynamicDarkColorScheme(context).copy(background = Color(0xFF000000))` automatically (`VeloTheme`), without needing a manual accent picker.

---

## 2. Subsystem Architecture & Data Flow

```text
┌────────────────────────────────────────────────────────────────────────────┐
│                           UI Layer (Jetpack Compose)                       │
│                                                                            │
│  MainScreen ──► RideDashboardScreen (SharedTransitionLayout)               │
│                  ├─► [No Route] Full Unboxed Cockpit                       │
│                  ├─► [Preview]  GpxRoutePreviewSheet (Map + Elev + ETA)    │
│                  └─► [Active]   Split-Screen Map HUD                       │
│                       ├─► VeloMapLibreCanvas (445.dp + Vignettes + Puck)   │
│                       ├─► Floating Barlow Speed + Adaptive 4-Bar HR        │
│                       ├─► DynamicRow1 (Approach / Climb / HR Zone Time)    │
│                       ├─► Rows 2 & 3 (4 Customizable White Sensor Slots)   │
│                       └─► Animated BottomActionControls                    │
└──────────────────────────────────────┬─────────────────────────────────────┘
                                       │ StateFlow<RideUiState / Telemetry>
┌──────────────────────────────────────▼─────────────────────────────────────┐
│                        ViewModel & Domain Pipeline                         │
│                                                                            │
│  RideViewModel ◄──► DefaultRideRepository                                  │
│                      ├─► RouteRepository (GpxRouteSource + Local Storage)  │
│                      │    ├─► GpxParser (Streaming XmlPullParser)          │
│                      │    └─► ClimbDetector (50m EMA + Steep Incline Rule) │
│                      ├─► RouteNavigationEngine                             │
│                      │    ├─► Track Projection & Off-Course (>35m)         │
│                      │    ├─► Active Climb Distance / Height / Grade %     │
│                      │    └─► HR Zone Time Accumulator                     │
│                      └─► MockRideSimulator (GPX Track Replay when active)  │
└────────────────────────────────────────────────────────────────────────────┘
```

---

## 3. Domain Models & Algorithms

### 3.1. GPX Route & Climb Models (`com.velo.app.model.gpx`)

```kotlin
@Serializable
data class GpxTrackPoint(
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double? = null,
    val cumulativeDistanceMeters: Double = 0.0,
    val smoothedGradePercent: Float = 0.0f
)

@Serializable
data class ClimbSegment(
    val id: Int,
    val startPointIndex: Int,
    val endPointIndex: Int,
    val startDistanceMeters: Double,
    val endDistanceMeters: Double,
    val lengthMeters: Double,
    val elevationGainMeters: Double,
    val avgGradePercent: Float,
    val maxGradePercent: Float
)

@Serializable
data class GpxRoute(
    val id: String,
    val name: String,
    val sourceType: String = "LOCAL_FILE",
    val points: List<GpxTrackPoint>,
    val totalDistanceMeters: Double,
    val totalElevationGainMeters: Double,
    val estimatedDurationSeconds: Long,
    val climbs: List<ClimbSegment>,
    val importedAtEpochMs: Long
)
```

### 3.2. Elevation-Aware ETA Formula
On the Route Preview screen, estimated ride time (`estimatedDurationSeconds`) is calculated using an elevation-aware cycling formula:
- **Flat distance component**: $25.0\text{ km/h}$ ($6.944\text{ m/s}$)
- **Climbing vertical component (VAM)**: $+1\text{ minute}$ per $10\text{ meters}$ of elevation gain ($600\text{ m/h}$ VAM = $6.0\text{ s/m}$)
$$\text{ETA}_{\text{seconds}} = \frac{\text{totalDistanceMeters}}{6.944} + (\text{totalElevationGainMeters} \times 6.0)$$

### 3.3. Climb Detection Algorithm (`ClimbDetector`)
1. **Altitude Smoothing**: Apply a rolling $50\text{m}$ horizontal distance window average over `GpxTrackPoint.elevationMeters` to suppress raw DEM/GPS vertical jitter.
2. **Candidate Climb Identification**: Group contiguous ascending sub-segments, bridging brief flat or downhill sections shorter than $150\text{m}$ whose altitude drop is $< 10\text{m}$.
3. **Qualification Rules**: A candidate segment qualifies as a `ClimbSegment` if it meets **either**:
   - **Standard Climb**: $\text{lengthMeters} \ge 400.0$, $\text{avgGradePercent} \ge 3.0\%$, and $\text{elevationGainMeters} \ge 20.0\text{m}$.
   - **Steep Wall Rule** (shorter hills with harder incline): $\text{lengthMeters} \ge 150.0$, $\text{avgGradePercent} \ge 6.0\%$, and $(\text{lengthMeters} \times \text{avgGradePercent}) \ge 1200.0$ (e.g., $200\text{m}$ at $6.0\%$ or $150\text{m}$ at $8.0\%$).

### 3.4. Breadcrumb Navigation & Dynamic Row 1 State (`RouteNavigationEngine`)
Given the rider's current `(latitude, longitude, bearing)` and active `GpxRoute`:
1. **Track Projection**: Find the nearest point-to-segment projection on the GPX polyline (preferring segments near the previous matched index to handle self-intersecting loops).
2. **Off-Course Detection**:
   - If perpendicular distance from rider to projected track point $> 35.0\text{m}$, set `isOffCourse = true`, `offCourseDistanceMeters`, and `rejoinBearingDegrees`.
   - Clear `isOffCourse` once within $\le 25.0\text{m}$ (hysteresis prevents rapid banner flickering).
3. **Dynamic Row 1 State Machine (`DynamicTopRowState`)**:
   - **Case 1 — `InClimb` (Rider's matched route distance is inside `[climb.startDistanceMeters, climb.endDistanceMeters]`)**:
     - **Top-Left Slot**: `HILL DISTANCE` — displays `climbDistanceDone / climb.length` (e.g., `2.6 / 6.2 km`) in pure white digits, with a **horizontal white progress bar** underneath (`progress = climbDistanceDone / climb.length`).
     - **Top-Right Slot**: `GRADE • +heightDone m` — displays current instantaneous/smoothed slope percentage in large pure white digits (e.g., `7.4%`), alongside a **small vertical white progress bar** (`width = 12.dp, height = 44.dp`) showing the percentage of the hill's height completed (`heightProgress = climbHeightDone / climb.elevationGainMeters`).
   - **Case 2 — `ApproachHill` (Not currently in a climb, and at least one `ClimbSegment` exists ahead where `climb.startDistanceMeters > matchedRouteDistance`)**:
     - **Top-Left Slot**: `DISTANCE DONE` — cumulative ride distance in pure white digits.
     - **Top-Right Slot**: `NEXT HILL` — distance remaining until `nextClimb.startDistanceMeters` (e.g., `2.3 km`) in pure white digits.
   - **Case 3 — `FlatOrPostHills` (No hills remain ahead on the route, or route has 0 climbs)**:
     - **Top-Left Slot**: `DISTANCE DONE` — cumulative ride distance in pure white digits.
     - **Top-Right Slot**: `TIME IN ZONE` — formatted `MM:SS` / `H:MM:SS` duration spent in the rider's current active Heart Rate Zone (or total active HR zone time if HR is temporarily disconnected) in pure white digits.

---

## 4. MapLibre Native & Pitch-Black OLED Style Specification

- **SDK**: `org.maplibre.gl:android-sdk` (MapLibre Native for Android).
- **Tile Source**: OpenFreeMap vector tiles (`https://tiles.openfreemap.org/planet`), requiring zero API keys, with local HTTP/SQLite tile caching enabled.
- **Custom Style Asset (`app/src/main/assets/map_style_oled.json`)**:
  - `background`: `#000000` (0 mA OLED black).
  - `water`: `#050D14` (deep abyssal navy).
  - `park` / `landuse=park,forest,wood,nature_reserve`: `#081B12` (subtle dark botanical green polygon fill) with `#17422E` muted park labels.
  - `transportation` (minor/residential roads): `#181C23`.
  - `transportation` (primary/secondary/tertiary roads): `#2A303C`.
  - `cycleway` / `bicycle=designated` (bike lanes & cycle tracks): `#14B8A6` dashed teal line (`dasharray: [4, 4]`, width `2.5px`).
- **Dynamic GeoJSON Route Layers**:
  - **Ridden GPX Track**: `#525866` dashed line behind the rider.
  - **Upcoming GPX Track**: `#4ADE80` emerald line (`7dp` width) on flat/approach, transitioning to `#F97316` orange along active climb segments, with directional chevrons.
  - **Off-Course Tether**: `#EF4444` dashed crimson line connecting the rider's puck to the nearest point on the GPX route when `isOffCourse == true`.
  - **Oversized Rider Location Puck**: High-visibility directional puck (`30dp` disc + `56dp` pulsing halo + forward heading view cone) rotated to the rider's GPS/compass bearing in course-up mode.

---

## 5. UI Flow & State Transition Choreography

Refer to the live interactive stage in [`docs/mocks/gpx-navigation-hud.html`](mocks/gpx-navigation-hud.html) for exact visual proportions and spring timings:

1. **State 1: Idle — No Route (`RideStatus.IDLE`, `activeRoute == null`)**:
   - Standard full unboxed cockpit (4-Bar HR shelf at top, Colossal Barlow Speed `156.sp` in center, 3×2 unboxed white metric grid at bottom).
   - Bottom Action Row (`height = 48.dp`–`54.dp`):
     - **Left**: Compact `Load GPX` pill (`#1E2125` tonal surface, map icon + `"Load GPX"`).
     - **Right**: Expanded `Start Ride` pill (`#272A30` surface, play icon + `"Start Ride"`).
2. **State 2: Route Picker & Route Preview (`previewRoute != null`)**:
   - Tapping `Load GPX` opens `RouteSourceSheet` (zero-border `#141416` bottom sheet listing Saved/Recent routes + `"Import GPX File"` via `ACTION_OPEN_DOCUMENT`, designed around the pluggable `GpxRouteSource` interface).
   - Selecting or importing a route transitions to the **Route Preview** view:
     - Map expands at the top showing the full GPX bounding box (`newLatLngBounds`) with climb segments highlighted in `#F97316`.
     - Bottom `#141416` preview sheet slides up (`slideInVertically + fadeIn`) showing Route Title, Climb Count pill, 3 summary stats (`DISTANCE`, `ELEV GAIN`, `EST. TIME` in white `Roboto Flex` digits), the SVG/Canvas **Elevation Profile Curve** with orange climb highlights, and `[ Cancel ]` + `[ Confirm Route ]` buttons.
3. **State 3: Idle — Route Confirmed (`RideStatus.IDLE`, `activeRoute != null`)**:
   - Confirming the route smoothly transitions the dashboard into the **Split-Screen Map HUD**:
     - Map container expands to `445.dp` height with top (`96.dp`) and bottom (`144.dp`) pitch-black legibility vignettes.
     - Colossal Speed (`156.sp -> 86.sp`) glides to the bottom-left of the map vignette; 4-Bar HR (`48.sp -> 34.sp`) glides to the bottom-right of the map vignette.
     - Bottom-left `Load GPX` button morphs into `Remove` (`#3A1D1D` crimson tonal surface with `#FFDAD6` text). Tapping `Remove` clears `activeRoute` and animates back to the full unboxed No-Map cockpit.
4. **State 4: Recording — Split-Screen Navigation (`RideStatus.RECORDING`, `activeRoute != null`)**:
   - Bottom dual-button bar animates (`AnimatedContent` + `animateContentSize`) into a compact centered `Pause` pill (`height = 36.dp`, `#1E2125`), giving maximum vertical height to the 3×2 metrics container (`Modifier.weight(1f)` with `Arrangement.SpaceEvenly`).
   - Row 1 animates via `AnimatedContent` between **Approach** (`DISTANCE DONE` + `NEXT HILL`), **In-Climb** (`HILL DISTANCE` with horizontal bar + `GRADE %` with vertical height bar), and **No Hills Ahead** (`DISTANCE DONE` + `TIME IN ZONE`).
   - During **In-Climb**, the floating 4-Bar Heart Rate display animates to its enlarged climbing stance (`34.sp -> 46.sp` BPM digits, `128.dp x 12.dp` zone bars).

---

## 6. Mandatory Agent Learnings & Course-Correction Workflow

To ensure multi-step autonomous execution stays resilient if any library quirk or architectural assumption needs adjustment:
1. **Before starting a ticket**: Read [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../roadmap/GPX_NAVIGATION_LEARNINGS.md) to check for notes left by prior implementer agents.
2. **After implementing & verifying a ticket**: Append an entry under `## Ticket Implementation Learnings` in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](../roadmap/GPX_NAVIGATION_LEARNINGS.md) documenting:
   - What was built and verified.
   - Any deviations from this blueprint and why.
   - Specific tips or adjustments for downstream tickets (`041` → `050`).
3. **Verification Gate**: Every ticket MUST pass `./gradlew :app:testDebugUnitTest detekt lintDebug` before being marked `done`.
