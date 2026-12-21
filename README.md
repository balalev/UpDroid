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

- **Parallel Streaming Update Engine** — Queries all enabled sources concurrently with local `index-v2.json` + HTTP ETag caching, clear reporting of sources that could not be checked, clickable source filter chips, drag-and-drop source priority, per-app pinned sources, GitHub rate-limit alerts, and self-updates pinned to the top.
- **Custom F-Droid Repositories** — Add third-party F-Droid repos manually or via 1-click presets (**microG**, **Guardian Project**, **Molly**, **Cromite**, **Bitwarden**).
- **Material 3 Expressive UI & Glance Widget** — Built on `MaterialExpressiveTheme`, `MotionScheme.expressive()`, floating pill navigation, connected `ToggleButton` groups, `LinearWavyProgressIndicator`, Markdown-formatted changelogs, and a resizable **Jetpack Glance Material You** home screen widget (2×1 pill to 3×3+ update list).
- **Adaptive Phone, Landscape, Tablet & Desktop Layouts** — Floating pill dock on compact phones, left-side `NavigationRail` on tablets & landscape phones, adaptive grids, launcher **App Shortcuts**, and keyboard shortcuts (`Ctrl+R` refresh, `Ctrl+F` search).
- **Modern PackageInstaller + Shizuku Auto-Updates** — Installs single `.apk` and split `.apks`/`.xapk` bundles (remote or local files), saves/exports APKs (split apps as `.apks`) to `Downloads/UpDroid/`, and supports optional rootless **Shizuku** silent installation + automatic background updates while charging on Wi-Fi.
- **Strict Signature & Version Verification** — Matches SHA-1 / SHA-256 signing certificates before offering or installing updates, blocks downgrades and multi-ABI version loops, and filters pre-releases by default.
- **Grouped Search** — One card per app with a source picker, and a warning that names the uploader of third-party Aptoide packages.
- **Update History, Recent Searches & Backup** — Chronological install history, quick recent search chips, live cache size indicator, and full JSON Backup Export/Import via SAF.
- **4 Languages with In-App Switcher** — English, Hungarian (Magyar), German (Deutsch), and Portuguese (Português) selectable directly in Settings (Android 13+ `LocaleManager`).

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

> **Privacy:** Aptoide, APKPure and APKMirror are queried once per installed app, so they learn the package names being checked. APKPure and APKMirror are off by default on new installs; every source can be switched in **Settings → Update sources**.

## Screenshots

### Light Mode

| Updates | Search | Apps | Settings | Update sources |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/light_updates.png" alt="Updates Light" width="160" /> | <img src="docs/screenshots/light_search.png" alt="Search Light" width="160" /> | <img src="docs/screenshots/light_apps.png" alt="Apps Light" width="160" /> | <img src="docs/screenshots/light_settings.png" alt="Settings Light" width="160" /> | <img src="docs/screenshots/light_sources.png" alt="Update sources Light" width="160" /> |

### Dark Mode

| Updates | Search | App details | Settings | Update sources |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/dark_updates.png" alt="Updates Dark" width="160" /> | <img src="docs/screenshots/dark_search.png" alt="Search Dark" width="160" /> | <img src="docs/screenshots/dark_details.png" alt="App details Dark" width="160" /> | <img src="docs/screenshots/dark_settings.png" alt="Settings Dark" width="160" /> | <img src="docs/screenshots/dark_sources.png" alt="Update sources Dark" width="160" /> |

## Installation

1. Download the latest signed `UpDroid-v*.apk` from [**GitHub Releases**](https://github.com/balalev/UpDroid/releases/latest).
2. Install the APK on your Android 12+ device.
3. *(Optional)* To enable silent updates for apps originally installed from other sources, install and start [**Shizuku**](https://shizuku.rikka.app/), then enable **Shizuku silent install** in UpDroid **Settings**.

UpDroid also supports **self-updating** directly from GitHub Releases!

## Tech Stack

- **Kotlin 2.5** & **Coroutines / Flow**
- **Jetpack Compose** (`compose-bom:2026.12.00`) & **Material 3 Expressive** (`1.5.0`)
- **Jetpack Navigation 3** (`1.2.2`) & **Jetpack Glance** (`1.2.0`)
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
