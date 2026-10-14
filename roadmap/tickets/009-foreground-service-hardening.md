---
id: "009"
title: Harden RideTrackingService
type: bug
priority: P1
status: done
area: app
effort: M
audit_ref: [B7]
depends_on: []
assignee: matthieu.roux
---

# 009 — Harden RideTrackingService

## Problem
- The manifest declares `foregroundServiceType="location|connectedDevice"`, but `startForeground` only passes `FOREGROUND_SERVICE_TYPE_LOCATION`. The BLE connection isn't covered by the FGS type.
- The notification never changes from "Speed: 0.0 km/h", "Ride resumed", etc.
- `START_STICKY` restarts the service with a `null` intent. The `when` has no branch for that, so a zombie service stays alive with no foreground notification.
- `catch (e: Throwable)` around `startForeground` hides real failures (e.g. missing location permission on Android 14+) and leaves the ride running without an FGS. The OS can then kill it.
- `onDestroy` is an empty override.

## Resolution
- Updated `RideTrackingService` to resolve foreground service types dynamically (`FOREGROUND_SERVICE_TYPE_LOCATION or FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE` on API 29+/34+) based on held location and Bluetooth permissions.
- Replaced `START_STICKY` with `START_NOT_STICKY` and added null-intent handling that calls `stopSelf()` immediately to prevent zombie instances upon process death.
- Attached a coroutine job to `RideTrackingService` observing `rideRepository.telemetry` (throttled to 1 Hz) and updating the notification dynamically with live speed, distance, and elapsed time (supporting metric and imperial unit systems).
- Added interactive notification action buttons for Pause/Resume and Stop via service PendingIntents, synchronizing state with `rideRepository`.
- Replaced empty `onDestroy` with proper cancellation of the service coroutine scope and telemetry job.
- Added `errorMessage: StateFlow<String?>`, `reportError`, and `clearError` to `RideRepository` and `RideViewModel`.
- Reported missing permissions and foreground service startup failures to the UI via repository error state, displaying user-visible error banners and Toasts rather than failing silently.
- Added comprehensive unit tests in `RideTrackingServiceTest` verifying foreground service type resolution across SDKs and permission combinations, notification formatting across states/unit systems, and null telemetry handling.

## Evidence
- [`AndroidManifest.xml#L43-L47`](../../app/src/main/AndroidManifest.xml)
- [`RideTrackingService.kt#L36-L72`](../../app/src/main/java/com/velo/app/service/RideTrackingService.kt)
- [`RideViewModel.kt#L164-L177`](../../app/src/main/java/com/velo/app/viewmodel/RideViewModel.kt): service start errors are swallowed

## Proposed fix
- Pass `LOCATION or CONNECTED_DEVICE` (API 29+/34+ as appropriate), checking permissions first.
- Return `START_NOT_STICKY` (the ride state is in memory and won't survive a restart anyway), or handle `null` by stopping itself.
- Have the service observe `rideRepository.telemetry` (sampled at ~1 Hz, or less often to save battery) and update the notification with speed/distance/time. Add Pause/Resume/Stop notification actions.
- Report FGS start failure back to the UI, e.g. via a repository error state, instead of swallowing it.
- Remove the empty `onDestroy` override, or use it to cancel the observing scope.

## Acceptance criteria
- [x] On Android 14+, starting a ride with location + BT permissions gives an FGS with both types (`adb shell dumpsys activity services com.velo.app`)
- [x] The notification shows live speed/distance while recording
- [x] Killing the process doesn't leave a notification-less service running
- [x] Missing permission shows a user-visible message rather than failing silently

## Out of scope
Persisting ride state across process death. Possible follow-up ticket.
