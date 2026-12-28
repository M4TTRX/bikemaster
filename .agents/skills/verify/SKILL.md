---
name: verify
description: "Scripted verification driver for the Velo Android bike computer and Wear OS companion. Launches the APK on an Android emulator or device via adb, drives real UI journeys using UIAutomator, captures pixel-accurate screenshots, and cleans up without deleting evidence."
---

# Verify Velo

## Launch

Build and install the debug APK, grant runtime permissions, and launch `com.velo.app/.MainActivity` on a connected emulator or device (`Pixel_8` AVD if booting locally):

```sh
ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}" ./gradlew :app:assembleDebug
python3 .agents/skills/verify/scripts/verify_velo.py --launch --evidence-dir /tmp/velo-verify
```

Ready means `adb shell pidof com.velo.app` returns a PID and UIAutomator XML contains `"START RIDE"` or `"PAUSE"`.

## Doctor

Read-only check confirming `adb` sees a booted device (`sys.boot_completed=1`), `com.velo.app` is installed, and the display is awake:

```sh
python3 .agents/skills/verify/scripts/verify_velo.py --doctor
```

Run `--doctor` first whenever any UI drive step looks stuck or unresponsive.

## Drive

Run the scripted user journey (`cockpit-ride-lifecycle` or `gpx-route-navigation`) using stable UIAutomator text and `content-desc` selectors rather than hardcoded coordinates:

```sh
python3 .agents/skills/verify/scripts/verify_velo.py --drive cockpit --evidence-dir /tmp/velo-verify
```

See [features/README.md](features/README.md) for the mapped journeys and selectors.

## Evidence

- Proof artifacts are written under `--evidence-dir` (default: `/tmp/velo-verify`): `idle.png`, `recording.png`, `paused.png`, `finished.png`, `route_sheet.png`, and `ui_dump_*.xml`.
- Screenshots use binary `adb exec-out screencap -p` via Python `subprocess.run` to avoid subshell stdout stalls.
- Always inspect both action transitions (`START RIDE` -> `PAUSE` -> `Finish` -> `New Ride`) and resulting screen state.

## Cleanup

Stop the app instance started for verification while preserving every captured screenshot and XML dump in `--evidence-dir`:

```sh
python3 .agents/skills/verify/scripts/verify_velo.py --cleanup --evidence-dir /tmp/velo-verify
```

Never kill processes globally by name. Only force-stop `com.velo.app` or terminate an emulator PID tracked in `<evidence-dir>/emulator.pid`.

## Helpers

- [scripts/verify_velo.py](scripts/verify_velo.py): executable Python CLI supporting `--doctor`, `--launch`, `--drive`, `--screencap`, and `--cleanup`.
