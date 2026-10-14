# Wear OS Companion App Roadmap & Architecture

This document outlines the architecture, implementation milestones, and future enhancements for the dedicated Velo Wear OS companion app.

---

## 1. Overview & Current Status

- **Status**: 🟡 **In active development / Local test builds verified on hardware** (No automated release pipeline or Play Store track yet).
- **Tested Hardware**: Google Pixel Watch 3 paired with Google Pixel 9 Pro Fold over Wearable Data Layer.
- **Key Capabilities**:
  - **Shared Application ID**: Both handheld and watch modules use `com.velo.app` for seamless Wearable Data Layer routing and unified Play Store delivery.
  - **Auto-Launch Companion**: Starting or resuming a ride recording on the phone automatically wakes up and launches the companion app on the watch via an explicit one-shot `/velo/open_companion` command received by `WearOsDataListenerService` (with a high-priority heads-up notification fallback if background activity launches are restricted). Status updates are decoupled from launching, eliminating relaunch alert loops (Ticket 006).
  - **Real-Time Optical PPG Heart Rate**: Captures live BPM from optical wrist PPG sensors (`Sensor.TYPE_HEART_RATE` with `SENSOR_DELAY_NORMAL`) and forwards raw sensor events directly over `/velo/heart_rate` without software decimation into the phone app's telemetry pipeline (hardware sensor delivers events at ~1 Hz intervals).
  - **Minimalist OLED Cockpit**: True pitch-black (`#000000`) background with Wear OS 6 standard Roboto Flex typography displaying live time and an 11dp three-state status dot:
    - 🟢 **Connected** (Ride active / idle in sync with phone)
    - 🟡 **Paused** (Ride paused)
    - 🔴 **Not Connected** (Disconnected / searching)

---

## 2. Architecture & Data Flow

> [!NOTE]
> For the complete endpoint specifications, wire encoding formats, and sequence diagrams, see the [Wear OS Protocol Specification](docs/wear-protocol.md).

```mermaid
flowchart LR
    subgraph Watch["Wear OS Smartwatch (:wear)"]
        Sensor["PPG Optical HR Sensor<br/>(Sensor.TYPE_HEART_RATE)"] -->|Raw sensor events| WatchMgr["WearCopilotManager"]
        WatchListener["WearOsDataListenerService<br/>(Background Listener)"] -->|One-shot launch intent| WatchUI["MainActivity / CopilotScreen<br/>(OLED Cockpit UI)"]
        WatchMgr -->|StateFlow status| WatchUI
    end

    subgraph Phone["Phone App (:app)"]
        WearOsMgr["WearOsManager<br/>(Data Layer Manager)"] -->|wearOsHeartRate Flow| Repo["RideRepository<br/>(Telemetry and Lifecycle)"]
        Repo -->|Lifecycle state and commands| WearOsMgr
        Repo -->|telemetry Flow| UI["RideDashboardScreen<br/>(Phone UI)"]
    end

    WatchMgr -->|/velo/heart_rate (Raw BPM)| WearOsMgr
    WatchMgr -->|/velo/status_request (3s Polling)| WearOsMgr
    WearOsMgr -->|/velo/open_companion (Auto-Launch)| WatchListener
    WearOsMgr -->|/velo/status (RECORDING / PAUSED / IDLE)| WatchMgr
```

---

## 3. Implementation Milestones

### Phase 1: Architecture & Dependencies ✅
- Added `:wear` module in `settings.gradle.kts` targeting compileSdk 35 / minSdk 30.
- Unified application ID `com.velo.app` across `:app` and `:wear` modules.
- Configured distinct `versionCode` scheme for the wear module (Ticket 003).
- Added Wear Compose Material 3 (`1.0.0-alpha30`) and Play Services Wearable (`19.0.0`).

### Phase 2: Sensor Access & Heart Rate Streaming ✅
- Configured permissions: `BODY_SENSORS`, `health.READ_HEART_RATE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`.
- Implemented runtime permission flows in `MainActivity.kt`.
- Raw optical PPG measurement via `SensorManager.TYPE_HEART_RATE` with `SENSOR_DELAY_NORMAL` (forwards raw events directly without software throttling; hardware sensor driver typically samples at ~1 Hz).
- Binary 4-byte big-endian BPM transmission over `/velo/heart_rate`.

### Phase 3: Bi-Directional Wearable Data Layer Sync ✅
- Implemented `WearOsManager` on phone and `WearCopilotManager` on watch.
- Two-way status synchronization:
  - Phone broadcasts `/velo/status` (`RECORDING`, `PAUSED`, `IDLE`, `FINISHED`).
  - Watch requests status on connection and via 3-second periodic polling via `/velo/status_request` (lifecycle-resilient, Ticket 007).
- Auto-wake companion app:
  - Phone sends explicit `/velo/open_companion` one-shot trigger on ride start and resume.
  - Background `WearOsDataListenerService` only launches `MainActivity` and posts a heads-up notification if the app is not already foregrounded.
  - Notification is cancelled when `MainActivity` is active/resumed (`onCreate()`, `onNewIntent()`, `onResume()`).
  - `/velo/status` messages update state only and never trigger launches or alert notifications, eliminating the 3-second relaunch loop (Ticket 006).

### Phase 4: Pitch-Black OLED UI ✅
- Strict `#000000` background for maximum battery efficiency on circular OLED displays.
- Roboto Flex variable font numerals with cached font families per `compose-oled-ui` best practices.
- Centered layout with three-state status dot (🟢 Green, 🟡 Yellow, 🔴 Red).

### Phase 5: Protocol Specification & Test Verification ✅
- Documented complete wire protocol, payload formats, and sequence diagrams in [`docs/wear-protocol.md`](docs/wear-protocol.md) (Ticket 035).
- Added unit tests for `WearOsDataListenerService` and `WearCopilotManager` covering path filtering, launch logic, and lifecycle state (Tickets 006, 007, 025).

---

## 4. Next Roadmap Enhancements & Backlog

### Quality & Protocol Hardening (Backlog)
- [ ] **Capability Listener Leak & Connection Tracking (Ticket 010)**: Clean up `CapabilityClient` listeners on teardown and prevent stale `isConnected` states when watch unpairs or goes out of range.
- [ ] **Permission Prompt Loop Prevention (Ticket 013)**: Add graceful degraded state when watch body sensor permissions are permanently denied, preventing prompt loops.
- [ ] **Payload Validation (Ticket 019)**: Validate message lengths and contents defensively on both phone and watch against truncated or malformed packets.
- [ ] **Shared Contract Module (Ticket 030)**: Extract communication paths, status constants, and wire formats into a shared `:shared` module to remove duplicate definitions.
- [ ] **Automated Release & Distribution Pipeline**: Set up automated signing, bundle building, and Play Store track releases for `:wear`.

### Product & Feature Enhancements
- [ ] **Ambient Mode Support (`AmbientLifecycleObserver`)**: Dimmed low-bit rendering at 10-second refresh intervals when the wrist drops while keeping optical heart rate sampling active.
- [ ] **Wear OS Tiles & Complications**: Quick-start tile on the watch carousel to launch a ride and view weekly cycling stats.
- [ ] **Haptic Alerts**: Gentle wrist vibration cues for heart rate zone thresholds (e.g. entering Peak Zone) or auto-pause detection.
- [ ] **Standalone Watch Recording**: Fallback offline GPS / HR recording when cycling without a phone, with automatic sync upon reconnection.
