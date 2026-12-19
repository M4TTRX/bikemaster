# Cockpit Ride Lifecycle

## Sub-features

- Idle dashboard with `START RIDE` and `Load GPX` controls on `#000000` OLED canvas
- Recording state with `PAUSE` pill and 1 Hz simulated speed updates
- Paused state with `Finish` and `Resume` controls
- Finished state with ride summary and `New Ride` reset

## How to get to it (user POV)

Launch `com.velo.app/.MainActivity`. The app opens directly on the center `DASHBOARD` page.

## Driving it with adb + UIAutomator

Run `python3 .agents/skills/verify/scripts/verify_velo.py --drive cockpit --evidence-dir /tmp/velo-verify`.
The script taps nodes matched by `text="START RIDE"`, `text="PAUSE"`, `text="Finish"`, and `text="New Ride"` from `uiautomator dump`, capturing `idle.png`, `recording.png`, `paused.png`, and `finished.png`.

## Gotchas

- On an emulator, `MockRideSimulator` runs automatically when `mock_simulator_enabled` is on. If speed stays `0.0`, open Settings (swipe right) and enable Mock Ride Simulator.
- Grant `ACCESS_FINE_LOCATION`, `POST_NOTIFICATIONS`, `BLUETOOTH_SCAN`, and `BLUETOOTH_CONNECT` via `pm grant` before launching so runtime permission dialogs do not block UIAutomator taps.
