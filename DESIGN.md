# Velo Design System & UI Guidelines

**Velo** is an open-source, high-performance cycling computer and telemetry platform for Android and Wear OS. The user experience is engineered around extreme outdoor sunlight legibility, zero-power OLED battery conservation, and zero-distraction handlebar ergonomics.

---

## 1. Core Design Invariants

These invariants are non-negotiable across all screens, components, and platforms.

| Rule | Specification | Rationale |
| :--- | :--- | :--- |
| **True Pitch-Black OLED** | Canvas background MUST be pure `#000000` (`Color(0xFF000000)`). | 0 mA current draw on OLED/AMOLED subpixels; delivers infinite perceived contrast under direct sunlight and preserves battery during 6+ hour rides. |
| **Strict Zero-Border Policy** | NEVER apply 1px/2px stroke outlines (`Modifier.border`) to tiles, cards, buttons, or pills. | Eliminates unnecessary lit subpixels on OLED displays and prevents visual clutter. Structural hierarchy must use tonal surface contrast. |
| **Zero Bottom Navigation** | NO bottom navigation bar, NO tabs (`Home`, `Rides`, `Activity`, `Settings`). | Velo is a dedicated bike computer cockpit, not a general lifestyle app. Screen navigation uses horizontal swiping or dedicated action buttons. |
| **Unboxed Metrics on Black** | Telemetry metrics sit DIRECTLY on the `#000000` canvas. NO background containers, NO card boxes, NO borders. | Boxes add visual noise, reduce numeric text size, and illuminate unwanted subpixels. |
| **Tactile Action Controls** | Action controls are single full-width rounded pills (height $\ge 58\text{dp}$). | Essential for gloved operation on bumpy roads and vibration under high heart rates. |
| **Thread-Safe Typography** | Roboto Flex variable font lookups MUST be cached in a `ConcurrentHashMap`. | Avoids continuous GC allocations during 1 Hz telemetry recomposition. |

---

## 2. Color System & Design Tokens (Yuzu Electric · Material You)

The visual identity uses a disciplined **single-hue Material You system** built around **Yuzu Electric** — high-energy sunlit citrus-lime paired with cool carbon-slate tonal surfaces (never muddy olive, never rainbow clutter). It adapts cleanly across **Dark OLED Mode** and **Light Daylight Mode**.

### Brand & Primary Accent Tokens (Dark OLED vs. Light Yuzu Paper)

| Role | Dark OLED Mode | Light Yuzu Paper Mode | Usage Rule |
| :--- | :--- | :--- | :--- |
| **`Primary` (Solid Action Button)** | `#ECFF38` (Yuzu Electric) | `#111600` (Ink Black) | **Always solid — NEVER apply gradients to buttons.** Dark mode leans on bright Yuzu (`#ECFF38`) with ink text (`#111600`); Light mode pairs **Yuzu Paper (`#F7FCE0`)** with crisp **Ink Black (`#111600`)** buttons and Yuzu Electric (`#ECFF38`) labels. |
| **`OnPrimary`** | `#111600` (Ink Black) | `#ECFF38` (Yuzu Electric) | Primary button labels and icons. |
| **`PrimaryContainer`** | `#263008` | `#ECF5C4` | Hero summary cards, active status chips, and Material You tonal containers. |
| **`OnPrimaryContainer`** | `#EEFF8A` | `#111600` | Text and icons inside primary containers. |
| **`Secondary` / Live Indicator** | `#8DFF00` (Yuzu Green) | `#3C7A00` (Deep Yuzu) | Active route icon tints, live indicators, and secondary semantic accents. |
| **`PauseContainer` (Soft Pause)** | `#16191D` (`#8E959E` on) | `#EDF4CE` (`#5D6644` on) | Extra soft, low-distraction Pause pill while actively recording. |

### Telemetry, Stats & App Icon Gradient Rule (Yuzu Green → Yuzu Yellow)

Gradients are **reserved for data visualization and the brand App Icon** — stat bars, climb/route progress tracks, elevation profiles, weekly charts, and the launcher icon background — and **never** used on in-app UI buttons or navigation chrome.

- **Direction**: Always flows from the **darker green stop into the lighter Yuzu stop** (`left → right` for progress/routes, `bottom → top` for bar charts, `135deg` diagonal for the App Icon) to communicate rising effort and momentum.
- **Dark Mode & App Icon Gradient**: `#8DFF00` → `#ECFF38`
- **Light Mode Stat Gradient**: `#266B00` → `#58B800` → `#9EE600`

### Base & Tonal Surfaces (Layered Contrast)

```text
Dark:  Canvas (#000000) ──> Surface (#111316) ──> Containers (#1C2024) ──> Interactive (#272B30)
Light: Canvas (#F7FCE0) ──> Surface (#F7FCE0) ──> Containers (#ECF5C4) ──> Interactive (#E2ECC0)
```

| Token | Dark Hex | Light Hex | Role & Usage |
| :--- | :--- | :--- | :--- |
| `CanvasBase` | `#000000` | `#F7FCE0` | Pure pitch-black `#000000` root background for the dark OLED cockpit and Wear OS; warm **Yuzu Paper (`#F7FCE0`)** for light mode. |
| `SurfaceBase` | `#111316` | `#F7FCE0` | Cool carbon-slate foundation for dark settings/panels; Yuzu Paper foundation for light mode. |
| `DialogSurface` | `#141619` | `#F7FCE0` | Modal dialog and bottom sheet surface (zero borders). |
| `SurfaceContainer` | `#1C2024` | `#ECF5C4` | Tonal pill backgrounds, settings cards, and secondary groupings. |
| `SurfaceContainerHigh` | `#272B30` | `#E2ECC0` | Secondary controls, highlighted toggles, and modal action pills. |
| `BadgeContainer` | `#2C3037` | `#E2ECC0` | Circular icon badges inside status pills and sensor list cards. |

### Typography & Text Hierarchy

| Token | Dark Hex | Light Hex | Role & Usage |
| :--- | :--- | :--- | :--- |
| `OnSurface` | `#FFFFFF` | `#111600` | Primary speed digits, metric values, and headline labels. |
| `OnSurfaceVariant` | `#979EA6` | `#5D6644` | Metric category titles, unit labels (`KM/H`, `RPM`, `W`), subtitles. |
| `TextDisabled` | `#6E747C` | `#8F968C` | Disconnected state labels and inactive sensor metadata. |
| `GlyphMuted` | `#8E9196` | `#5D6644` | Chevron triggers, trailing affordances, and subtle icons. |

### Physiological Biometric Zones (Yuzu Spectrum + Crimson Peak)

To avoid cluttered multi-color "car dashboard" visuals, biometric intensity stays within slate & Yuzu Electric and shifts cleanly to **Crimson Scarlet** at Zone 4 Peak:

| Zone | Dark Hex | Light Hex | Physiological Range |
| :--- | :--- | :--- | :--- |
| **Inactive / Standby** | `#2D3238` | `#DCE5BC` | Disconnected HRM or 0 BPM |
| **Zone 1: Warmup** | `#8E99A2` | `#707A52` | $< 115\text{ BPM}$ (Active recovery) |
| **Zone 2: Aerobic** | `#8DFF00` | `#3B8A00` | $115\text{–}139\text{ BPM}$ (Endurance tempo) |
| **Zone 3: Cardio** | `#ECFF38` | `#111600` | $140\text{–}164\text{ BPM}$ (Lactate threshold) |
| **Zone 4: Peak** | `#FF2E54` | `#D9143B` | $165+\text{ BPM}$ (Max effort / anaerobic alert) |

### Functional Semantic Accents

| Accent | Dark Hex | Light Hex | Application |
| :--- | :--- | :--- | :--- |
| `ActiveLive` | `#ECFF38` | `#3C7A00` | Connected sensor badges, active route dot, and live GPS status. |
| `StatGradientLow` | `#8DFF00` | `#266B00` | Base/start stop for stat bars, elevation profiles, and route progress. |
| `StatGradientMid` | `#BDFF1C` | `#58B800` | Midpoint stop for rising effort and progress tracks. |
| `StatGradientHigh` | `#ECFF38` | `#9EE600` | Peak/leading-edge stop for stat bars and active climb segments. |
| `FinishCrimson` | `#5A1D1D` (`#FFDAD6` on) | `#FADBD8` (`#7A1414` on) | Finish ride button container and off-course alerts. |

---

## 3. Typography Rules (Roboto Flex)

Velo standardizes on Google Fonts' **Roboto Flex** continuous parametric variable font, utilizing dynamic stance adjustments to optimize digit legibility.

### Dynamic Stance Strategy (Colossal Hero Speed)

The hero speed counter measures its actual container bounds via `BoxWithConstraints` and computes a continuous Roboto Flex stretch configuration (`computeSpeedStretchSpec`):

- **Width Axis (`wdth`, `25`–`135`)**: Dynamically derived from `(availableWidthDp, fontSizeSp, totalGlyphUnits)` and spring-animated (`dampingRatio = 0.8f`, `StiffnessMediumLow`). Generous layouts with single-digit speeds (e.g. `8.5`) expand toward `135` to fill lateral space, while multi-digit speeds (`34.8`, `104.2`) or compact GPX map HUD slots compress smoothly toward `25` without clipping.
- **Uppercase Height (`YTUC`, `760`)**: Fixed at Roboto Flex's maximum uppercase height (`760`) to maximize vertical optical reach without distorting horizontal stroke weight.
- **Weight (`wght`, `650`–`700`)**: Architectural bold weight (`650` in full cockpit, `700` in compact map HUD).
- **Adaptive Font Size**: Scales to container height (`120.sp`–`188.sp` in full cockpit after reserving `28.dp` for the unit label; `78.sp`–`98.sp` in compact map HUD).
- **Cache Quantization**: Variable axis parameters (`width`, `weight`, `uppercaseHeight`) are integer-quantized before `ConcurrentHashMap` lookup in `getRobotoFlexFont` so animated transitions never allocate unbounded `FontFamily` instances.

| Scenario | Width Axis (`wdth`) | Weight (`wght`) | `YTUC` | Font Size | Optical Behavior |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Single-Digit** (e.g. `8.5`, full cockpit) | Up to `135` (Wide) | `650` | `760` | `120.sp`–`188.sp` | Stretches horizontally across generous container width. |
| **Two-Digit** (e.g. `34.8`, full cockpit) | ~`90`–`105` (Balanced) | `650` | `760` | `120.sp`–`188.sp` | Balances tall stature with crisp lateral margins. |
| **Three-Digit** (e.g. `104.2`, or tight HUD) | Compresses down toward `25` | `650` / `700` | `760` | `78.sp`–`188.sp` | Ultra-tall architectural condensation without line-wrapping or clipping. |

### Tabular Formatting, Tracking & Accessibility Floor
- **Minimum Accessible Font Floor (`14.sp`)**: Every text element across the handheld UI (`app/src/main/java/com/velo/app/ui/`) MUST be at least `14.sp` to maintain effortless outdoor readability at handlebar distance.
- **Tabular Figures (`tabular-nums`)**: All numeric telemetry values MUST use tabular numbers to eliminate lateral jitter during 1 Hz sensor redraws.
- **Metric Category Labels**: Uppercase text (`14.sp`), bold weight (`600`), condensed width (`90f`) when paired in columns, and clear letter tracking (`0.6.sp`) for effortless off-road scanning.

---

## 4. Cockpit Layout & Anatomies

```text
┌─────────────────────────────────────────────────────────┐
│                                            [ (●)(●)(●) > ]│ <-- Top-Right Unified Sensor Pill
│                                                         │
│                    148 BPM   ♥ ZONE 3 CARDIO            │ <-- Biometric Shelf
│                 [====] [====] [====] [====]             │
│                                                         │
│                          32.4                           │ <-- Unboxed Colossal Speed
│                         KM / H                          │
│                                                         │
│    DISTANCE            ELAPSED TIME                     │
│    24.8 KM             01:12:45                         │ <-- 2x3 Metric Grid
│                                                         │     (Zero boxes / Pure black)
│    CADENCE             POWER                            │
│    88 RPM              245 W                            │
│                                                         │
│    HEART RATE          MAX SPEED                        │
│    148 BPM             48.2 KM/H                        │
│                                                         │
│   [                     PAUSE                       ]   │ <-- 58dp Tactile Action Button
└─────────────────────────────────────────────────────────┘
```

### 4.1 Top-Right Unified Sensor Status Pill
- **Placement**: Aligned to `Alignment.CenterEnd` in the top header row, safely clearing center hole-punch selfie cameras.
- **Appearance**: Single compact pill (`shape = CircleShape`, background `#1E2125`, height `40.dp`, zero borders).
- **Icons**: Discrete circular badges (`#2C3037`, `28.dp`) with neutral off-white icons (`#E2E2E6`) for each active connection:
  - GPS: `Icons.Default.LocationOn`
  - Heart Rate / Watch: `Icons.Default.Favorite` or `Icons.Default.Watch`
  - Speed / Cadence: `Icons.AutoMirrored.Filled.DirectionsBike`
  - Power: `Icons.Default.Bolt`
- **Trailing Affordance**: Neutral grey chevron arrow `>` (`#8E9196`, `16.dp`).
- **Interaction**: Tap triggers haptic feedback and opens the animated **Sensor Status Dialog**.

### 4.2 Animated Sensor Status Dialog
- **Pattern**: Inspired by stock Android 14/15 privacy indicator dialogs.
- **Surface**: Modal dialog with `Color(0xFF141416)`, `28.dp` rounded corners, zero borders.
- **Content**:
  - Title: "Sensors & Telemetry" (`20.sp`, bold white) + "Connected sensor status" (`14.sp`, `#A3A3A3`).
  - List of rounded sensor cards (`#202328`, `18.dp` radius):
    - Neutral circular icon badge (`#2C3037`).
    - Sensor / Device name (e.g. *Polar H10*, *Wahoo RPM*, *GPS Location*).
    - Real-time telemetry status (e.g. *Connected · 152 BPM*, *3D Satellite Fix*, *Connected · 245 W*).
    - Tonal status pill (*Active* in `#1B3828`/`#4ADE80` or *Standby/Off* in `#2B2E34`/`#8E9196`).
- **Actions**:
  - **"Add sensors"**: Tonal pill button (`#272A30`) with `+` icon; opens Bluetooth scan & pairing modal directly from the cockpit.
  - **"Done"**: Crisp off-white pill button (`#E2E2E6`) with dark text; dismisses the dialog with animation.

### 4.3 2x3 Metric Grid (Unboxed / Pure OLED)
- **Arrangement**: 6 configurable slots in a 3-row $\times$ 2-column matrix.
- **Zero-Box Rule**: NO background cards, NO container fills, NO border outlines. Text sits directly on `#000000`.
- **Each Slot Anatomy**:
  - **Upper Row**: 15dp category icon + uppercase title in `#A3A3A3` (`14.sp`, tracking `0.6.sp`).
  - **Value Row**: Tabular white number (`44.sp`, weight `700`, `#FFFFFF`) + compact uppercase unit (`15.sp`, `#A3A3A3`).
- **Customization**: Long-pressing any slot triggers haptic feedback and opens the **Tile Customization Sheet**.

### 4.4 Bottom Action Controls (Zero Navigation)
- **Idle State**: Split row with tonal `"Load GPX"` (`#1C2024` dark / `#ECF5C4` light) and solid primary `"START RIDE"` (`#ECFF38` with `#111600` ink text in Dark Mode; `#111600` Ink Black with `#ECFF38` Yuzu text in Light Mode — **never gradients**).
- **Recording State**: Extra-soft, low-distraction centered `"PAUSE"` pill (`#16191D` container / `#8E959E` content in Dark Mode; `#EDF4CE` container / `#5D6644` content in Light Mode).
- **Paused State**: Split row with crimson `"Finish"` (`#5A1D1D` dark / `#FADBD8` light) and solid primary `"Resume"` (`#ECFF38` dark / `#111600` light).
- **Zero Bottom Navigation**: Never render tabs or bottom navigation bars on the dashboard.

### 4.5 GPX Split-Screen Cockpit HUD & Navigation Architecture
- **Pure `#000000` Map Canvas**: Built on MapLibre Native SDK with custom dark OLED style (`map_style_oled.json`). Bleeds edge-to-edge behind the Android status bar and header row with animated spring height (`0.dp` No-Map, `355.dp` Route Preview, `445.dp` Split-Screen HUD).
- **Legibility Vignettes**: Top linear gradient (`96.dp`, 94% black to transparent) shields white status bar and header pills; bottom linear gradient (`144.dp`, transparent to pure black `#000000`) grounds the floating speed/HR metrics and eliminates map-to-grid seams.
- **Top Header Integration**:
  - **Active Route Pill**: Left-aligned `#1E2125` tonal pill (`38.dp` height) with a live status dot (`#4ADE80` emerald on flats/approaches, `#F97316` orange during active climbs) and route name. Tapping re-opens the route overview.
  - **Off-Course Alert Banner**: High-priority `#5A1D1D` crimson container with `#FFDAD6` text showing lateral off-course distance and `"◄ REJOIN"` tag.
- **Floating Bottom Map HUD**:
  - **Speedometer**: Compact Barlow Condensed bold italic speed (`86.sp`, pure `#FFFFFF`) with upper `"SPEED • KM/H"` label (`#A3A3A3`), floating over the bottom-left map vignette.
  - **Compact Heart Rate**: Right-aligned 4-bar physiological zone capsules (`compactHud = true`, `24.dp` height) with adaptive climb orange accents (`#F97316`).
- **Dynamic Context Row 1**:
  - **Approach**: Distance done alongside `"APPROACHING CLIMB"` badge, hill title, distance away, and gradient.
  - **In-Climb**: Climb title & grade badge (`"CAT 2 • 8.4%"`), horizontal distance done/total progress bar, and vertical elevation gained/total height progress bar.
  - **No-Hills Ahead**: Route name alongside remaining distance and elevation gain.
- **Expanded Metrics Grid (`expandVertically = true`)**: In navigation mode, rows expand to `72.dp` with balanced vertical spacing and pure white tabular `#FFFFFF` Roboto Flex metric values.
- **Tactile Action Controls**:
  - Idle state provides dual pills: Left `Load GPX` (`#1E2125`) ↔ `Remove` (`#3A1D1D` crimson) route pill; Right expanded `Start Ride` (`#272A30`).
  - Active recording morphs into a compact centered `Pause` pill (`42.dp`, `#1E2125`), maximizing vertical cockpit legibility.
- **Route Picker & Preview Screens**:
  - **Route Picker Sheet (`RouteSourceSheet`)**: Zero-border `#141416` modal sheet for selecting saved routes, importing external GPX files, or loading built-in alpine test routes.
  - **Route Preview Screen (`GpxRoutePreviewScreen`)**: Full-screen modal combining bounding-box overview map, climb count badge, pure white summary stats, and Canvas elevation profile with `#4ADE80` emerald track and `#F97316` climb highlights.

---

## 5. Settings Screen & Pairing Modals

- **Settings Canvas**: Subtle foundation tone `Color(0xFF111418)` with `statusBarsPadding()`.
- **Settings Cards**: Grouped sections use `Color(0xFF1E2125)` container cards with `20.dp` rounded corners and zero borders. Sub-items are separated by subtle 1px dividers (`#2C3035`).
- **Sensor Pairing Dialog**: Modal dialog (`#141416`, `24.dp` corners, zero border) featuring a radar scan animation, discovered BLE device list, RSSI signal indicators, and a one-tap "Pair" action.

---

## 6. Wear OS Companion (Copilot)

- **Canvas**: Circular OLED black display (`#000000`, `227dp × 227dp` round baseline), zero borders, zero cards.
- **App Icon**: Adaptive Yuzu Electric gradient (`#F3FF6B → #ECFF38 → #CEFF24`) with `#111600` bold italic `B` glyph, plus matching legacy square and round mipmap PNGs.
- **Typography**: Default Wear OS system font (`FontFamily.Default` / `MaterialTheme.typography`) with tabular figures (`tnum`) on numeric readouts.
- **Top Heart Rate Zone Arc**: 4 curved rounded-cap arc segments hugging the top edge of the circular screen (`WARMUP` `#8E99A2`, `AEROBIC` `#8DFF00`, `CARDIO` `#ECFF38`, `PEAK` `#FF2E54`, inactive `#2D3238`), with live HR (`♥ BPM`) anchored directly underneath.
- **3 Ride Metrics**: Hero current speed (`46.sp` white + `KM/H` or `MPH`), followed by an unboxed 2-column row for Distance (`DIST`) and Total Run Time (`TIME`) streamed via `/velo/telemetry`.
- **Bottom Status Beacon**: Compact dot showing link/ride state (`#8DFF00` connected, `#F59E0B` paused with `PAUSED` label, `#FF2E54` disconnected with `NO PHONE` label).

---

## 7. Verification Checklist for Designers & Agents

Before committing any UI changes, verify:
- [ ] Root dashboard background is strictly `Color(0xFF000000)` / pure black.
- [ ] No `Modifier.border(...)` strokes exist on dashboard elements.
- [ ] No bottom navigation bar or tab row exists on the cockpit.
- [ ] Metrics in `BottomMetricsGrid` have no background cards or box containers.
- [ ] Top-right sensor pill displays neutral-colored icons with a chevron trigger.
- [ ] Tapping the top-right sensor pill launches the animated status dialog with an "Add sensors" action.
- [ ] All variable font lookups use thread-safe caching (`ConcurrentHashMap`).
- [ ] `./gradlew :app:testDebugUnitTest` passes.
- [ ] `./gradlew detekt` passes with 0 issues.
