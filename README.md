# Cyphora

**Cyphora** (`com.shieldguard.app`) is an offline-first Android security scanner, permission auditor, and storage junk cleaner built with Kotlin, Jetpack Compose (Material 3), Hilt, Room, DataStore, and WorkManager.

## Build & Run

1. Ensure the Android SDK (API 35 platform & build tools) and JDK 17+ are configured in `local.properties` (`sdk.dir=...`).
2. Build the debug APK (also exports `Cyphora.apk` to the project root):
   ```bash
   ./gradlew assembleDebug
   ```
3. Run unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. Run Android Lint:
   ```bash
   ./gradlew lintDebug
   ```
5. Install on a connected device/emulator:
   ```bash
   adb install -r Cyphora.apk
   ```

## Signature Database Notice

- `app/src/main/assets/threats.json` ships a **seed signature list** (not a full commercial antivirus signature database) and is designed to be replaced or extended cleanly.
- Included test entry: standard EICAR SHA-256 (`275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f`, `EICAR.Test.Signature`).
- Cyphora declares **no `INTERNET` permission**; all hashing, heuristics, and storage scans operate 100% locally.

## Android Platform Limitations

- **App caches**: Third-party apps cannot clear other apps' private caches directly on modern Android; the App Cache Inspector opens each app's system App Info page.
- **Device Administrators**: Cyphora cannot programmatically remove another app's active Device Admin status; findings open system security settings (`ACTION_SECURITY_SETTINGS`).
- **Play Store Policy Declarations**: Distributing an app with `QUERY_ALL_PACKAGES` and `MANAGE_EXTERNAL_STORAGE` on Google Play requires explicit permitted-use declarations (Device Security / App Inventory & File Management).
- **Real-Time Protection**: `ACTION_PACKAGE_ADDED` is dynamically registered inside `ProtectionService` (`foregroundServiceType="specialUse"`), because manifest-declared implicit broadcasts for package additions are restricted on Android 8.0+.
