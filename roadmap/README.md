# Velo Roadmap & Ticket Backlog

This folder holds work tickets as plain Markdown files, so humans and AI agents can pick them up without an external tracker.
The initial backlog comes from the codebase audit of 2026-10-05 (security, hygiene, clarity, documentation, AI-agent readiness).

- Product roadmap for the watch app: [`../WEAR_OS_ROADMAP.md`](../WEAR_OS_ROADMAP.md)
- GPX Map & Navigation Architecture Blueprint: [`../docs/gpx-navigation-architecture.md`](../docs/gpx-navigation-architecture.md)
- GPX Navigation Interactive HUD Mock: [`../docs/mocks/gpx-navigation-hud.html`](../docs/mocks/gpx-navigation-hud.html)
- GPX Navigation Agent Learnings & Steering Log: [`GPX_NAVIGATION_LEARNINGS.md`](GPX_NAVIGATION_LEARNINGS.md)
- Ticket template: [`TEMPLATE.md`](TEMPLATE.md)
- Tickets: [`tickets/`](tickets/)

## How to pick up a ticket

1. Choose the lowest-numbered ticket with `status: todo` at the highest priority (`P0` → `P1` → `P2`) whose `depends_on` tickets are all `done`.
2. **For GPX Navigation tickets (`041`–`050`)**: Read [`../docs/gpx-navigation-architecture.md`](../docs/gpx-navigation-architecture.md), [`../docs/mocks/gpx-navigation-hud.html`](../docs/mocks/gpx-navigation-hud.html), and [`GPX_NAVIGATION_LEARNINGS.md`](GPX_NAVIGATION_LEARNINGS.md) before starting.
3. Set `status: in-progress` and fill in `assignee` in the frontmatter, and commit that change on its own.
4. Do the work on a branch named `ticket/<id>-<slug>` (e.g. `ticket/004-wheel-distance`).
5. Meet **every** acceptance criterion and testing directive. Unit tests, Detekt, and lint must pass (`./gradlew :app:testDebugUnitTest detekt lintDebug`).
6. Record implementation discoveries, any deviations from the blueprint, and downstream steering notes in [`GPX_NAVIGATION_LEARNINGS.md`](GPX_NAVIGATION_LEARNINGS.md).
7. Set `status: done`, add a short `## Resolution` section (what changed, PR/commit link), and update the index table below.

### Status values
`todo` · `in-progress` · `blocked` · `done` · `wontfix`

### Priority
- **P0**: wrong ride data, battery drain, or blocks building/publishing. Do it now.
- **P1**: security/privacy, core features, docs, and the test and CI checks that let us verify changes.
- **P2**: maintainability, refactors, polish.

## Decisions / accepted behaviour

| Topic | Decision |
| :--- | :--- |
| Mock simulator on physical devices | **Intended.** When `mock_simulator_enabled` is on, `DefaultRideRepository` uses simulator telemetry on any device, ignoring real sensor input. Do **not** "fix" this (audit finding B5 was rejected). The ViewModel's emulator gate on start/resume is a separate concern. |
| Shared `applicationId` across `:app` and `:wear` | **Required** for Wearable Data Layer routing. Keep it. |
| GPX Navigation HUD Typography & Colors | All numeric metric values use pure white (`#FFFFFF`) `Roboto Flex (width = 65f, weight = 700)`; Hero Speed uses `Barlow Condensed Italic` (`#FFFFFF`); only Heart Rate uses the 4-bar colored zone capsule system (scaling up on climbs). |

## Index

| ID | Title | Type | Priority | Status | Audit ref |
| :-- | :-- | :-- | :-- | :-- | :-- |
| [001](tickets/001-commit-staged-work.md) | Commit staged work in logical slices | chore | P0 | done | H1 |
| [002](tickets/002-portable-jdk-toolchain.md) | Replace hard-coded JDK path with Gradle toolchain | build | P0 | done | H2, A2 |
| [003](tickets/003-wear-version-code.md) | Distinct wear `versionCode` and aligned SDK targets | build | P0 | done | H4 |
| [004](tickets/004-wheel-distance-accumulation.md) | Fix wheel-sensor distance under/double counting | bug | P0 | done | B1 |
| [005](tickets/005-average-power-integration.md) | Fix average power calculation | bug | P0 | done | B2 |
| [006](tickets/006-watch-relaunch-loop.md) | Stop watch relaunching every 3 s while recording | bug | P0 | done | B3 |
| [007](tickets/007-watch-polling-cancelled-scope.md) | Watch status polling dies after first `onStop` | bug | P0 | done | B4 |
| [008](tickets/008-elevation-gain-noise.md) | Elevation gain inflated by GPS altitude noise | bug | P1 | done | B6 |
| [009](tickets/009-foreground-service-hardening.md) | Harden `RideTrackingService` | bug | P1 | done | B7 |
| [010](tickets/010-wear-capability-listener-leak.md) | Capability listener leak & stale `isConnected` | bug | P2 | done | B8 |
| [011](tickets/011-paired-sensor-reconnect-storm.md) | Paired sensors reconnect on every settings change | bug | P2 | done | B9 |
| [012](tickets/012-ride-pipeline-thread-safety.md) | Thread-safety of ride pipeline mutable state | bug | P2 | done | B10 |
| [013](tickets/013-wear-permission-prompt-loop.md) | Watch permission prompt loop | bug | P2 | done | B11 |
| [014](tickets/014-structured-paired-device-storage.md) | Structured, validated paired-device storage | security | P1 | done | S1 |
| [015](tickets/015-remove-health-data-logs.md) | Remove health data from logs | security | P1 | done | S2 |
| [016](tickets/016-trim-permissions.md) | Remove unused / over-broad permissions | security | P1 | done | S3 |
| [017](tickets/017-enable-r8-release.md) | Enable R8 for release builds | security | P1 | done | S4 |
| [018](tickets/018-backup-rules.md) | Define backup / data-extraction rules | security | P2 | done | S5 |
| [019](tickets/019-validate-wear-payloads.md) | Validate Wear Data Layer payloads | security | P2 | done | S6 |
| [020](tickets/020-ble-scan-filters.md) | Use BLE `ScanFilter`s for sensor discovery | perf | P2 | done | S7 |
| [021](tickets/021-dependency-cleanup.md) | Dependency cleanup | chore | P2 | done | H3 |
| [022](tickets/022-no-swallowed-exceptions.md) | Stop swallowing exceptions silently | refactor | P2 | done | H5 |
| [023](tickets/023-deduplicate-code.md) | Remove duplicated code and magic numbers | refactor | P2 | done | H6, H10 |
| [024](tickets/024-isolate-demo-code.md) | Isolate emulator/demo code from production paths | refactor | P2 | done | H7 |
| [025](tickets/025-meaningful-unit-tests.md) | Unit tests for parsing, persistence and accumulation | test | P1 | done | H8, A2 |
| [026](tickets/026-ci-and-static-analysis.md) | CI workflow + static analysis | ci | P1 | done | H9, A2 |
| [027](tickets/027-split-large-files.md) | Split `SettingsScreen` and other large files | refactor | P2 | todo | C1, A5 |
| [028](tickets/028-uistate-uievent.md) | Introduce `UiState` / `UiEvent` | refactor | P2 | todo | C2 |
| [029](tickets/029-split-ble-sensor-manager.md) | Extract `SensorClassifier` from `BleSensorManager` | refactor | P2 | todo | C3 |
| [030](tickets/030-shared-wear-contract-module.md) | `:shared` module for the phone↔watch contract | refactor | P2 | todo | C4 |
| [031](tickets/031-naming-and-nonnull-deps.md) | Fix misleading names; non-null settings dependency | refactor | P2 | todo | C5 |
| [032](tickets/032-string-resources.md) | Move UI strings to resources | i18n | P2 | todo | C6 |
| [033](tickets/033-kdoc-public-apis.md) | KDoc for public APIs and GATT parsing | docs | P2 | todo | C7 |
| [034](tickets/034-readme.md) | Add project `README.md` | docs | P1 | done | D1 |
| [035](tickets/035-wear-protocol-spec.md) | Document phone↔watch protocol | docs | P1 | done | D2 |
| [036](tickets/036-correct-wear-roadmap.md) | Correct `WEAR_OS_ROADMAP.md` | docs | P1 | done | D3 |
| [037](tickets/037-architecture-doc.md) | Phone data-pipeline architecture doc | docs | P2 | todo | D4 |
| [038](tickets/038-license-changelog-privacy.md) | LICENSE, CHANGELOG, privacy note | docs | P2 | todo | D5 |
| [039](tickets/039-agents-md.md) | Add root `AGENTS.md` | agents | P1 | done | A1, A4 |
| [040](tickets/040-align-oled-skill.md) | Align `compose-oled-ui` skill with code | agents | P1 | done | A3 |
| [041](tickets/041-gpx-models-and-xml-parser.md) | GPX domain models, streaming XML parser, and elevation-aware ETA | chore | P1 | done | GPX-1 |
| [042](tickets/042-climb-detection-engine.md) | GPX climb and hill detection engine with steep-incline rule | chore | P1 | done | GPX-2 |
| [043](tickets/043-pluggable-route-repository-and-intents.md) | Pluggable `GpxRouteSource`, local route persistence, and external GPX intents | chore | P1 | done | GPX-3 |
| [044](tickets/044-breadcrumb-navigation-and-hr-zone-time.md) | Breadcrumb navigation engine, off-course detector, and HR zone time tracker | chore | P1 | done | GPX-4 |
| [045](tickets/045-mock-simulator-gpx-replay.md) | Extend `MockRideSimulator` and `DefaultRideRepository` to replay active GPX routes | chore | P1 | done | GPX-5 |
| [046](tickets/046-maplibre-oled-style-and-composable.md) | Integrate MapLibre Native SDK, OLED vector style, and oversized rider puck | chore | P1 | done | GPX-6 |
| [047](tickets/047-barlow-speed-and-action-bar-controls.md) | Bundle Barlow Condensed Italic speed font and build animated route action controls | chore | P1 | done | GPX-7 |
| [048](tickets/048-route-source-sheet-and-preview-screen.md) | Build OLED Route Picker sheet and animated GPX Route Preview screen | chore | P1 | done | GPX-8 |
| [049](tickets/049-dynamic-row1-and-climbing-hr-hud.md) | Build Dynamic Row 1 climb/zone components and adaptive 4-bar climbing HR | chore | P1 | done | GPX-9 |
| [050](tickets/050-animated-split-screen-cockpit-integration.md) | Assemble animated Split-Screen Cockpit HUD and verify end-to-end GPX navigation | chore | P1 | done | GPX-10 |
| [051](051-system-accent-and-color-discipline.md) | Replace hardcoded emerald green with system dynamic accent, blue route/arrival, and orange climbs | chore | P1 | done | GPX-11 |
| [052](052-map-contrast-and-place-labels.md) | Overhaul OLED MapLibre style for higher contrast and city, park, and street name labels | chore | P1 | done | GPX-12 |
