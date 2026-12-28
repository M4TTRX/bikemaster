# AGENTS.md — AI Agent Onboarding & Engineering Invariants

Welcome to **Velo**! This document provides AI coding assistants, autonomous agents, and human contributors with an authoritative guide to the project architecture, operational runbooks, core non-negotiables, and development conventions.

---

## 1. Project Summary & Architecture

**Velo** is an open-source, high-performance cycling computer and telemetry platform for Android and Wear OS. The application is built with Kotlin and Jetpack Compose, designed specifically for battery efficiency, outdoor sunlight legibility, and true pitch-black OLED cockpit displays.

### Module Hierarchy

```text
velo/
├── app/               # Handheld Android bike computer application (:app)
│   ├── src/main/java/com/velo/app/
│   │   ├── data/          # Repositories (Ride, Settings) and DataStore persistence
│   │   ├── model/         # Telemetry state, sensor definitions, display units
│   │   ├── sensors/       # BLE GATT manager, GPS location, mock simulator
│   │   ├── service/       # RideTrackingService (hardened foreground service)
│   │   ├── ui/            # Jetpack Compose OLED dashboard, cockpit, settings
│   │   └── viewmodel/     # State management & presentation logic
│   └── src/test/java/     # Unit tests for BLE parsing, accumulators, repositories
├── wear/              # Wear OS smartwatch companion application (:wear)
│   ├── src/main/java/com/velo/wear/
│   │   ├── presentation/  # Wear Compose UI (CopilotScreen, low-power status)
│   │   ├── sensor/        # Health Services / SensorManager optical HR streaming
│   │   └── service/       # WearableListenerService for phone commands & sync
│   └── src/test/java/     # Wear OS unit tests
├── .agents/           # Agent skills and toolsets
│   └── skills/
│       ├── compose-oled-ui/SKILL.md  # OLED & cockpit UI design guidelines
│       └── pr-visual-diff/SKILL.md   # Before/After emulator recording & PR comparison table workflow
├── config/            # Detekt static analysis configuration and baselines
├── docs/              # Architecture and protocol specifications (wear-protocol.md)
├── gradle/            # Gradle wrapper and version catalog (libs.versions.toml)
└── roadmap/           # Architectural backlog and ticket tracker (roadmap/README.md)
```

### Key Subsystems & Communication
- **Phone↔Watch Link**: Bi-directional communication using the Google Play Services **Wearable Data Layer API** (`/velo/heart_rate`, `/velo/command`, `/velo/status`). See [`docs/wear-protocol.md`](docs/wear-protocol.md) for full wire protocol details.
- **Sensor Pipeline**: BLE GATT connectivity for Cycling Speed and Cadence (CSC `0x1816`), Heart Rate Monitors (HRM `0x180D`), and Cycling Power (CPS `0x1818`), alongside FusedLocation GPS.
- **Foreground Tracking**: Continuous tracking handled by `RideTrackingService` using `location` and `connectedDevice` foreground service types.
- **Offline / Simulator**: Synthetic sensor simulation via `MockRideSimulator` for rapid development and testing.

---

## 2. Core Invariants & Non-Negotiables

These rules are strict, project-wide invariants. Automated agents must **never** violate them.

| Topic | Invariant Rule | Rationale |
| :--- | :--- | :--- |
| **Shared `applicationId`** | `:app` and `:wear` must both have `applicationId = "com.velo.app"`. | Required by Google Play Services Wearable Data Layer API for node discovery, capability matching, and message routing. Differentiating IDs breaks watch communication. |
| **Mock Simulator on Hardware** | When `mock_simulator_enabled` is ON, `DefaultRideRepository` uses simulated telemetry on any device (including physical phones), ignoring real sensors. | Deliberate decision (`roadmap/README.md`). Enables field testing, screenshot generation, and dynamic font width validation on physical devices without bike sensors. |
| **True Pitch Black OLED** | Cockpit dashboard background canvas MUST be pure black `#000000` (`Color(0xFF000000)`). | 0 mA current draw on OLED / AMOLED subpixels; vital for multi-hour outdoor rides under direct sunlight. |
| **Zero-Border Policy** | Never add border strokes (`Modifier.border(...)`) to dashboard buttons, cards, tiles, or pills. | Eliminates unnecessary luminous subpixels on OLED displays and prevents visual clutter. Tonal surface contrast must be used instead. |
| **Thread-Safe Font Cache** | Roboto Flex variable font caching must use `ConcurrentHashMap`. | Avoids thread-safety hazards and race conditions during concurrent recompositions across UI elements. |

### Invariant Enforcement Table

| Rule | Enforced By |
| :--- | :--- |
| **Shared `applicationId`** | `BuildConfigInvariantTest.appAndWearShareIdenticalApplicationId` |
| **Zero-Border Policy** | `UiInvariantsTest.zeroBorderPolicyInHandheldUi` |
| **14.sp Minimum Typography Floor** | `TypographyAccessibilityTest` |
| **Lifecycle-Aware State Collection** | `UiInvariantsTest.lifecycleAwareStateCollectionOnly` |
| **Thread-Safe Font Cache** | `UiInvariantsTest.variableFontsUseThreadSafeCache` |
| **Single Unit-Conversion Constants** | `UiInvariantsTest.unitConversionConstantsLiveInRideConstants` |
| **Android Manifest & Wear Permissions** | `PermissionsManifestTest` |
| **Backup & Paired-Device Exclusion Rules** | `BackupRulesTest` |
| **Static Analysis & Lint** | `./gradlew detekt lintDebug` (CI) |

### Invariants: Do's and Don'ts

#### Application Identity & Build Configuration
- **DO** keep `applicationId = "com.velo.app"` in both `app/build.gradle.kts` and `wear/build.gradle.kts`.
- **DO** use distinct `versionCode` for `:app` and `:wear` (e.g. 100,000+ offset for wear) to support multi-APK Play Store uploads.
- **DON'T** rename the wear application ID to `com.velo.wear` or create separate package namespaces for Data Layer endpoints.

#### Mock Simulator
- **DO** allow `DefaultRideRepository` to emit mock telemetry when the simulator toggle is active, regardless of device hardware.
- **DON'T** add hardware checks (e.g. `Build.FINGERPRINT` checks) to `DefaultRideRepository` to gate simulator output. (The UI ViewModel's developer settings visibility is a separate presentation concern).

#### OLED Cockpit & UI Design
- **DO** use `Modifier.background(Color(0xFF000000))` or `Color.Black` for the main dashboard canvas.
- **DO** use tonal surface differentiation (`#1E1E20` for pills, `#27272B` for active controls, `#141416` for cards/dialogs) without borders.
- **DO** use high-contrast white (`#FFFFFF`) or high-intensity amber/emerald for metrics, and neutral grey (`#A3A3A3`) for labels.
- **DON'T** use dark grey base backgrounds like `#121212` or Material surface elevation tints for the bike dashboard.
- **DON'T** apply `Modifier.border(...)` or outline strokes to metric tiles or cockpit widgets.

---

## 3. Key Development Commands

All tasks are managed via the Gradle wrapper (`./gradlew`).

### Build & Compilation
```bash
# Compile debug APKs for both handheld (:app) and wear (:wear) modules
./gradlew assembleDebug

# Compile specific modules
./gradlew :app:assembleDebug
./gradlew :wear:assembleDebug

# Compile release APKs (with R8 and resource shrinking enabled)
./gradlew assembleRelease
```

### Testing
```bash
# Run unit tests across all modules
./gradlew testDebugUnitTest

# Run unit tests for a specific module
./gradlew :app:testDebugUnitTest
./gradlew :wear:testDebugUnitTest
```

### Static Analysis & Verification
```bash
# Run Detekt static analysis
./gradlew detekt

# Run Android Lint
./gradlew lintDebug

# Run all checks (unit tests, detekt, lint)
./gradlew check
```

> [!TIP]
> **Environment Note**: If running Gradle commands in a sandboxed terminal or container returns `Unable to locate a Java Runtime`, retry running the command with sandbox bypass enabled (e.g., `BypassSandbox=true`).

### ADB & Device Deployment
```bash
# Install debug build to connected device / emulator
./gradlew :app:installDebug
./gradlew :wear:installDebug

# Launch the handheld app
adb shell am start -n com.velo.app/.MainActivity

# Capture screenshot reliably (without shell stdout buffering stalls)
adb exec-out screencap -p > capture.png
```

---

## 4. Codebase & Architectural Conventions

### StateFlow & Presentation (UDF)
- Follow **Unidirectional Data Flow (UDF)**: ViewModels expose immutable `StateFlow<T>` streams; UI triggers actions via events.
- Never expose `MutableStateFlow` from ViewModels or Repositories; expose read-only `asStateFlow()`.
- Use `collectAsStateWithLifecycle()` from `androidx.lifecycle.compose` (not standard `collectAsState()`) in composables to pause collection when the app is in the background.
- Consolidate fine-grained parameters into cohesive `UiState` and `UiEvent` objects (see ticket 028) rather than drilling dozens of individual primitive arguments.

### Exception Handling
- **Zero Swallowed Exceptions**: Never use empty `catch (e: Exception)` or `catch (e: Throwable)` blocks.
- Catch specific checked exceptions (`SecurityException`, `IOException`, `IllegalArgumentException`) whenever possible.
- Always log caught exceptions with appropriate severity (`Log.w` or `Log.e`) along with diagnostic context.
- Surface operational failures (e.g. BLE permission denied, foreground service launch rejection) to ViewModel state so the user can be notified.

### Concurrency & Sensors
- Wrap BLE GATT callbacks and hardware listeners inside Coroutine `callbackFlow` builders with proper cleanup in `awaitClose`.
- Telemetry accumulation and mutable ride state must be executed on a single serialized dispatcher (e.g., `Dispatchers.Default.limitedParallelism(1)`) to avoid race conditions and lost updates.
- Keep calculations off the main thread: never block `Dispatchers.Main` with sensor computations, cryptographic checks, or DataStore disk I/O.

### Compose Optimization & Dynamic Typography
- Keep `@Composable` functions stateless where possible; hoist state to callers or ViewModels.
- Avoid memory allocations inside 1Hz telemetry redraws:
  - Memoize formatters and avoid repeated string concatenations in hot paths.
  - Variable font lookups (`Roboto Flex`) must be cached in a `ConcurrentHashMap` rather than dynamically instantiated inside composables.

---

## 5. Skill Integration

When designing, refactoring, or verifying bike computer UI and Wear OS screens, consult and adhere to:

👉 **[`DESIGN.md`](DESIGN.md)** — Core design system, color tokens, layout anatomies, and zero-border/unboxed OLED invariants.
👉 **[`.agents/skills/compose-oled-ui/SKILL.md`](.agents/skills/compose-oled-ui/SKILL.md)** — Compose implementation patterns, variable font caching, and emulator verification.
👉 **[`.agents/skills/pr-visual-diff/SKILL.md`](.agents/skills/pr-visual-diff/SKILL.md)** — Mandatory Before/After emulator video & GIF capture, visual verification, and PR comparison table workflow for UI/animation changes.
👉 **[`docs/gpx-navigation-architecture.md`](docs/gpx-navigation-architecture.md)** — Authoritative GPX Map & Breadcrumb Navigation architecture, climb detection, and state transition choreography.
👉 **[`docs/mocks/gpx-navigation-hud.html`](docs/mocks/gpx-navigation-hud.html)** — Interactive OLED cockpit mock showing No-Map vs Map states and live spring transition choreography.

These documents cover:
- Zero-power OLED design rules (color palettes, contrast ratios, daylight legibility).
- Unboxed metric layout on pure `#000000` pitch black (no cards, no container boxes, no borders).
- Zero bottom navigation bar policy (tactile full-width action buttons only).
- Unified top-right sensor status pill and animated privacy-style telemetry dialog.
- Parametric variable font configuration (Roboto Flex width condensation vs weight expansion across 1, 2, and 3-digit metrics).
- Battery-preserving lifecycle and state invalidation practices.
- Zero-border modal sheets and alert dialogs.
- On-device emulator verification, reliable screenshot capture, and UIAutomator inspection.

---

## 6. Roadmap & Ticket Workflow for Agents

The repository uses file-based ticket management under [`roadmap/`](roadmap/):
1. **Pick Ticket**: Find the lowest-numbered ticket with `status: todo` at the highest priority whose `depends_on` dependencies are all `done`.
2. **Review Context & Learnings**: Check `roadmap/README.md`, [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](roadmap/GPX_NAVIGATION_LEARNINGS.md) (for GPX navigation tickets `041`–`050`), and recent git commits (`git log --oneline -n 15`) to align with existing conventions and prior agent discoveries.
3. **Fulfill Acceptance Criteria**: Meet every acceptance criterion and testing directive in the ticket, adding necessary unit tests and documentation.
4. **Verify**: Ensure `./gradlew assembleDebug testDebugUnitTest` and `./gradlew detekt` pass.
5. **Log Learnings & Mark Done**: Record any discoveries, deviations, or downstream steering adjustments in [`roadmap/GPX_NAVIGATION_LEARNINGS.md`](roadmap/GPX_NAVIGATION_LEARNINGS.md), update the ticket frontmatter to `status: done`, add a `## Resolution` section, and update the index in `roadmap/README.md`.
6. **Commit**: Use Conventional Commits referencing the ticket number: `type(scope): description (ticket-id)`.
