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

## 2. Color System & Design Tokens

### Base & Tonal Surfaces (Layered Contrast)

```text
Canvas (#000000) ──> Surface (#111418) ──> Containers (#1E2125) ──> Interactive (#272A30)
```

| Token | Hex Value | Role & Usage |
| :--- | :--- | :--- |
| `CanvasBase` | `#000000` | Pure pitch-black root background for the active cockpit and Wear OS screen. |
| `SurfaceBase` | `#111418` | Deep foundation tone for settings screen canvas and background panels. |
| `DialogSurface` | `#141416` | OLED modal dialog and bottom sheet surface (high contrast against black). |
| `SurfaceContainer` | `#1E2125` | Tonal pill backgrounds, settings cards, and secondary groupings. |
| `SurfaceContainerHigh` | `#272A30` / `#282B30` | Active button controls, highlighted toggles, and modal action pills. |
| `BadgeContainer` | `#2C3037` | Circular icon badges inside status pills and sensor list cards. |

### Typography & Text Hierarchy

| Token | Hex Value | Role & Usage |
| :--- | :--- | :--- |
| `OnSurface` | `#FFFFFF` / `#E2E2E6` | Primary speed digits, metric values, and headline labels. |
| `OnSurfaceVariant` | `#A3A3A3` / `#C2C7CF` | Metric category titles, unit labels (`KM/H`, `RPM`, `W`), subtitles. |
| `TextDisabled` | `#75787E` | Disconnected state labels and inactive sensor metadata. |
| `GlyphMuted` | `#8E9196` | Chevron triggers, trailing affordances, and subtle icons. |

### Physiological Biometric Zones (Heart Rate)

| Zone | Spectrum Hue | Hex Value | Physiological Range |
| :--- | :--- | :--- | :--- |
| **Inactive / Standby** | Muted Charcoal | `#444444` | Disconnected HRM or 0 BPM |
| **Zone 1: Warmup** | Sky Blue | `#38BDF8` | $< 115\text{ BPM}$ (Active recovery) |
| **Zone 2: Aerobic** | Emerald Green | `#22C55E` | $115\text{–}139\text{ BPM}$ (Endurance tempo) |
| **Zone 3: Cardio** | Vibrant Orange | `#F97316` | $140\text{–}164\text{ BPM}$ (Lactate threshold) |
| **Zone 4: Peak** | Crimson Red | `#EF4444` | $165+\text{ BPM}$ (Max effort / anaerobic) |

### Functional Telemetry Accents

| Accent | Hex Value | Application |
| :--- | :--- | :--- |
| `PowerGold` | `#FACC15` | Cycling power wattage (`W`) and FTP target indicators. |
| `CadenceTeal` | `#2DD4BF` | Pedaling cadence (`RPM`) metrics. |
| `ActiveGreen` | `#4ADE80` | Connected sensor badges and live GPS status dots. |
| `FinishCrimson` | `#5A1D1D` | Finish ride button container (`#FFDAD6` on-color). |

---

## 3. Typography Rules (Roboto Flex)

Velo standardizes on Google Fonts' **Roboto Flex** continuous parametric variable font, utilizing dynamic stance adjustments to optimize digit legibility.

### Dynamic Stance Strategy (Colossal Hero Speed)

| Digits Displayed | Width Axis (`wdth`) | Weight (`wght`) | Font Size | Optical Behavior |
| :--- | :--- | :--- | :--- | :--- |
| **Single-Digit** (e.g. `8.5`) | `75` (Wide) | `300` | `175.sp` | Expansive stance maximizes optical impact at low speeds. |
| **Two-Digit** (e.g. `32.4`) | `38` (Condensed) | `300` | `170.sp` | Balances digit height with lateral screen margins. |
| **Three-Digit** (e.g. `104.2`) | `26` (Ultra-Condensed) | `300` | `145.sp` | Prevents line-wrapping without sacrificing height. |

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
- **Idle State**: Full-width capsule (`height = 58.dp`, `#284863` container, text `"Start"`).
- **Recording State**: Full-width capsule (`height = 58.dp`, `#3E4853` container, text `"Pause"`).
- **Paused State**: Split row with crimson `"Finish"` (`#5A1D1D`) and slate `"Resume"` (`#3E4853`).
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

- **Canvas**: Circular OLED black display (`#000000`, 390px $\times$ 390px baseline).
- **Top Status Beacon**: Compact status dot showing phone link state (Green = connected, Amber = paused, Red = disconnected).
- **Center Focus**: Giant clock time display (`54.sp`, Roboto Flex) and live optical heart rate streaming to the handheld cockpit over the Wearable Data Layer API.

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
