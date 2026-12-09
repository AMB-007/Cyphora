<div align="center">

# 🛡️ Cyphora

**Offline-First Android Antivirus, Permission Auditor & Storage Junk Cleaner**

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![MinSDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0)-006B5E?style=for-the-badge)](https://developer.android.com/tools/releases/platforms)
[![TargetSDK](https://img.shields.io/badge/Target%20SDK-35%20(Android%2015)-0F766E?style=for-the-badge)](https://developer.android.com/tools/releases/platforms)
[![Privacy](https://img.shields.io/badge/Network-100%25%20Offline%20(No%20INTERNET)-15803D?style=for-the-badge&logo=shield&logoColor=white)](#-zero-network-privacy)
[![Tests](https://img.shields.io/badge/Unit%20Tests-25%20Passing-2563EB?style=for-the-badge&logo=junit5&logoColor=white)](#-verification--testing)
[![Lint](https://img.shields.io/badge/Android%20Lint-0%20Errors-16A34A?style=for-the-badge&logo=checkmarx&logoColor=white)](#-verification--testing)

<p>
  <strong>Cyphora</strong> (package <code>com.shieldguard.app</code>) is a complete, production-oriented Android security and device hygiene application built in Kotlin and Jetpack Compose. It inspects installed applications, flags dangerous permission combinations and untrusted install sources, audits app privileges, monitors newly installed packages in real time, and safely cleans redundant storage artifacts — all locally on-device with <strong>zero network permissions</strong>.
</p>

[Download / Install APK (`Cyphora.apk`)](./Cyphora.apk) · [Architecture](#-architecture) · [Security Rules](#-malware--spyware-detection) · [Build & Run](#-build--run)

</div>

---

## 🔍 What Is Cyphora?

Modern Android devices accumulate sideloaded APKs, hidden background utilities requesting sensitive permissions, leftover `.apk` installers, `.tmp`/`.log`/`.bak` debris, and bloated thumbnail caches. **Cyphora** brings security auditing and safe storage cleanup into one unified Material 3 interface:

- **4-Hub Segmented Architecture**: Organized into **Shield** (Horizontal Hero Status & Spotlight Action Deck), **Security** (`Threat Scan` | `Permissions` | `Trusted`), **Optimizer** (`App Caches` | `Junk Files`), and **Control** (`Protection` | `History`) with a floating pill bottom bar.
- **On-Device Malware & Heuristic Scanner**: Computes streaming SHA-256 digests over base and split APKs (`Semaphore(4)` bounded parallelism) and evaluates sideloading, hidden launcher icons, active Device Admins, and dangerous Accessibility + Overlay + SMS permission combinations.
- **Safe Storage & Junk Cleaner**: Walks `/storage/emulated/0` iteratively (never following symlinks, skipping `/Android/data` and `/Android/obb`), categorizes reclaimable junk across 4 categories, and enforces strict canonical-path safety checks + MediaStore fallback deletion across user-accessible directories including `/Android/media`.
- **One-Click App Cache Cleaner**: Queries `StorageStatsManager` via Usage Access to rank apps by cache size and provides **One-Click Bulk Cache Clearing** via Cyphora's opt-in `CacheCleanerAccessibilityService` (plus `ACTION_CLEAR_APP_CACHE` system shortcut when available and single-tap App Info links).
- **Permission Auditor**: Ranks non-system apps by granted sensitive permissions (Camera, Mic, Location, SMS, Contacts, Call Log, Overlay, Accessibility) with filter chips persisted across process death.
- **Real-Time & Scheduled Protection**: Hosts a `specialUse` foreground service dynamically listening to `ACTION_PACKAGE_ADDED` and runs battery-aware periodic background scans via WorkManager.

---

## 🛠️ Skills & Tech Stack

### Languages, UI & Architecture

![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202025.12.01-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Material 3](https://img.shields.io/badge/Material%203-Dynamic%20Color-006B5E?style=for-the-badge&logo=materialdesign&logoColor=white)
![MVVM UDF](https://img.shields.io/badge/Architecture-MVVM%20%2B%20UDF-0EA5E9?style=for-the-badge)
![Navigation Compose](https://img.shields.io/badge/Navigation%20Compose-2.9.6-1D4ED8?style=for-the-badge)

### Dependency Injection, Persistence & Concurrency

![Hilt](https://img.shields.io/badge/Dagger%20Hilt-2.59.2%20(KSP)-F59E0B?style=for-the-badge)
![KSP](https://img.shields.io/badge/KSP-2.3.15-D97706?style=for-the-badge)
![Room](https://img.shields.io/badge/Room%20DB-2.7.2-10B981?style=for-the-badge&logo=sqlite&logoColor=white)
![DataStore](https://img.shields.io/badge/DataStore-1.1.7-059669?style=for-the-badge)
![WorkManager](https://img.shields.io/badge/WorkManager-2.10.5%20%2B%20Hilt--Work-0284C7?style=for-the-badge)
![Coroutines](https://img.shields.io/badge/Coroutines%20%26%20Flow-1.10.2-7C3AED?style=for-the-badge)
![Kotlinx Serialization](https://img.shields.io/badge/kotlinx.serialization-1.9.0-EC4899?style=for-the-badge)

### Build Tooling, Security & Testing

![AGP](https://img.shields.io/badge/Android%20Gradle%20Plugin-9.0.1-3DDC84?style=for-the-badge&logo=gradle&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.1.0%20Version%20Catalog-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![R8](https://img.shields.io/badge/R8%20%26%20ProGuard-Minify%20%2B%20Shrink-DC2626?style=for-the-badge)
![JUnit4](https://img.shields.io/badge/JUnit-4.13.2-22C55E?style=for-the-badge&logo=junit5&logoColor=white)
![Robolectric](https://img.shields.io/badge/Robolectric-4.16.1%20(SDK%2035)-6366F1?style=for-the-badge)

---

## ✨ Feature Breakdown

### 1. 📊 Security Health Dashboard
- **Animated Health Gauge (`HealthGauge`)**: Custom Compose `Canvas` arc gauge with smooth color transitions (`Red < 50`, `Amber 50–79`, `Green ≥ 80`) and full TalkBack accessibility semantics.
- **Deterministic Score Formula (`CalculateHealthScoreUseCase`)**:
  - Starts at **100**
  - Subtracts per **unwhitelisted** finding: `CRITICAL -25`, `HIGH -12`, `MEDIUM -5`, `LOW -2`
  - Subtracts **0–15 points** linearly for recoverable junk above **1 GiB** (saturating at **5 GiB**)
  - Subtracts **10 points** if no scan has completed within the last **7 days** (or never scanned)
  - Clamped strictly to **`0..100`**
- **Smart Scan Pipeline**: Runs `ScanAppsUseCase` followed sequentially by `ScanJunkUseCase` (when storage access is granted), streams phase/percentage/item progress, supports cancellation, saves a `ScanHistoryEntity`, and updates the dashboard summary.

### 2. 🛡️ Malware & Spyware Scanner
- **API-Compat Package Enumeration (`AndroidPackageInfoProvider`)**: Uses `PackageManager.PackageInfoFlags` / `ResolveInfoFlags` on API 33+ and `getInstallSourceInfo()` on API 30+ (with clean fallbacks for API 26–29).
- **Streaming SHA-256 Hashing (`HashCalculator`)**: Reads base and split APKs in 8 KB buffers on `@IoDispatcher` with `Semaphore(4)` bounded parallelism and cooperative `ensureActive()` cancellation, matching lowercase digests in `O(1)` against an indexed `HashMap` loaded from `assets/threats.json`.
- **Heuristic Detection Matrix (`AppThreatEvaluator`)**:

| Detection | Condition | Severity | Action |
| :--- | :--- | :---: | :--- |
| **Known Signature** | Base or split APK SHA-256 matches `threats.json` | 🔴 `CRITICAL` | Whitelist / Uninstall / App Info |
| **Risky Combo (All 3)** | `BIND_ACCESSIBILITY_SERVICE` + `SYSTEM_ALERT_WINDOW` + `READ_SMS`/`RECEIVE_SMS` | 🔴 `CRITICAL` | Whitelist / Uninstall / App Info |
| **Risky Combo (2 Signals)** | Accessibility + Overlay **or** Accessibility + SMS | 🟠 `HIGH` (`CRITICAL` if A11y enabled) | Whitelist / Uninstall / App Info |
| **Active Device Admin** | Non-system app in `DevicePolicyManager.activeAdmins` | 🟡 `MEDIUM` / 🟠 `HIGH` | Opens `ACTION_SECURITY_SETTINGS` |
| **Hidden Launcher Icon** | Disabled launcher component or no launcher activity + sensitive permissions (excludes IMEs, widgets, known accessibility tools) | 🟡 `MEDIUM` | Whitelist / Uninstall / App Info |
| **Sideloaded App** | Installed outside Google Play (`com.android.vending`) or recognized OEM stores | 🔵 `LOW` / 🟡 `MEDIUM` | Whitelist / Uninstall / App Info |

- **Whitelist (`WhitelistEntity`)**: Stored in Room and observed via `Flow`; whitelisted apps are excluded from threat penalties and grouped in a manageable **Trusted Apps** section.

### 3. 🧹 Storage Junk Cleaner & App Cache Inspector
- **Permission Flow**: Transparent disclosure dialog before requesting `MANAGE_EXTERNAL_STORAGE` (`ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` on API 30+) or `READ/WRITE_EXTERNAL_STORAGE` (API 26–29), re-checked automatically on `ON_RESUME`.
- **4 Junk Categories (`JunkCategorizer`)**:
  1. **Obsolete APKs**: `.apk` files checked via `getPackageArchiveInfo` and tagged `Installed (same or older)`, `Newer than installed` (unchecked by default), or `Not installed`.
  2. **Temp / Log / Backup Files**: `.tmp`, `.log`, `.bak` (case-insensitive).
  3. **Empty Folders**: Computed bottom-up while excluding external root, standard directories (`DCIM`, `Download`, `Pictures`, `Music`, `Movies`, `Documents`, etc.), and `.nomedia` folders.
  4. **Thumbnail Caches**: Files inside `.thumbnails` directories.
- **Safe Deletion Rules (`SafeFileDeleter`)**:
  - Deletes **only** paths originating from the latest scan result.
  - Canonicalizes paths, verifies strict containment inside external storage root, and blocks symlinks and protected directories.
  - Deletes files first, then empty folders bottom-up; reports per-item failures cleanly in `DeleteReport` and notifies `MediaStore` via `MediaScannerConnection.scanFile`.
- **App Cache Inspector & One-Click Clear (`CacheStatsProvider`, `CacheCleanerCoordinator`, `CacheCleanerAccessibilityService`)**: Requires Usage Access (`OPSTR_GET_USAGE_STATS`) with disclosure dialog; queries `StorageStatsManager.queryStatsForPackage` and lets users select apps and run automated **One-Click Cache Clearing** (`Storage & cache -> Clear cache` via user-enabled Accessibility Assistant, strictly rejecting `Clear data`/`Clear storage` buttons) with live progress and measured freed MB.

### 4. ⚡ Real-Time & Scheduled Protection
- **Foreground Protection Service (`ProtectionService`)**: Uses `foregroundServiceType="specialUse"` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` and dynamically registers `PackageAddedReceiver` (`ACTION_PACKAGE_ADDED` + `package:` scheme), handing off new/version-changed packages to `@HiltWorker` `SinglePackageScanWorker` with **Uninstall** and **Whitelist** notification actions.
- **Periodic Background Scan (`PeriodicScanWorker`)**: `@HiltWorker` with user-configurable cadence (`12h`, `24h`, `Weekly`), battery-not-low constraint, exponential backoff, and deduplicated alert notifications that fire **only when new findings appear**.
- **Boot Restoration (`BootReceiver`)**: Restores scheduled work and real-time protection across `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`.

---

## 🏗️ Architecture

Cyphora follows **Clean Architecture + MVVM + Unidirectional Data Flow (`StateFlow` + `SharedFlow`)**:

```mermaid
flowchart LR
    UI["Compose UI Screens\n(Dashboard, AppScan, Cleaner,\nCache, Auditor, History, Settings)"] --> VM["ViewModels\n(StateFlow + UiEvents)"]
    VM --> UC["Domain Use Cases\n(Pure Kotlin)"]
    UC --> REPO["Repository Interfaces"]
    REPO --> IMPL["Data Implementations\n(Room, DataStore, Scanners, Assets)"]
    IMPL --> SYS["Android Platform APIs\n(PackageManager, StorageStatsManager,\nDevicePolicyManager, AppOpsManager)"]
    WORKER["ProtectionService & WorkManager\n(@HiltWorker + BootReceiver)"] --> REPO
```

```text
com.shieldguard.app
├── domain/        # Pure Kotlin models, repository interfaces, deterministic use cases
├── data/          # Room entities/DAOs/DB, DataStore prefs, threats.json loader, scanners
├── di/            # Hilt modules (Dispatchers qualifiers, Room/WorkManager, repository binds)
├── worker/        # ProtectionService, PackageAddedReceiver, BootReceiver, HiltWorkers, notifications
└── ui/            # Material 3 theme, adaptive NavBar/NavRail, components, 7 screens + ViewModels
```

---

## 🔒 Zero-Network Privacy

Cyphora declares **no `INTERNET` permission** in `AndroidManifest.xml`. Every APK SHA-256 hash check, permission audit, storage walk, and database query executes 100% locally on your device.

---

## 🚀 Build & Run

### Option 1: Install the Prebuilt APK
The debug APK is saved directly in the repository root:
```bash
adb install -r Cyphora.apk
```

### Option 2: Build & Verify from Source
1. Ensure **Android SDK Platform 35**, **Build-Tools 35.0.0**, and **JDK 17+** are installed, and set `sdk.dir=...` in `local.properties`.
2. Build the debug APK (also copies `Cyphora.apk` to the project root):
   ```bash
   ./gradlew assembleDebug
   ```
3. Run all unit tests (`25` tests across 8 suites):
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. Run Android Lint:
   ```bash
   ./gradlew lintDebug
   ```
5. Build the R8-minified & resource-shrunk release APK:
   ```bash
   ./gradlew assembleRelease
   ```

---

## 🧪 Verification & Testing

- **`./gradlew assembleDebug`**: Passed (`Cyphora.apk` generated in project root).
- **`./gradlew assembleRelease`**: Passed (verified R8 full shrinking, `proguard-rules.pro`, and `lintVitalRelease`).
- **`./gradlew lintDebug`**: Passed with **0 errors**.
- **`./gradlew testDebugUnitTest`**: **25 / 25 unit tests passed**:
  - `CalculateHealthScoreUseCaseTest` (5 tests) — score penalties, whitelist exclusion, linear junk scaling, 7-day staleness, clamping
  - `AppThreatEvaluatorTest` (5 tests) — known hash match, Accessibility+Overlay/SMS combos (enabled vs disabled), device admin, hidden icon heuristics, system/self/whitelist exclusions
  - `HashCalculatorTest` (4 tests) — empty vector, EICAR vector, >8 KB streaming, base + split APKs
  - `SafeFileDeleterTest` (3 tests) — latest-scan allowlist, traversal guard, `/Android/media` cleanup vs `/Android/data` & `/Android/obb` protection, bottom-up removal
  - `CacheCleanerCoordinatorTest` (3 tests) — safe Clear Cache / confirmation label matching and rejection of destructive data/storage buttons
  - `AppDatabaseDaoTest` (2 tests, Robolectric SDK 35) — in-memory Room `WhitelistDao` & `ScanHistoryDao`
  - `JunkCategorizerTest` (2 tests) — APK statuses, `.tmp`/`.log`/`.bak`, `.thumbnails`, bottom-up empty folder rules
  - `ThreatSignatureMatcherTest` (1 test) — `threats.json` parsing & O(1) case-insensitive lookup

---

## ⚠️ Platform Limitations & Disclosures

- **Seed Signature Database**: `app/src/main/assets/threats.json` is an offline **seed signature list** (including the standard documented EICAR test SHA-256 `275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f`), not a commercial threat intelligence feed, and is designed to be swapped or updated cleanly.
- **Other Apps' Caches**: Modern Android forbids third-party apps from deleting other apps' private cache directories via direct filesystem calls; Cyphora supports **One-Click Bulk Clearing** via the optional user-enabled `CacheCleanerAccessibilityService` automating System Settings (`Storage & cache -> Clear cache`), `StorageManager.ACTION_CLEAR_APP_CACHE` where supported, and direct manual App Info links.
- **Device Administrators**: Android prevents apps from revoking another app's active Device Admin status programmatically; findings open **Security Settings** (`ACTION_SECURITY_SETTINGS`).
- **Google Play Policy Declarations**: Distributing an APK requesting `QUERY_ALL_PACKAGES` and `MANAGE_EXTERNAL_STORAGE` on Google Play requires permitted-use declarations for Device Security / App Inventory and File Management.
