# Velo Wear OS Communication Protocol Specification

This specification documents the communication contract between the Velo handheld Android application (`:app`) and the Wear OS companion application (`:wear`) over the Google Play Services Wearable Data Layer API.

---

## 1. Overview & Architecture

Velo uses Google Play Services **Wearable Data Layer API** for bidirectional, low-latency inter-device communication between the bike computer running on an Android handheld and a companion app running on a paired Wear OS smartwatch.

```text
┌─────────────────────────────────┐                 ┌─────────────────────────────────┐
│     Handheld App (:app)         │                 │    Wear OS Companion (:wear)    │
│                                 │                 │                                 │
│  ┌───────────────────────────┐  │                 │  ┌───────────────────────────┐  │
│  │    RideRepository         │  │                 │  │    WearCopilotManager     │  │
│  └─────────────┬─────────────┘  │                 │  └─────────────┬─────────────┘  │
│                │                │                 │                │                │
│  ┌─────────────▼─────────────┐  │  Wearable Data  │  ┌─────────────▼─────────────┐  │
│  │    WearOsManager          │◄─┼─────────────────┼─►│  WearOsDataListenerService│  │
│  │    (MessageClient)        │  │     Layer       │  │  (WearableListenerService)│  │
│  └───────────────────────────┘  │                 │  └───────────────────────────┘  │
└─────────────────────────────────┘                 └─────────────────────────────────┘
```

### Transport Mechanisms

- **MessageClient**: Low-latency point-to-point RPC and event stream delivery (`sendMessage`). Messages are delivered asynchronously over Bluetooth, local Wi-Fi, or Google Cloud relay.
- **NodeClient**: Enumerates active paired nodes (`connectedNodes`) to determine device reachability.
- **CapabilityClient**: Discovers reachable nodes advertising the `velo_wear_app` capability to verify companion installation.
- **WearableListenerService**: Background service on Wear OS (`WearOsDataListenerService`) receiving messages and waking up the companion application when the UI is not active.

### Application ID & Signing Requirements

Both `:app` and `:wear` modules declare the identical application ID:
```kotlin
applicationId = "com.velo.app"
```
Wearable Data Layer routes messages only between applications sharing the exact same package name and signed with matching signing certificates.

---

## 2. Capability & Discovery

| Capability Name | Advertising Module | Probing Module | Purpose |
| :--- | :--- | :--- | :--- |
| `velo_wear_app` | `:wear` (`wear.xml`) | `:app` (`WearOsManager`) | Identifies whether the companion app is installed on the connected watch |

### Installation Flow
If `velo_wear_app` is not detected on connected nodes, the handheld app can trigger `WearOsManager.installCompanionApp()`:
1. **Remote Store Launch**: Invokes `RemoteActivityHelper.startRemoteActivity` targeting node ID with `market://details?id=com.velo.app` to open the Google Play Store directly on the watch.
2. **Handheld Store Fallback**: Launches the Play Store on the handheld with the same package URI, allowing the user to select the paired watch target.

---

## 3. Endpoints & Wire Formats

The protocol defines five message paths under the `/velo/` namespace:

| Path | Direction | Payload Wire Format | Frequency / Trigger | Handling Component | Description |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `/velo/heart_rate` | Watch → Phone | 4-byte big-endian `Int32` (BPM) | ~1 Hz (sensor event) | `WearOsManager` | Real-time optical PPG heart rate measurement |
| `/velo/status` | Phone → Watch | UTF-8 String (`RECORDING`, `PAUSED`, `IDLE`, `FINISHED`) | On ride state change & reply to status request | `WearCopilotManager` & `WearOsDataListenerService` | Handheld ride recording lifecycle state |
| `/velo/status_request` | Watch → Phone | 1-byte flag (`0x01`) | On watch start & every 3,000 ms polling | `WearOsManager` | Request current ride recording state and latest telemetry |
| `/velo/open_companion` | Phone → Watch | 1-byte flag (`0x01`) | On ride start & ride resume | `WearOsDataListenerService` | Remote wake-up trigger to launch watch companion UI |
| `/velo/telemetry` | Phone → Watch | 26-byte big-endian versioned binary frame | 1 Hz clock tick, state transitions, & reply to status request | `WearCopilotManager` | Live speed, distance, elapsed time, HR, and unit system |

---

## 4. Endpoint Specifications

### 4.1. `/velo/heart_rate`

Transmits real-time heart rate captured from the watch's optical photoplethysmography (PPG) wrist sensor to the phone's telemetry pipeline.

- **Sender**: `WearCopilotManager.broadcastHeartRate(bpm: Int)` on `:wear`.
- **Receiver**: `WearOsManager.onMessageReceived` on `:app`.
- **Trigger**: Fired when `Sensor.TYPE_HEART_RATE` emits an event with `accuracy >= 0` and `bpm > 0`. Rate is determined by `SensorManager.SENSOR_DELAY_NORMAL` (~1 Hz).
- **Wire Format**:
  - Exact 4 bytes.
  - Big-endian signed 32-bit integer:
    ```kotlin
    ByteBuffer.allocate(4).putInt(bpm).array()
    ```
- **Phone Unpacking & Validation**:
  ```kotlin
  val hr = parseAndValidateHeartRate(data) ?: return
  _isConnected.value = true
  _isCompanionInstalled.value = true
  _wearOsHeartRate.value = hr
  restartHeartbeatTimeout()
  ```
  Payload must be exactly 4 bytes and heart rate must be within `25..250 bpm`. Payloads with invalid byte length or out-of-range values are rejected with a warning.
- **Side Effects on Phone**: Updates `wearOsHeartRate` StateFlow, sets `isConnected = true`, and sets `isCompanionInstalled = true`.

---

### 4.2. `/velo/status`

Broadcasts the current ride state from the handheld to the watch companion, controlling cockpit UI coloring and status indicators.

- **Sender**: `WearOsManager.sendRideStatus(status: String)` on `:app`.
- **Receiver**:
  - `WearCopilotManager.onMessageReceived` (when watch app is foregrounded).
  - `WearOsDataListenerService.onMessageReceived` (when watch app is backgrounded).
- **Trigger**: Emitted whenever `RideRepository` changes state (`startRecording`, `pauseRecording`, `resumeRecording`, `finishRide`, `resetToIdle`), and as a direct response to `/velo/status_request`.
- **Wire Format**: UTF-8 encoded text string (`status.toByteArray(Charsets.UTF_8)`).
- **Payload Values**:
  | Status Value | Meaning | Watch Cockpit Indicator | Dot Color |
  | :--- | :--- | :--- | :--- |
  | `RECORDING` | Handheld is actively recording ride data | `WatchRideStatus.CONNECTED` | Green (`#4CAF50`) |
  | `PAUSED` | Ride recording is temporarily paused | `WatchRideStatus.PAUSED` | Yellow (`#FFC107`) |
  | `IDLE` | No active ride, bike computer ready | `WatchRideStatus.CONNECTED` | Green (`#4CAF50`) |
  | `FINISHED` | Ride completed, summary ready | `WatchRideStatus.CONNECTED` | Green (`#4CAF50`) |
  | `NOT_CONNECTED` / `DISCONNECTED` | Loss of Bluetooth / Data Layer link | `WatchRideStatus.NOT_CONNECTED` | Red (`#F44336`) |
- **Watch Interpretation**:
  Incoming status strings are matched strictly against `RideStatus` entries (`RECORDING`, `PAUSED`, `IDLE`, `FINISHED`, `CONNECTED`, `NOT_CONNECTED`, `DISCONNECTED`). Unrecognized status strings log a warning and retain previous UI state without triggering unexpected state transitions.
  ```kotlin
  val matched = RideStatus.entries.find { it.name.equals(status.trim(), ignoreCase = true) }
  ```
- **Background Handling**: `WearOsDataListenerService` treats `/velo/status` strictly as telemetry state and **never** triggers an activity launch or notification from status updates, preventing relaunch loops.

---

### 4.3. `/velo/status_request`

Polls the handheld for its current ride status to synchronize state after watch app launch, reconnect, or screen wake.

- **Sender**: `WearCopilotManager.checkConnectionAndRequestStatus()` on `:wear`.
- **Receiver**: `WearOsManager.onMessageReceived` on `:app`.
- **Trigger**:
  - Immediately when `WearCopilotManager.start()` registers connected nodes.
  - Periodically every 3,000 ms (`POLLING_INTERVAL_MS = 3000L`) inside `pollingJob` while watch UI is active.
- **Wire Format**: Single byte `byteArrayOf(1)`.
- **Receiver Behavior**:
  - Sets `_isConnected.value = true` and `_isCompanionInstalled.value = true`.
  - Immediately replies to the sender node ID via `/velo/status` containing `currentRideStatus.toByteArray(Charsets.UTF_8)`.

---

### 4.4. `/velo/open_companion`

Remotely wakes up the watch and launches the Velo companion app when the rider starts or resumes a workout on the handheld.

- **Sender**: `WearOsManager.openCompanionApp()` on `:app`.
- **Receiver**: `WearOsDataListenerService.onMessageReceived` on `:wear`.
- **Trigger**: Invoked when `RideRepository.startRecording()` or `RideRepository.resumeRecording()` is called on the phone.
- **Wire Format**: Single byte `byteArrayOf(1)`.
- **Launch Sequencing**:
  1. `WearOsDataListenerService` inspects `MainActivity.isForeground`.
  2. If `MainActivity.isForeground == false`:
     - Calls `startActivity(launchIntent)` with `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_SINGLE_TOP or FLAG_ACTIVITY_CLEAR_TOP`.
     - Displays a high-priority heads-up notification (`NOTIFICATION_ID = 2001`, channel `"velo_companion_launch"`, category `CATEGORY_WORKOUT`) so the user can tap to launch if OEM background activity start restrictions intervene.
  3. If `MainActivity.isForeground == true`:
     - Cancels any existing companion launch notification and takes no action.

### 4.5. `/velo/telemetry`

Streams the latest ride telemetry snapshot from the handheld bike computer to the watch companion so the circular cockpit displays live Speed, Distance, Total Run Time, and Heart Rate alongside its 4-bar HR zone arc.

- **Sender**: `WearOsManager.sendTelemetry(telemetry: WearTelemetry)` on `:app`.
- **Receiver**: `WearCopilotManager.onMessageReceived` on `:wear`.
- **Trigger**: Fired on each 1 Hz clock tick during active rides, on ride state transitions (`RECORDING`, `PAUSED`, `FINISHED`, `IDLE`), and immediately alongside `/velo/status` when replying to `/velo/status_request`.
- **Wire Format** (exact 26 bytes, big-endian, defined in `WearProtocol.encodeTelemetry` / `decodeTelemetry`):
  | Offset | Size | Type | Field | Constraints |
  | :--- | :--- | :--- | :--- | :--- |
  | `0` | 1 byte | `Byte` | `version` | Must equal `1` (`TELEMETRY_FORMAT_VERSION`) |
  | `1` | 4 bytes | `Float` | `speedKmh` | Finite, `>= 0f` |
  | `5` | 8 bytes | `Double` | `distanceMeters` | Finite, `>= 0.0` |
  | `13` | 8 bytes | `Long` | `elapsedTimeSeconds` | `>= 0L` |
  | `21` | 4 bytes | `Int` | `heartRateBpm` | `>= 0` |
  | `25` | 1 byte | `Byte` | `flags` | Bit 0 (`0x01`) = `isImperial` |
- **Validation**: Payloads with invalid length, unrecognized version, non-finite/negative speed or distance, or negative elapsed time/heart rate are rejected and logged with a warning, leaving the previous UI state intact.

---

## 5. Sequence Diagrams

### 5.1. Connection Handshake & Periodic Polling

When the user launches the companion app on the watch or the watch awakens:

```mermaid
sequenceDiagram
    participant Watch as Wear OS Companion (:wear)
    participant Phone as Handheld App (:app)

    Note over Watch: MainActivity onStart()
    Watch->>Watch: WearCopilotManager.start()
    Watch->>Watch: Query NodeClient.connectedNodes
    alt No connected nodes
        Watch->>Watch: Set status = NOT_CONNECTED (Red dot)
    else Connected nodes present
        Watch->>Watch: Set status = CONNECTED (Green dot)
        Watch->>Phone: /velo/status_request [0x01]
        Phone->>Watch: /velo/status ["RECORDING" | "PAUSED" | "IDLE"]
        Watch->>Watch: Update status & cockpit UI
    end

    loop Every 3000 ms (POLLING_INTERVAL_MS)
        Watch->>Phone: /velo/status_request [0x01]
        Phone->>Watch: /velo/status [currentRideStatus]
    end
```

---

### 5.2. Ride Start & Remote Wake-Up

When the rider starts recording a ride on the handheld bike computer:

```mermaid
sequenceDiagram
    participant Phone as Handheld App (:app)
    participant WatchListener as WearOsDataListenerService (:wear)
    participant WatchUI as MainActivity / WearCopilotManager (:wear)

    Note over Phone: User taps START on Phone Dashboard
    Phone->>Phone: RideRepository.startRecording()
    Phone->>WatchListener: /velo/open_companion [0x01]
    Phone->>WatchUI: /velo/status ["RECORDING"]

    alt Watch UI not in foreground
        WatchListener->>WatchUI: startActivity(MainActivity)
        WatchListener->>WatchListener: showCompanionNotification(HIGH_PRIORITY)
    else Watch UI already active
        WatchListener->>WatchListener: cancelNotification()
    end

    Note over WatchUI: MainActivity onStart() / onResume()
    WatchUI->>WatchUI: WearCopilotManager.start()
    WatchUI->>WatchUI: registerHeartRateSensor()
    WatchUI->>WatchListener: cancelNotification()

    loop Optical PPG HR (~1 Hz)
        WatchUI->>Phone: /velo/heart_rate [Int32 BPM big-endian]
        Phone->>Phone: Update WearOsManager & RideTelemetry
    end
```

---

### 5.3. Ride Pause, Resume, and Finish Lifecycle

Transitions during ride pauses, stops, and resets:

```mermaid
sequenceDiagram
    participant Phone as Handheld App (:app)
    participant Watch as Wear OS Companion (:wear)

    Note over Phone: User taps PAUSE (or Auto-Pause)
    Phone->>Watch: /velo/status ["PAUSED"]
    Watch->>Watch: Set status = PAUSED (Yellow dot)

    Note over Phone: User taps RESUME
    Phone->>Watch: /velo/open_companion [0x01]
    Phone->>Watch: /velo/status ["RECORDING"]
    Watch->>Watch: Set status = CONNECTED (Green dot)

    Note over Phone: User taps FINISH
    Phone->>Watch: /velo/status ["FINISHED"]
    Watch->>Watch: Keep status = CONNECTED (Summary state)

    Note over Phone: User taps DISCARD / RESET
    Phone->>Watch: /velo/status ["IDLE"]
    Watch->>Watch: Set status = CONNECTED (Green dot)
```

---

### 5.4. Disconnection & Reconnection

Behavior during RF link loss or when watch moves out of Bluetooth range:

```mermaid
sequenceDiagram
    participant Watch as Wear OS Companion (:wear)
    participant Phone as Handheld App (:app)

    Note over Watch,Phone: Bluetooth link lost / out of range
    Watch->>Watch: Polling discovers connectedNodes.isEmpty()
    Watch->>Watch: Set status = NOT_CONNECTED (Red dot)

    Note over Watch,Phone: Bluetooth link re-established
    Watch->>Watch: Polling discovers connectedNodes.isNotEmpty()
    Watch->>Phone: /velo/status_request [0x01]
    Phone->>Watch: /velo/status [currentRideStatus]
    Watch->>Watch: Restore status (Green or Yellow dot)
    Watch->>Phone: Resume /velo/heart_rate streaming
```

---

## 6. Implementation References

- Handheld Wear Manager: [`app/src/main/java/com/velo/app/sensors/WearOsManager.kt`](file:///Users/matthieu.roux/dev/velo/app/src/main/java/com/velo/app/sensors/WearOsManager.kt)
- Watch Communication Manager: [`wear/src/main/java/com/velo/wear/communication/WearCopilotManager.kt`](file:///Users/matthieu.roux/dev/velo/wear/src/main/java/com/velo/wear/communication/WearCopilotManager.kt)
- Watch Background Listener: [`wear/src/main/java/com/velo/wear/communication/WearOsDataListenerService.kt`](file:///Users/matthieu.roux/dev/velo/wear/src/main/java/com/velo/wear/communication/WearOsDataListenerService.kt)
- Watch Ride Status Enum: [`wear/src/main/java/com/velo/wear/data/WatchRideStatus.kt`](file:///Users/matthieu.roux/dev/velo/wear/src/main/java/com/velo/wear/data/WatchRideStatus.kt)
- Unit Tests:
  - [`wear/src/test/java/com/velo/wear/communication/WearCopilotManagerTest.kt`](file:///Users/matthieu.roux/dev/velo/wear/src/test/java/com/velo/wear/communication/WearCopilotManagerTest.kt)
  - [`wear/src/test/java/com/velo/wear/communication/WearOsDataListenerServiceTest.kt`](file:///Users/matthieu.roux/dev/velo/wear/src/test/java/com/velo/wear/communication/WearOsDataListenerServiceTest.kt)
