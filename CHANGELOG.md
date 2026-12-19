# Changelog

All notable changes to BikeMaster (Velo) are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - Unreleased

### Added
- OLED pitch-black (`#000000`) cycling computer cockpit with zero-border layout and dynamic variable typography (`Roboto Flex` and `Barlow Condensed Italic`).
- Multi-sensor Bluetooth LE support for Cycling Speed/Cadence (`0x1816`), Heart Rate (`0x180D`), and Cycling Power (`0x1818`) with persistent pairing and auto-reconnect.
- Wear OS companion app (`:wear`, versionCode offset `1_000_000 + versionCode`) streaming optical heart rate over Wearable Data Layer API.
- GPX route import, Komoot URL import, climb detection, breadcrumb navigation, and MapLibre Native vector map rendering.
- Ride recording with hardened foreground service (`location|connectedDevice`), auto-pause, noise-filtered elevation gain, and local ride history.
- Interactive past-ride telemetry charts with scrubbing, zoom/pan, HR zone legend, and GPX/TCX export/share.
- Optional Health Connect workout sync (exercise session, route, speed, distance, elevation, cadence, heart rate, power).
- In-app Privacy & Permissions rationale dialog for Health Connect (`ACTION_SHOW_PERMISSIONS_RATIONALE` / `VIEW_PERMISSION_USAGE`).
- Opt-in release signing via `release-signing.properties` or environment variables for both `:app` and `:wear`.

### Changed
- Upgraded `:app` `compileSdk` and `targetSdk` to API 36 (Android 16) to meet Google Play requirements.
- Upgraded MapLibre Android SDK to `11.13.5` and disabled `useLegacyPackaging` for 16 KB memory page size compliance.
- Synced updated BikeMaster Yuzu Electric launcher icons across `:app` and `:wear`.
- Disabled Android Backup on `:wear` (`android:allowBackup="false"`).

### Security & Governance
- R8 minification and resource shrinking enabled for release builds in both `:app` and `:wear`.
- Native symbol table packaging enabled for release bundles (`ndk.debugSymbolLevel = "SYMBOL_TABLE"`).
- Added `PRIVACY.md`, `CHANGELOG.md`, and `docs/release-checklist.md`.
