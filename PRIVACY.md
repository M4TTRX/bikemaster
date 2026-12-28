# Privacy Policy — BikeMaster (Velo)

**Effective date:** December 19, 2026  
**Package ID:** `com.velo.app` (Android handheld & Wear OS companion)

BikeMaster is designed to process your cycling telemetry on your own devices. We do not operate user accounts, do not display ads, do not embed analytics or crash-tracking SDKs, and do not sell or share your personal data with third parties.

## Data Processed On-Device

- **Location & Elevation (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`):** Used only while you actively record a ride (including via a visible foreground service notification) to calculate speed, distance, elevation gain, route progress, and saved GPX tracks. No background location permission is requested.
- **Bluetooth LE Sensors (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`):** Used to discover, pair, and read Cycling Speed/Cadence (`0x1816`), Heart Rate (`0x180D`), and Cycling Power (`0x1818`) sensors. Paired device identifiers are stored locally in a dedicated DataStore excluded from cloud backup and device transfer.
- **Wear OS Heart Rate (`BODY_SENSORS`, `health.READ_HEART_RATE`):** On the Wear OS companion app, optical heart rate is streamed directly to your paired phone over Google Play Services Wearable Data Layer API during rides. The watch app does not access the internet or store ride history.
- **Saved Rides & Routes:** Completed rides, GPX exports, imported routes, and app preferences are stored locally in app-private storage on your phone.

## Optional Third-Party & Network Interactions

- **OpenFreeMap Vector Tiles (`tiles.openfreemap.org`):** When viewing the map, your device requests vector map tiles and fonts for the visible map area. Those requests transmit standard network metadata (IP address and requested tile coordinates) to OpenFreeMap under its privacy terms.
- **Komoot Route Import (`api.komoot.de`):** Only when you explicitly share or enter a Komoot tour link does the app request that tour's route geometry from Komoot's API.
- **Health Connect (optional):** Only after you explicitly enable Health Connect sync and grant permissions does BikeMaster write workout data (`ExerciseSession`, `ExerciseRoute`, `Speed`, `Distance`, `ElevationGained`, `CyclingPedalingCadence`, `HeartRate`, and `Power`) into Android's on-device Health Connect store. BikeMaster does not read other apps' Health Connect records.
- **Manual Sharing / Strava Upload:** When you export a ride as GPX/TCX or tap Strava upload, the app hands off the file via Android's share sheet or opens `https://www.strava.com/upload/select` in your browser. Nothing is uploaded automatically.

## Backups & Data Deletion

- **App preferences** (units, theme, tile layout) may be included in Android Backup and device transfer if enabled on your device.
- **Paired BLE device addresses** are explicitly excluded from Android Backup and device transfer (`backup_rules.xml` and `data_extraction_rules.xml`).
- **Wear OS companion** disables Android Backup (`android:allowBackup="false"`).
- **Deleting your data:** You can delete individual saved rides and routes inside the app, revoke Health Connect permissions in Android Settings, or uninstall the app to remove all locally stored data.

## Children's Privacy

BikeMaster is not directed at children under 13 and does not knowingly collect personal information from children.

## Contact

For privacy questions or requests, contact the maintainer via the repository or the support email listed on the Google Play Store listing.
