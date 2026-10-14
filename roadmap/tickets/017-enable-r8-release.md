---
id: "017"
title: Enable R8 for release builds
type: security
priority: P1
status: done
area: build
effort: S
audit_ref: [S4]
depends_on: []
assignee: matthieu.roux
---

# 017 — Enable R8 for release builds

## Problem
`isMinifyEnabled` is set to `false` in both `:app` and `:wear` release build types. Production APKs ship un-obfuscated with full symbols, larger binary size, and unused code. Furthermore, `:wear/proguard-rules.pro` does not even exist despite being referenced in `wear/build.gradle.kts`.

## Resolution
- Enabled `isMinifyEnabled = true` and `isShrinkResources = true` in the `release` buildType of both `:app` and `:wear`.
- Created and configured `wear/proguard-rules.pro` with rules for `@Keep` annotated models, Wearable Data Layer APIs, Health Services client, Wear Compose, and stripping `Log.v` / `Log.d`.
- Tightened `app/proguard-rules.pro` from keeping all Nordic BLE members to retaining only public/protected APIs and callbacks, kept `@Keep` annotated classes/members/enums for DataStore serialization, and maintained `Log.v` / `Log.d` call stripping via `-assumenosideeffects`.
- Annotated DataStore and telemetry models and enums with `@Keep` (`PairedBleDevice`, `SensorDataType`, `MetricType`, `RideStatus`, `UnitSystem`, `HeartRateZone`, `SpeedSource`, `RideTelemetry`, `ThemeMode`, `WatchRideStatus`) to guarantee field and enum entry preservation during R8 minification.
- Added `androidx.fragment.ktx` dependency to `:wear` to satisfy Android Lint's `InvalidFragmentVersionForActivityResult` vital release check.
- APK size measurably reduced:
  - `:app`: 13.56 MB -> 2.76 MB (~80% reduction)
  - `:wear`: 25.03 MB -> 2.94 MB (~88% reduction)
- Verified with `assembleRelease`, `testReleaseUnitTest`, and `assembleDebug testDebugUnitTest`.

## Evidence
- [`app/build.gradle.kts#L23`](../../app/build.gradle.kts): `isMinifyEnabled = false`
- [`wear/build.gradle.kts#L23`](../../wear/build.gradle.kts): `isMinifyEnabled = false`
- `wear/proguard-rules.pro`: Missing file.
- [`app/proguard-rules.pro#L4`](../../app/proguard-rules.pro): Overly broad `-keep class no.nordicsemi.android.ble.** { *; }`

## Proposed fix
1. Create `wear/proguard-rules.pro` with necessary rules for Wear Compose and Health/Wearable APIs.
2. Tighten `app/proguard-rules.pro` keeping only required public APIs and `@Keep` annotated models.
3. Enable `isMinifyEnabled = true` and `isShrinkResources = true` in `release` blocks of both `:app` and `:wear`.
4. Add R8 rules to strip `Log.v` and `Log.d` calls in release builds.

## Acceptance criteria
- [x] `./gradlew assembleRelease` succeeds for both `:app` and `:wear`.
- [x] APK size is measurably reduced.
- [x] Nordic BLE and DataStore deserialization function correctly in release mode.

## Out of scope
App signing / key management.
