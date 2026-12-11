<div align="center">

# Cyphora

**Offline-First Android Malware Inspector, Privacy Auditor & Storage Cleaner**

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![MinSDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0)-0E7C55?style=for-the-badge)](https://developer.android.com/tools/releases/platforms)
[![TargetSDK](https://img.shields.io/badge/Target%20SDK-35%20(Android%2015)-0F766E?style=for-the-badge)](https://developer.android.com/tools/releases/platforms)
[![Privacy](https://img.shields.io/badge/Data%20Privacy-Zero%20Remote%20Servers-15803D?style=for-the-badge)](#-local-only-architecture--privacy)
[![Crypto](https://img.shields.io/badge/Threat%20Bundle-ECDSA%20P--256%20Verified-1D4ED8?style=for-the-badge)](#-multi-layered-offline-threat-engine)
[![Tests](https://img.shields.io/badge/Unit%20Tests-42%20Passing-2563EB?style=for-the-badge)](#-verification--testing)
[![Lint](https://img.shields.io/badge/Android%20Lint-0%20Errors-16A34A?style=for-the-badge)](#-verification--testing)

<p>
  <strong>Cyphora</strong> (package <code>com.shieldguard.app</code>) is a local, offline-first Android security suite and storage organizer built with Kotlin and Jetpack Compose in a matte <strong>Dark Obsidian Vault</strong> design system. It evaluates installed packages and standalone <code>.apk</code> archives using SHA-256 hash matching, local YARA-style DEX/Manifest inspection, certificate and permission heuristics, and an explainable on-device ML risk classifier backed by an ECDSA-signed offline intelligence bundle—paired with a MIUI/HyperOS-resilient one-click Accessibility Cache Assistant, Android Quick Clear fallback, and junk/duplicate/messenger cleanup with zero <code>INTERNET</code> permissions.
</p>

[Download Release APK (`Cyphora.apk`)](./Cyphora.apk) · [Multi-Layer Engine](#-multi-layered-offline-threat-engine) · [Storage Hub](#-storage--optimizer-hub) · [Architecture](#-architecture) · [Build & Verification](#-build--run)

</div>

---

## 🛠️ Skills & Tech Stack

### Languages, UI & Architecture

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202025.12.01-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Material 3](https://img.shields.io/badge/Material%203-Dark%20Obsidian%20Vault-10D394?style=for-the-badge&logo=materialdesign&logoColor=white)
![MVVM UDF](https://img.shields.io/badge/Architecture-MVVM%20%2B%20UDF-0EA5E9?style=for-the-badge)
![Navigation Compose](https://img.shields.io/badge/Navigation%20Compose-2.9.6-1D4ED8?style=for-the-badge)

### Security, IPC, Persistence & Concurrency

![Hilt](https://img.shields.io/badge/Dagger%20Hilt-2.59.2%20(KSP)-F59E0B?style=for-the-badge)
![Room](https://img.shields.io/badge/Room%20DB-2.7.2-10B981?style=for-the-badge&logo=sqlite&logoColor=white)
![DataStore](https://img.shields.io/badge/DataStore-1.1.7-059669?style=for-the-badge)
![WorkManager](https://img.shields.io/badge/WorkManager-2.10.5%20%2B%20Hilt--Work-0284C7?style=for-the-badge)
![Zero Internet](https://img.shields.io/badge/Network%20Access-Zero%20Permissions-0F766E?style=for-the-badge)
![ECDSA](https://img.shields.io/badge/SHA256withECDSA-P--256%20Verified-0E7C55?style=for-the-badge)
![Kotlinx Serialization](https://img.shields.io/badge/kotlinx.serialization-1.9.0-EC4899?style=for-the-badge)

### Build Tooling & Testing

![AGP](https://img.shields.io/badge/Android%20Gradle%20Plugin-9.0.1-3DDC84?style=for-the-badge&logo=gradle&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.1.0%20Version%20Catalog-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![R8](https://img.shields.io/badge/R8%20%26%20ProGuard-Minify%20%2B%20Shrink-DC2626?style=for-the-badge)
![JUnit4](https://img.shields.io/badge/JUnit-4.13.2-22C55E?style=for-the-badge)
![Robolectric](https://img.shields.io/badge/Robolectric-4.16.1%20(SDK%2035)-6366F1?style=for-the-badge)

---

## 🛡️ Multi-Layered Offline Threat Engine

All scanning layers execute locally in memory-bounded IO parallelism (`Semaphore(2)` hashing + serialized streaming YARA scanning) against an offline intelligence bundle (`assets/threat_bundle.json`) verified with **`SHA256withECDSA` (secp256r1 / P-256)** and protected by monotonic anti-rollback versioning:

1. **SHA-256 Signature Matching (`HashCalculator`, `ThreatSignatureIndex`)**: Streams base and split APKs in 8 KB buffers to compute lowercase SHA-256 digests (`O(1)` lookup against curated malware signatures + EICAR verification hash).
2. **YARA-Style APK/DEX/Manifest Engine (`YaraRuleEngine`)**: Pure-Kotlin ZIP inspector streaming `AndroidManifest.xml` (UTF-8 & UTF-16LE string pool matching), `classes*.dex`, `assets/`, `res/raw/`, and native `.so` names using `TEXT`, wildcard `HEX` (`??`), and `REGEX` patterns under `ALL` / `ANY` / `AT_LEAST` conditions.
3. **Behavioral, Listener & Signing-Certificate Heuristics (`AppThreatEvaluator`, `SigningCertificateInspector`, `NotificationListenerDetector`)**:
   - **Notification Listeners**: Checks `NotificationManagerCompat.getEnabledListenerPackages` and `BIND_NOTIFICATION_LISTENER_SERVICE` to flag apps able to read incoming 2FA/OTP notifications.
   - **Debug Signing Keys**: Uses `GET_SIGNING_CERTIFICATES` (API 28+) and `GET_SIGNATURES` fallback to compute signer SHA-256 digests and flag `CN=Android Debug` / `test-keys` builds.
   - **Risky Permission Combos, Device Admins, Hidden Launchers, Sideloading**: Cross-checks `AccessibilityManager`, `AppOpsManager` overlay status, `DevicePolicyManager.activeAdmins`, `PackageInstaller` origin, and hidden launcher components.
4. **Explainable On-Device ML Classifier (`MalwareMlClassifier`)**: Evaluates a 15-feature normalized vector across permissions, DEX/asset signals, YARA matches, certificates, and install origin using calibrated logistic weights shipped inside the signed bundle, emitting a deterministic probability (`0–100%`) and human-readable log-odds feature attributions.
5. **Pre-Install APK Inspector (`ACTION_VIEW` + File Picker)**: Inspect `.apk` archives before installing via system file picker or by opening any `.apk` directly with Cyphora.
6. **Dormant / Unused App Detector (`UnusedAppsProvider`)**: Queries `UsageStatsManager` (reusing Usage Access) to surface user apps inactive for 30, 60, or 90+ days with APK size and quick uninstall shortcuts.
7. **Offline Signed Bundle Updates**: Import newer ECDSA-signed `.json` threat bundles from device storage in **Settings**; tampered or downgraded bundles are rejected cleanly.

---

## 🧹 Storage & Optimizer Hub

- **Storage Breakdown Donut Chart (`StorageAnalyzer`, `StorageBreakdownDonutCard`)**: Combines `StorageStatsManager` (`StatFs` fallback) and per-app `UsageStats` to visualize Free, Apps & Data, App Caches, Reclaimable Junk, and Media/Other capacity.
- **One-Tap Cache Assistant (`CacheCleanerAccessibilityService`, `CacheCleanerCoordinator`) + Android Quick Clear**:
  - Uses `StorageStatsManager` (with Usage Access disclosure) to measure total and per-app cache footprints with per-app selection checkboxes.
  - Runs user-consented automated `Clear cache` clicks across AOSP, Samsung OneUI, ColorOS, and **Xiaomi MIUI/HyperOS** (`com.miui.securitycenter` two-step chooser sheets & multi-window popup layers) with direct-clear state checks, strict danger-label exclusion (never touches `Clear data` or `Clear all data`), computing grace periods, and per-app watchdogs so cleanups never stall.
  - Also includes **Android 11+ Quick Clear** (`StorageManager.ACTION_CLEAR_APP_CACHE`) and direct per-app System App Info links.
- **Junk Cleaner (`JunkScanner`, `JunkCategorizer`)**: Obsolete APKs, `.tmp`/`.log`/`.bak` artifacts, `.thumbnails`, and bottom-up empty folders.
- **Duplicate File Finder (`DuplicateFileScanner`)**: Three-stage pipeline (file size grouping → 16 KB head+tail partial hash → full SHA-256 verification) preserving the oldest copy cleanly.
- **Large File Explorer (`LargeFileScanner`)**: Surfaces files `>= 25 MB` filterable by Video, APKs & Archives, Documents, and Audio.
- **Messenger Media Cleaner (`MessengerMediaScanner`)**: Organizes accessible WhatsApp, WhatsApp Business, and Telegram folders (`.Statuses`, Sent copies, Voice Notes, Media, Documents).
- **Strict Safe Deletion (`SafeFileDeleter`)**: Every delete operation validates canonical paths inside `/storage/emulated/0`, blocks symlinks and restricted system trees, deletes only scanned paths allowed by the active session, removes empty folders bottom-up, and refreshes `MediaStore`.

---

## 🏗️ Architecture & UI

Cyphora uses a four-tab **Dark Obsidian Vault** layout (**Overview**, **Security**, **Storage**, **Settings**) with a 2x2 Quick Actions grid, segmented storage breakdown meter, matte obsidian charcoal surfaces, Emerald & Cyan accents, tabular numerals (`tnum`), adaptive tablet `NavigationRail`, and a faceted monolithic Vault-Shield adaptive icon:

```text
com.shieldguard.app
├── domain/        # Models, repository contracts, HealthScore + Scan + Optimizer use cases
├── data/          # Room (Whitelist, ScanHistory), DataStore prefs, ECDSA verifier, YARA/ML/Storage scanners
├── di/            # Hilt modules (@IoDispatcher/@DefaultDispatcher, Room, WorkManager)
├── worker/        # CacheCleanerCoordinator, CacheCleanerAccessibilityService, ProtectionService, Workers
└── ui/            # Dark Obsidian Vault Material 3 theme, HealthGauge, StorageDonutChart, Navigation & Screens
```

---

## 🔒 Local-Only Architecture & Privacy

Cyphora sends **zero telemetry, declares zero `INTERNET` or `ACCESS_WIFI_STATE` permissions, and connects to zero external servers**. (AndroidX WorkManager transitively merges read-only `ACCESS_NETWORK_STATE` for job scheduling metadata; with no `INTERNET` permission, Android's sandbox physically blocks network sockets.) Every signature check, YARA scan, ML score, and storage cleanup runs 100% locally on your device.

---

## 🚀 Build & Run

```bash
# Install R8-minified release build directly from project root
adb install -r Cyphora.apk

# Build signed & R8-shrunk release APK (copies output to ./Cyphora.apk)
./gradlew assembleRelease

# Run all 42 unit tests across 13 suites
./gradlew testDebugUnitTest

# Run Android Lint checks (0 errors)
./gradlew lintDebug

# Build debug APK
./gradlew assembleDebug
```

---

## 🧪 Verification & Testing

- **`./gradlew testDebugUnitTest`**: **42 / 42 unit tests passed (0 failed, 0 skipped)** across 13 test suites:
  - `CacheCleanerCoordinatorTest` (4) — Clear Cache matching, Storage entry heuristics, MIUI two-step `Clear data` trigger guards, and confirmation-label safety
  - `AppCacheViewModelTest` (3) — usage/storage access state, per-app cache selection toggling, `ACTION_CLEAR_APP_CACHE` reclaimed-byte accounting, cancel & banner state
  - `SignedThreatBundleVerifierTest` (3) — valid ECDSA P-256 bundled signature verification, payload tamper rejection, monotonic anti-rollback enforcement
  - `YaraRuleEngineTest` (3) — hex wildcard ELF detection, UTF-16LE AXML manifest strings, `ALL` regex+text DEX/ZIP rule matching, and `256 KB` streaming chunk-boundary overlap verification
  - `MalwareMlClassifierTest` (2) — low false-positive rate on Play Store apps, CRITICAL scoring & attribution ordering on trojan feature vectors
  - `AppThreatEvaluatorTest` (7) — SHA-256 signatures, Accessibility+Overlay/SMS combos, Notification Listeners, Debug certs, multi-hit YARA merging & ML propagation, Device Admin, Hidden Icon, exclusions
  - `DuplicateAndStorageScannersTest` (3) — size + quick-partial + full-SHA-256 duplicate deduplication, large file filtering, WhatsApp/Telegram category classification
  - `CalculateHealthScoreUseCaseTest` (5), `HashCalculatorTest` (4), `SafeFileDeleterTest` (3), `AppDatabaseDaoTest` (2), `JunkCategorizerTest` (2), `ThreatSignatureMatcherTest` (1)
- **`./gradlew lintDebug`**: **0 errors**.
- **`./gradlew assembleDebug`** & **`./gradlew assembleRelease`**: **BUILD SUCCESSFUL** with `R8` minification + resource shrinking, signed with v2 release certificate (`Cyphora Vault`), and exported to `./Cyphora.apk` (~`1.85 MB`).

---

## ⚠️ Platform Limitations & Disclosures

- **Seed Threat Bundle**: `app/src/main/assets/threat_bundle.json` provides a signed offline seed database, YARA rules, and local ML model (including standard EICAR test signatures). Users can import newer signed `.json` bundles manually from local storage; no cloud lookups are performed.
- **Third-Party App Caches**: Unprivileged Android apps cannot directly unlink private caches of other apps. Cyphora automates user-consented `Clear cache` taps through `CacheCleanerAccessibilityService` alongside Android 11+ `StorageManager.ACTION_CLEAR_APP_CACHE` and App Info links.
- **Google Play Protect & Sideloading**: Because `Cyphora.apk` declares `BIND_ACCESSIBILITY_SERVICE` for automated per-app cache clearing, Android's **Google Play Protect Enhanced Fraud Protection** may block sideloading it from mobile browsers or file managers (`"App blocked to protect your device"`). Install via `adb install -r Cyphora.apk` or temporarily pause Play Protect scanning during local installation.
- **Device Administrators & Notification Listeners**: Android requires user confirmation in system settings (`ACTION_SECURITY_SETTINGS` / `ACTION_NOTIFICATION_LISTENER_SETTINGS`) to revoke elevated privileges held by other packages.
- **Play Console Declarations**: `QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`, and `BIND_ACCESSIBILITY_SERVICE` require Google Play permitted-use declarations for antivirus, file-management, and user-assisted automation apps.
