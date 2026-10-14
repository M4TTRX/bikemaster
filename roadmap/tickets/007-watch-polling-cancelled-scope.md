---
id: "007"
title: Watch status polling dies after first onStop
type: bug
priority: P0
status: done
area: wear
effort: S
audit_ref: [B4]
depends_on: []
assignee: matthieu.roux
---

# 007 — Watch status polling dies after first onStop

## Problem
`WearCopilotManager.stop()` calls `scope.cancel()` on a `val` scope. When the activity comes back (`onStart` → `start()`), the polling coroutine is launched into the cancelled scope and never runs. After the screen first turns off, the watch never refreshes the connection state or requests ride status.

## Resolution
- Replaced `scope.cancel()` in `WearCopilotManager.stop()` with cancelling only the dedicated `pollingJob: Job?`, allowing subsequent calls to `start()` on screen wake to launch fresh polling coroutines without dying.
- Added `destroy()` and `close()` on `WearCopilotManager` to safely cancel the underlying CoroutineScope when the activity is destroyed (`MainActivity.onDestroy()`), preventing any coroutine leaks.
- Made dependencies injectable with defaults in `WearCopilotManager` to allow clean JVM unit testing of lifecycle transitions and polling state without hardware dependencies.
- Added unit tests in `WearCopilotManagerTest` verifying restart after stop, scope retention during stop, scope cancellation on destroy, idempotency, and status updates.

## Evidence
- [`WearCopilotManager.kt#L39`](../../wear/src/main/java/com/velo/wear/communication/WearCopilotManager.kt): `private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)`
- [`WearCopilotManager.kt#L72-L80`](../../wear/src/main/java/com/velo/wear/communication/WearCopilotManager.kt): `scope.cancel()`
- [`wear/MainActivity.kt#L64-L78`](../../wear/src/main/java/com/velo/wear/MainActivity.kt): `start()`/`stop()` tied to `onStart`/`onStop`

## Proposed fix
Keep a `pollingJob: Job?` and cancel only that in `stop()`. Better still, use `lifecycleScope.launch { repeatOnLifecycle(STARTED) { ... } }` from the activity so the lifecycle owns cancellation.

## Acceptance criteria
- [x] After screen-off → screen-on, the status dot updates within one polling interval when the phone pauses/resumes
- [x] No coroutine leaks after `onDestroy`

## Out of scope
The relaunch loop (ticket 006).
