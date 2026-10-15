---
id: "021"
title: Dependency cleanup
type: chore
priority: P2
status: done
area: build
effort: S
audit_ref: [H3]
depends_on: []
assignee: matthieu.roux
---

# 021 — Dependency cleanup

## Problem
The Gradle build files contain unused and non-standard dependency declarations:
- `:app` includes `androidx.fragment:fragment-ktx`, but the app is 100% Jetpack Compose using `ComponentActivity`.
- `:wear` includes `androidx.health:health-services-client`, but heart rate streaming currently uses standard Android `SensorManager`.
- `:app` declares `androidx.wear:wear-remote-interactions:1.1.0` as an inline hardcoded string bypassing `libs.versions.toml`.
- `:wear` uses `wear-compose-material3:1.0.0-alpha30`, an early preview.

## Resolution
- Removed `androidx.fragment:fragment-ktx` from `:app` and `:wear` modules as well as `gradle/libs.versions.toml`. Excluded legacy transitive `androidx.fragment:fragment` from Google Play Services dependencies in `:app` and `:wear`, cleanly resolving Android Lint's `InvalidFragmentVersionForActivityResult` check without needing unused fragment libraries.
- Replaced hardcoded inline string `"androidx.wear:wear-remote-interactions:1.1.0"` in `:app` with `libs.androidx.wear.remote.interactions` managed via `gradle/libs.versions.toml`.
- Removed unreferenced `androidx.health:health-services-client` dependency from `:wear` module, cleaned up its version and library entries from `gradle/libs.versions.toml`, and removed unused Health Services Proguard keep rule from `wear/proguard-rules.pro`.
- Verified compilation and tests with `./gradlew assembleDebug testDebugUnitTest lint detekt assembleRelease testReleaseUnitTest`.

## Evidence
- [`app/build.gradle.kts#L47`](../../app/build.gradle.kts): `implementation(libs.androidx.fragment.ktx)`
- [`app/build.gradle.kts#L62`](../../app/build.gradle.kts): `implementation("androidx.wear:wear-remote-interactions:1.1.0")`
- [`wear/build.gradle.kts#L61`](../../wear/build.gradle.kts): `implementation(libs.androidx.health.services.client)`

## Proposed fix
1. Remove `androidx.fragment.ktx` from `:app` and `libs.versions.toml`.
2. Move `wear-remote-interactions` into `libs.versions.toml`.
3. Remove unused `health-services-client` from `:wear`, or keep it if Health Services migration is actively underway.
4. Clean up unused version definitions in `gradle/libs.versions.toml`.

## Acceptance criteria
- [x] No unreferenced libraries in `build.gradle.kts`.
- [x] All dependencies managed through `gradle/libs.versions.toml`.
- [x] App and wear compile cleanly.

## Out of scope
Upgrading Compose BOM version.
