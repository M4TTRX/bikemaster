---
name: pr-visual-diff
description: Workflow skill for capturing Before and After Android emulator videos and animated GIFs for UI, animation, or visual fixes/features, verifying frames visually, publishing media to the orphan pr-media branch, and embedding a side-by-side comparison table in the GitHub PR description and final user report.
---

# PR Visual Diff — Before & After Video/GIF Workflow

Use this workflow whenever fixing or changing visual behavior, UI layout, animations, or screen transitions in `:app`.

> **Core Rule**: Never commit `.gif`, `.mp4`, or `.png` media files onto feature branches or `main`. Publish PR media to the dedicated orphan `pr-media` branch via `scripts/publish_pr_media.sh`.

---

## Quick Tool Paths

- **Recorder**: `.agents/skills/pr-visual-diff/scripts/record_emulator_demo.py`
- **Publisher**: `.agents/skills/pr-visual-diff/scripts/publish_pr_media.sh`

---

## Step-by-Step Workflow

> **Resource Isolation on Headless Software-Emulated VMs**: Never run Gradle builds concurrently with a software-emulated (`-accel off`) Android emulator on constrained VMs — Gradle CPU/RAM spikes can starve `system_server` and trigger boot Watchdog restarts. Always build both `app-before.apk` and `app-after.apk` first, copy them to `/tmp/velo-visual-diff/`, and run `./gradlew --stop` before booting the emulator once to record both clips back-to-back.

### 1. Build & Save the BEFORE APK (Unfixed Baseline)
Before making code edits (or by checking out the base commit temporarily):
```bash
./gradlew :app:assembleDebug
mkdir -p /tmp/velo-visual-diff
cp app/build/outputs/apk/debug/app-debug.apk /tmp/velo-visual-diff/app-before.apk
```

### 2. Implement Fix, Verify CI Checks, Save AFTER APK & Stop Gradle Daemon
Make your code changes and tests, verify all static analysis and unit tests pass, save the AFTER APK, then free RAM/CPU by stopping the Gradle daemon before launching the emulator:
```bash
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk /tmp/velo-visual-diff/app-after.apk
./gradlew --stop
```

### 3. Boot the Headless Emulator Alone & Restore Animation Scales
Start `test_api35` if no device is attached:
```bash
ANDROID_I_WANT_MY_TCG=yes /opt/android-sdk/emulator/emulator \
  -avd test_api35 -no-window -no-audio -no-boot-anim \
  -gpu swiftshader_indirect -accel off -cores 2 -memory 2048 -no-snapshot-save \
  -prop ro.hw_timeout_multiplier=10
```
(Fallback to `-gpu guest` if SwiftShader fails to boot.)

On software-emulated (`-accel off`) builds, set `ro.hw_timeout_multiplier=10` early via `adb root` to prevent `system_server` Watchdog restarts, wait for `sys.boot_completed=1`, then **always re-enable HWUI drawing and animation scales** (`aosp_atd` disables both `debug.hwui.drawing_enabled=0` and animations `0.0` by default!), wake the screen, and pre-grant permissions:
```bash
adb root && adb wait-for-device
adb shell setprop ro.hw_timeout_multiplier 10
# Poll until sys.boot_completed == 1, then:
adb shell setprop debug.hwui.drawing_enabled 1
adb shell settings put global window_animation_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell settings put global animator_duration_scale 1.0
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell svc power stayon true

for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS BLUETOOTH_SCAN BLUETOOTH_CONNECT; do
  adb shell pm grant com.velo.app android.permission.$p 2>/dev/null || true
done
```

### 4. Capture BEFORE Video & GIF
Install `/tmp/velo-visual-diff/app-before.apk` (`adb install -r /tmp/velo-visual-diff/app-before.apk`), launch `com.velo.app/.MainActivity`, poll `dumpsys window | grep mCurrentFocus` until `com.velo.app.MainActivity` is focused, navigate deterministically using `adb emu screenrecord screenshot <png>` + `adb shell input tap/swipe` (avoid `y >= 2300` bottom gesture insets and avoid `uiautomator dump` under active MapLibre animations) to reach the target state, and record:
```bash
python3 .agents/skills/pr-visual-diff/scripts/record_emulator_demo.py \
  --output-dir /tmp/velo-visual-diff \
  --name before \
  --duration 8
```
The recorder prioritizes host-side `adb emu screenrecord` (WebM decoded via PyAV -> MP4 + optimized GIF <= 4 MB), falling back to guest `adb shell screenrecord` or bounded `screencap` bursts on physical devices. It outputs:
- `/tmp/velo-visual-diff/before.mp4`
- `/tmp/velo-visual-diff/before.gif` (optimized <= 4 MB for GitHub)
- `/tmp/velo-visual-diff/before_frames/frame_01..06.png`

Inspect the exported PNGs in `before_frames/` using `view_file` to verify the bug/baseline behavior is clearly visible. Then force-stop the app (`adb shell am force-stop com.velo.app`) so the AFTER capture starts from the identical clean state.

### 5. Capture AFTER Video & GIF (Identical Scenario)
Install `/tmp/velo-visual-diff/app-after.apk` (`adb install -r /tmp/velo-visual-diff/app-after.apk`), reproduce the **exact same UI navigation steps**, and record:
```bash
python3 .agents/skills/pr-visual-diff/scripts/record_emulator_demo.py \
  --output-dir /tmp/velo-visual-diff \
  --name after \
  --duration 8
```
Inspect the exported PNGs in `after_frames/` using `view_file` to confirm the fix visually, then stop the emulator cleanly (`pkill -f '[q]emu-system' || true`).

### 6. Publish Media to the Orphan `pr-media` Branch
Publish the GIFs (and MP4s if <= 3 MB each) to `pr-media` without touching the feature branch:
```bash
bash .agents/skills/pr-visual-diff/scripts/publish_pr_media.sh \
  "<branch-or-ticket-slug>" \
  /tmp/velo-visual-diff/before.gif \
  /tmp/velo-visual-diff/after.gif
```
The script prints raw GitHub URLs (`https://github.com/<owner>/<repo>/blob/pr-media/<slug>/before.gif?raw=true`) and a ready-to-paste Markdown table.

### 7. Embed Side-by-Side Comparison Table in the PR Description
In `gh pr create --body ...` (or `gh pr edit`), include a **Visual Comparison** section:
```markdown
## Visual Comparison

| Before | After |
| :---: | :---: |
| <img src="https://github.com/<owner>/<repo>/blob/pr-media/<slug>/before.gif?raw=true" width="300" alt="Before"> | <img src="https://github.com/<owner>/<repo>/blob/pr-media/<slug>/after.gif?raw=true" width="300" alt="After"> |
```
If `.mp4` videos were also published, link them cleanly beneath the table (`[Before MP4](...)` | `[After MP4](...)`).

### 8. Attach Before & After Media in User Report
Copy `before.gif`, `after.gif`, `before.mp4`, and `after.mp4` into the conversation's artifact directory and present a side-by-side comparison markdown artifact (`UserFacing: true`) so the user can directly view both animations and download/play the videos.
