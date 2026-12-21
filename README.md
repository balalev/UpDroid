<div align="center">

<img src="docs/logo.svg" alt="UpDroid Logo" width="128" height="128" />

# UpDroid

**Fast, modern, open-source Android app updater built from scratch with Jetpack Compose & Material 3 Expressive.**

[![Android CI & Release](https://github.com/balalev/UpDroid/actions/workflows/android.yml/badge.svg)](https://github.com/balalev/UpDroid/actions/workflows/android.yml)
[![Latest Release](https://img.shields.io/github/v/release/balalev/UpDroid?color=3DDC84)](https://github.com/balalev/UpDroid/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-3DDC84.svg)](LICENSE)
[![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84.svg)](https://developer.android.com)

</div>

---

UpDroid scans your installed apps across **7 independent sources in parallel**, streams available updates in real time as each source finishes, verifies APK signing certificates before installing, and adapts smoothly from phones to tablets and foldables.

## Highlights

- **Parallel Streaming Update Engine** — Queries all enabled sources concurrently with local `index-v2.json` + HTTP ETag caching for F-Droid and IzzyOnDroid.
- **Material 3 Expressive UI** — Built on `MaterialExpressiveTheme`, `MotionScheme.expressive()`, floating pill navigation, `SplitButtonLayout`, connected `ToggleButton` groups, `LinearWavyProgressIndicator`, `ContainedLoadingIndicator`, and Material You dynamic colors.
- **Adaptive Phone, Landscape & Tablet Layouts** — Floating pill dock on compact phones, left-side `NavigationRail` on tablets & landscape phones, adaptive multi-column grids, and full state preservation across rotation.
- **Modern PackageInstaller + Shizuku** — Installs single `.apk` and split `.apks`/`.xapk` bundles using Android's Session API (`USER_ACTION_NOT_REQUIRED` on Android 12+), with optional rootless **Shizuku** silent installation and live download cancellation.
- **APK Signature Verification** — Checks SHA-256 signing certificates before installing updates to block mismatched or incompatible APKs.
- **Pre-Release Filtering** — Filters out alpha, beta, canary, dev, and RC builds by default (optional toggle in Settings).
- **Background Checks & Notifications** — Configurable WorkManager periodic checks (6h / 12h / 24h / Off) with Wi-Fi-only constraint.
- **JSON Backup Export / Import** — Export and restore enabled sources, ignored apps/versions, and custom repositories via Android Storage Access Framework (zero storage permissions required).
- **4 Languages Included** — English, Hungarian (Magyar), German (Deutsch), and Portuguese (Português).

## Supported Sources

| Source | Update Checks | App Search | Direct APK Download | Notes |
| :--- | :---: | :---: | :---: | :--- |
| **F-Droid** | ✅ | ✅ | ✅ | Official `index-v2.json` with ETag & local cache |
| **IzzyOnDroid** | ✅ | ✅ | ✅ | Community F-Droid repo with fast updates |
| **GitHub Releases** | ✅ | ✅ | ✅ | Built-in catalog + custom repo linking + optional PAT |
| **GitLab Releases** | ✅ | ✅ | ✅ | Built-in catalog + custom project linking |
| **Aptoide** | ✅ | ✅ | ✅ | Public WebServices v7 API |
| **APKPure** | ✅ | ✅ | ✅ | Strict package validation + browser fallback |
| **APKMirror** | ✅ | ✅ | 🌐 Browser | Verified catalog (opens release page in browser) |

## Screenshots

### Light Mode

| Updates | Search | Apps | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/light_updates.png" alt="Updates Light" width="200" /> | <img src="docs/screenshots/light_search.png" alt="Search Light" width="200" /> | <img src="docs/screenshots/light_apps.png" alt="Apps Light" width="200" /> | <img src="docs/screenshots/light_settings.png" alt="Settings Light" width="200" /> |

### Dark Mode

| Updates | Apps | App Details | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/dark_updates.png" alt="Updates Dark" width="200" /> | <img src="docs/screenshots/dark_apps.png" alt="Apps Dark" width="200" /> | <img src="docs/screenshots/dark_details.png" alt="App Details Dark" width="200" /> | <img src="docs/screenshots/dark_settings.png" alt="Settings Dark" width="200" /> |

## Installation

1. Download the latest signed `UpDroid-v*.apk` from [**GitHub Releases**](https://github.com/balalev/UpDroid/releases/latest).
2. Install the APK on your Android 12+ device.
3. *(Optional)* To enable silent updates for apps originally installed from other sources, install and start [**Shizuku**](https://shizuku.rikka.app/), then enable **Shizuku silent install** in UpDroid **Settings**.

UpDroid also supports **self-updating** directly from GitHub Releases!

## Tech Stack

- **Kotlin 2.5** & **Coroutines / Flow**
- **Jetpack Compose** (`compose-bom:2026.12.00`) & **Material 3 Expressive** (`1.5.0`)
- **Jetpack Navigation 3** (`1.2.2`)
- **OkHttp 5.5**, **Kotlinx Serialization 1.13**, **Coil 3.7**, **Jsoup 1.24**
- **DataStore Preferences**, **WorkManager**, **Shizuku API 13.1.5**
- **AGP 9.5** with R8 optimization (`minSdk = 31`, `compileSdk = 37.1`, `targetSdk = 37`)

## Building from Source

```bash
# Run unit tests & build Debug APK
./gradlew testDebugUnitTest assembleDebug

# Build R8-optimized Release APK
./gradlew assembleRelease
```

## License

UpDroid is open-source software licensed under the [Apache License 2.0](LICENSE).
