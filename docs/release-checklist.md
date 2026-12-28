# Android Release Checklist (Google Play)

This runbook tracks the technical status already prepared in the repository and the human-only steps required to publish both `:app` (phone, `versionCode = 1`) and `:wear` (Wear OS, `versionCode = 1000001`).

Both modules share `applicationId = "com.velo.app"` (required for Wearable Data Layer routing and unified Play Store multi-form-factor delivery) and **must** be signed with the exact same upload key.

---

## 1. Already Done by the Repo / Agent

- R8 minification and resource shrinking enabled for `:app` and `:wear` release builds.
- `:app` targets `compileSdk = 36` / `targetSdk = 36` (Android 16; required by Google Play for phone apps since August 31, 2026).
- `:wear` targets `compileSdk = 35` / `targetSdk = 35` (Android 15; meets Wear OS Play requirement).
- MapLibre upgraded to `11.13.5` and `useLegacyPackaging = false` configured so native libraries remain uncompressed and 16 KB page-aligned.
- Native symbol table packaging enabled (`ndk.debugSymbolLevel = "SYMBOL_TABLE"`).
- Opt-in release signing wired in both `app/build.gradle.kts` and `wear/build.gradle.kts` via `release-signing.properties` (gitignored) or env vars (`VELO_KEYSTORE_PATH`, `VELO_KEYSTORE_PASSWORD`, `VELO_KEY_ALIAS`, `VELO_KEY_PASSWORD`).
- Health Connect privacy/permission rationale dialog added and wired to `ACTION_SHOW_PERMISSIONS_RATIONALE` and `VIEW_PERMISSION_USAGE` (duplicate intent-filter removed from `MainActivity`).
- Backup exclusions verified on `:app` (`velo_paired_devices.preferences_pb` excluded) and backup disabled on `:wear`.
- Updated BikeMaster Yuzu Electric launcher icons synced to both `:app` and `:wear`.
- `PRIVACY.md` and `CHANGELOG.md` created.

---

## 2. Human-Only Steps

### A. Generate & Store the Upload Keystore (Once)
Never commit the `.jks` file or passwords. Store a backup in a password manager.

```bash
keytool -genkeypair -v \
  -keystore bikemaster-upload.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias bikemaster-upload
```

Copy `release-signing.properties.example` to `release-signing.properties` (already gitignored) and fill in the path and passwords, then build signed bundles:

```bash
ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:bundleRelease :wear:bundleRelease
```

Signed outputs:
- `app/build/outputs/bundle/release/app-release.aab`
- `wear/build/outputs/bundle/release/wear-release.aab`

Also archive `app/build/outputs/mapping/release/mapping.txt` and `wear/build/outputs/mapping/release/mapping.txt` for each release (Play Console also accepts uploading them per release for de-obfuscated crashes).

### B. Verify on Real Hardware (Phone + Wear OS Watch)
Because R8 obfuscation, BLE hardware, GPS, foreground services, and Health Connect cannot be fully proven in unit tests or emulators, install the signed release APK/bundle (via Internal Testing or `bundletool`) on real devices and test:
1. Cold start and onboarding permissions (Location, Notifications, Bluetooth).
2. Real BLE sensor discovery, pairing, live telemetry, and reconnect after app kill.
3. Active GPS ride recording with screen locked (verify foreground notification persists).
4. Wear OS companion wake-up, optical HR streaming to phone, pause/resume/stop sync.
5. GPX import, Komoot URL import, MapLibre map rendering (verifies R8 rules + MapLibre 11.13.5).
6. Health Connect authorization, privacy policy link inside Health Connect settings, and ride upload.
7. Export/share GPX and TCX files from Past Rides.
8. Verify no `MockRideSimulator` toggle appears on a physical phone (gated by `isEmulator`).

### C. Host the Privacy Policy
- Host `PRIVACY.md` at a permanent public **HTTPS** URL (e.g., GitHub Pages or your website) and replace the placeholder contact note with your real support email.
- Paste that HTTPS URL into Google Play Console (`App content → Privacy policy`) and the Health Connect declaration.

### D. Google Play Console Setup
1. Create or access your Google Play Developer account (\$25 one-time fee, identity verification required).
2. Create the app using package name `com.velo.app`, default language, app name (`BikeMaster` — decide if repo/docs should also switch from `Velo` to `BikeMaster`).
3. Enable **Play App Signing** (recommended default).
4. Enable **Wear OS** form factor under `Setup → Advanced settings → Form factors → Add form factor → Wear OS` (required to upload `wear-release.aab` alongside `app-release.aab`).
5. Upload **store listing assets**:
   - Phone: Hi-res icon (`512×512` PNG), feature graphic (`1024×500` PNG/JPEG), 2–8 phone screenshots (`16:9` or `9:16`), short description (≤80 chars), full description (≤4000 chars), contact email.
   - Wear OS: 1–8 square/round watch screenshots (`384×384`+ PNG/JPEG, matching Wear OS Play requirements).
6. Complete **App Content** declarations:
   - **Data Safety:** Declare *Location (precise)*, *Health & Fitness (heart rate, exercise/fitness)* as **optional/ephemeral or processed on-device** with **no data shared with third parties**; note that map tile coordinates are sent to OpenFreeMap when viewing maps. No account creation required.
   - **Foreground Service Permissions:** Declare `location` (active GPS cycling tracking initiated by user) and `connectedDevice` (maintaining BLE sensor connections during rides), and record the required short demo video showing the user starting a ride, seeing the persistent notification, and stopping the ride.
   - **Health Connect Declaration:** Justify write-only permissions (`WRITE_EXERCISE`, `WRITE_EXERCISE_ROUTE`, `WRITE_SPEED`, `WRITE_DISTANCE`, `WRITE_ELEVATION_GAINED`, `WRITE_CYCLING_PEDALING_CADENCE`, `WRITE_HEART_RATE`, `WRITE_POWER`) as user-triggered cycling workout logging.
   - **Content Rating (IARC), Target Audience, Ads (`No`), Government Apps (`No`), Financial Features (`No`), News (`No`).**
7. **Testing track & rollout:**
   - Upload `app-release.aab` and `wear-release.aab` to **Internal testing** first.
   - If using a **personal** Play Developer account created after November 2023, Google requires a **Closed testing** track with at least **12 opted-in testers continuously for 14 days** before applying for Production access.
   - Submit Wear OS review alongside or after the phone app (Wear OS undergoes an extra Wear OS app quality review checking round-screen clipping, font legibility, and standalone behavior).

### E. Decide Open Product Questions Before Publishing
- **App naming:** Decide whether to keep `BikeMaster` everywhere (currently launcher name + `wear` strings) or update docs/Health Connect notes (`"Tracked with Velo Cycling Computer"` in `HealthConnectManager.kt` and `"Velo"` in `README.md`/`PRIVACY.md`).
- **Commit / branch cleanup:** Commit or review the current uncommitted changes on `design/yuzu-electric-identity`, merge to `main`, and tag `v1.0.0`.
- **Versioning for subsequent uploads:** Bump `versionCode` and `versionName` in `gradle/libs.versions.toml` before each new Play Console upload (`:wear` automatically increments to `1_000_000 + versionCode`).
