# Velo 🚴‍♂️

[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-purple.svg)](https://kotlinlang.org)
[![Platform](https://img.shields.io/badge/Platform-Android%20%7C%20Wear%20OS-green.svg)](https://developer.android.com)

**Velo** is an open-source, high-performance cycling computer and telemetry tracking app for Android and Wear OS. Designed from the ground up for outdoor readability, battery efficiency, and pitch-black OLED displays.

---

## ✨ Key Capabilities

- **Zero-Power OLED Styling**: Built with Jetpack Compose featuring pure `#000000` pitch-black backgrounds, high-contrast dynamic typography (Roboto Flex), and zero-border metric tiles for maximum daylight legibility and minimal battery draw on OLED displays.
- **Customizable Cockpit Dashboard**: Configurable primary and secondary metric tiles (Speed, Cadence, Heart Rate, Power, Distance, Elapsed Time, Average Speed, Elevation Gain).
- **Multi-Sensor Bluetooth LE Connectivity**:
  - **Cycling Speed and Cadence (CSC)**: Standard BLE GATT profile support with automatic wheel circumference calibration and roll-over protection.
  - **Heart Rate Monitors (HRM)**: Standard BLE GATT heart rate service (`0x180D`).
  - **Cycling Power Meters (CPS)**: Cycling power measurement (`0x1818`) with 1 Hz energy integration for accurate average and peak power calculations.
  - **Persistent Sensor Pairing**: Structured, validated device storage powered by AndroidX DataStore with automatic background reconnection.
- **Wear OS Wrist PPG Companion**:
  - Dedicated Wear OS companion app (`:wear`) streaming real-time optical PPG heart rate over the Wearable Data Layer API at 1 Hz. See [Wear Protocol Specification](docs/wear-protocol.md) for endpoint specifications, wire format, and sequence diagrams.
  - Automatic companion app wake-up and launch when recording starts on the phone.
  - Bi-directional ride state synchronization (Recording, Paused, Idle) with a low-power 3-state cockpit display.
- **FusedLocation GPS & Elevation**:
  - High-accuracy GPS tracking via Google Play Services `FusedLocationProviderClient`.
  - Noise-filtered elevation gain calculation with deadband thresholding and hysteresis to prevent GPS altitude jitter.
- **Battery-Safe Foreground Service**:
  - Robust `RideTrackingService` declaring explicit `location` and `connectedDevice` foreground service types for Android 14+ / 15 compliance.
  - Reliable continuous recording when the screen turns off or while running in the background.
- **Built-in Mock Simulator**: End-to-end testing of real-time sensor dynamics directly within the Android emulator without needing physical sensors or GPS motion.

---

## 📱 Module Structure

Velo is organized as a multi-module Gradle project:

```text
velo/
├── app/               # Handheld Android bike computer application
│   ├── src/main/java/com/velo/app/
│   │   ├── data/          # Repositories (Ride, Settings) and persistence
│   │   ├── model/         # Telemetry models, sensor state, display units
│   │   ├── sensors/       # BLE GATT manager, GPS location, mock simulator
│   │   ├── service/       # RideTrackingService (foreground tracking)
│   │   ├── ui/            # Jetpack Compose OLED dashboard & settings
│   │   └── viewmodel/     # RideViewModel state management
│   └── src/test/java/     # Unit tests for BLE parsing, accumulators, repos
├── wear/              # Wear OS smartwatch companion application
│   ├── src/main/java/com/velo/wear/
│   │   ├── presentation/  # Wear Compose UI (CopilotScreen, status dot)
│   │   ├── sensor/        # Health Services / SensorManager PPG HR tracking
│   │   └── service/       # WearableListenerService for phone commands
│   └── src/test/java/     # Wear OS unit tests
├── config/            # Detekt static analysis rules and baselines
├── docs/              # Protocol specifications and architecture docs (wear-protocol.md)
├── gradle/            # Gradle wrapper and version catalog (libs.versions.toml)
└── roadmap/           # Architecture backlog and roadmap tracking tickets
```

> [!NOTE]
> Both `:app` and `:wear` share the identical `applicationId = "com.velo.app"`. This is required by Google Play Services Wearable Data Layer API for capability discovery, message routing, and unified Play Store release.

---

## 🛠️ Development Prerequisites

- **Java Development Kit (JDK)**: JDK 17 (automatically provisioned via Gradle JVM toolchain).
- **Android SDK**:
  - `compileSdk`: 35 (Android 15)
  - `minSdk`: 26 (Android 8.0 Oreo) for `:app`, 30 (Android 11) for `:wear`
  - `targetSdk`: 35 (Android 15)
- **Android Studio**: Android Studio Ladybug (2024.2.1) or newer recommended.
- **Build System**: Gradle with version catalog (`gradle/libs.versions.toml`).

---

## 🚀 Building & Running

All builds and tests can be executed via the Gradle wrapper (`./gradlew`):

### Compile Debug APKs
Compile debug APKs for both the handheld (`:app`) and Wear OS (`:wear`) modules:
```bash
./gradlew assembleDebug
```

### Run Unit Tests
Run unit tests across all modules:
```bash
./gradlew testDebugUnitTest
```
To run tests for a specific module:
```bash
./gradlew :app:testDebugUnitTest
./gradlew :wear:testDebugUnitTest
```

### Static Analysis & Linting
Run Detekt static analysis:
```bash
./gradlew detekt
```

Run Android Lint:
```bash
./gradlew lintDebug
```

Run all verification checks (tests, detekt, and lint):
```bash
./gradlew check
```

### Deploy to Devices
1. Connect an Android phone and Wear OS watch via USB or Wireless ADB.
2. Grant Bluetooth and Location permissions on the phone for BLE scanning.
3. Select the `app` or `wear` run configuration in Android Studio, or install via ADB:
   ```bash
   ./gradlew :app:installDebug
   ./gradlew :wear:installDebug
   ```

---

## 🚴 Mock Simulator Guide

Velo includes an integrated `MockRideSimulator` that generates synthetic cycling dynamics for development and testing on the Android Emulator without needing physical hardware or GPS movement.

### Features Simulated
- **Speed**: Sinusoidal cycling speed around ~32 km/h (0–44 km/h range).
- **Cadence**: Dynamic pedal cadence between 60 and 110 RPM.
- **Heart Rate**: Dynamic heart rate cycling across training zones (90–185 BPM: Warmup → Aerobic → Cardio → Peak).
- **Power**: Cycling power fluctuations between 120W and 380W (~210W average).
- **Distance & Time**: Distance calculated at 1 Hz from simulated speed; elapsed ride time accumulated.
- **Elevation Gain**: Incremental elevation gain simulation.

### Enabling the Simulator in Android Emulator
1. Start an Android Virtual Device (AVD) running Android 8.0+ (API 26+).
2. Launch the **Velo** app.
3. Tap the **Settings** icon (gear) in the top right corner of the dashboard.
4. Scroll down to the **Developer & Emulator** section (visible when running on an emulator).
5. Toggle **Live Sensor Simulator** to **ON**.
6. Return to the main dashboard and press **START**.
7. The cockpit will render real-time live telemetry curves for speed, cadence, HR, and power.

> [!TIP]
> The mock simulator bypasses real sensor input when enabled, making it ideal for UI verification, layout testing under varied metric widths, screenshot generation, and battery-efficiency profiling.

---

## 🤝 Contributing

Contributions are welcome! Please check out [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines on code style, commit conventions, and pull request workflows.

For architectural decisions and ongoing backlog items, refer to [roadmap/README.md](roadmap/README.md).

---

## 📄 License

This project is licensed under the Apache License, Version 2.0. See the [LICENSE](LICENSE) file for details.
