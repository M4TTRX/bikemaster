---
id: "013"
title: Watch permission prompt loop
type: bug
priority: P2
status: done
area: wear
effort: S
audit_ref: [B11]
depends_on: []
assignee: matthieu.roux
---

# 013 — Watch permission prompt loop

## Problem
`checkAndRequestPermissions()` runs in both `onCreate` and **every** `onResume`. Dismissing the system permission dialog resumes the activity, which immediately asks again. After a "deny once" the user can get stuck in a prompt loop. There's no explanation of why heart-rate access is needed.

## Resolution
- Extracted permission state management into `WearPermissionHelper` with `computePermissionState` and `shouldPromptOnLaunch`.
- Restricted permission prompts so `onResume()` never launches the system permission dialog directly, eliminating the prompt loop when the dialog is dismissed or denied.
- Added `WearPermissionScreen` with OLED zero-power design (`#000000` background, tonal button `#27272B`, zero borders, high-contrast typography) to display educational rationale upon denial with an explicit "Grant" button, and an "Open settings" chip upon permanent denial.
- Handled `registerHeartRateSensor()` immediately in the permission result callback and on resume when permissions are granted, streaming heart rate without requiring an app restart.
- Safely guarded `sensorManager.registerListener` with `try / catch (SecurityException)` in `WearCopilotManager.registerHeartRateSensor()`.
- Added unit tests in `WearPermissionHelperTest` covering permission resolution, SDK version variances, and prompt launch suppression across initial launch, single denial, and permanent denial states.

## Evidence
- [`wear/MainActivity.kt#L41`](../../wear/src/main/java/com/velo/wear/MainActivity.kt), [`#L51-L62`](../../wear/src/main/java/com/velo/wear/MainActivity.kt), [`#L69-L73`](../../wear/src/main/java/com/velo/wear/MainActivity.kt)

## Proposed fix
- Request once per launch, tracked with a `rememberSaveable`/instance flag.
- Use `shouldShowRequestPermissionRationale` to show a short in-app explanation screen. On permanent denial, show a "Open settings" chip instead of prompting.
- Keep `registerHeartRateSensor()` in the permission result callback.

## Acceptance criteria
- [x] Denying once doesn't show the dialog again until the user taps an explicit "Grant" action
- [x] Granting starts HR streaming without restarting the app

## Out of scope
Health Services migration.
