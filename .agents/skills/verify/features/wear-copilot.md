# Wear Copilot

## Sub-features

- Watch `CopilotScreen` status dot (`CONNECTED` green, `PAUSED` yellow, `NOT_CONNECTED` red)
- 24h / 12h clock display in Roboto Flex on `#000000` OLED canvas
- Wearable Data Layer sync over `/velo/status`, `/velo/heart_rate`, `/velo/status_request`, `/velo/open_companion`

## How to get to it (user POV)

Install `:wear` APK on a paired Wear OS emulator or watch and open `com.velo.app` on Wear OS (`com.velo.wear.MainActivity`).

## Driving it with adb + UIAutomator

Target the Wear OS serial (`adb -s <wear-serial> shell am start -n com.velo.app/com.velo.wear.MainActivity`) and verify the status dot updates as the handheld starts, pauses, and finishes a ride.

## Gotchas

- `:app` and `:wear` must share `applicationId = "com.velo.app"` (enforced by `BuildConfigInvariantTest`), otherwise Play Services Wearable Data Layer drops messages silently.
- Requires paired phone and watch nodes via the Wear OS Emulator Pairing Assistant for live end-to-end Data Layer transport.
