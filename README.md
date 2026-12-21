# UpDroid

[![Android CI & Release](https://github.com/balalev/UpDroid/actions/workflows/android.yml/badge.svg)](https://github.com/balalev/UpDroid/actions/workflows/android.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-3DDC84.svg)](LICENSE)
[![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84.svg)](https://developer.android.com)

A fast, modern, open-source Android app updater built from scratch with **Jetpack Compose**, **Material 3 Expressive**, **Navigation 3**, and **Kotlin Coroutines**.

UpDroid checks for updates across multiple independent repositories in parallel, streams results in real time, verifies APK signing certificates before installing, and adapts seamlessly from phones to tablets and foldables.

## Features

- **Parallel Update Engine** — Queries all enabled sources concurrently and streams updates as each source completes.
- **7 Built-in Sources**:
  - **F-Droid** & **IzzyOnDroid** (`index-v2.json` with HTTP ETag + local disk cache for near-instant checks and search)
  - **GitHub Releases** & **GitLab Releases** (REST APIs, ABI-aware asset selection, custom repo linking, optional GitHub PAT)
  - **Aptoide** (WebServices v7 API)
  - **APKPure** & **APKMirror** (strict package/name verification, pre-release filtering, and browser fallback)
- **Material 3 Expressive UI** — `MaterialExpressiveTheme`, `MotionScheme.expressive()`, floating pill navigation bar, `SplitButtonLayout`, connected `ToggleButton` groups, `LinearWavyProgressIndicator`, `ContainedLoadingIndicator`, and Material You dynamic colors.
- **Adaptive Layout** — Floating pill navigation on phones, `NavigationRail` on tablets & landscape phones, adaptive multi-column grids, and full state preservation across rotation.
- **Modern PackageInstaller & Shizuku** — Supports single `.apk` and split `.apks`/`.xapk` archives, Android 12+ `USER_ACTION_NOT_REQUIRED`, optional **Shizuku** silent installation (rootless), and download cancellation.
- **APK Signature Verification** — Compares SHA-256 signing certificates before installing an update to prevent incompatible installs.
- **Background Checks & Notifications** — Configurable WorkManager periodic checks (6h / 12h / 24h / Off) with Wi-Fi-only option.
- **JSON Backup Export / Import** — Save and restore sources, ignored apps/versions, and custom repositories via Android SAF.
- **Multilingual** — English, Hungarian (Magyar), German (Deutsch), and Portuguese (Português).

## Screenshots

| Updates | Search | Apps | App Details | Settings |
| :---: | :---: | :---: | :---: | :---: |
| ![Updates](docs/screenshots/updates.png) | ![Search](docs/screenshots/search.png) | ![Apps](docs/screenshots/apps.png) | ![Details](docs/screenshots/details.png) | ![Settings](docs/screenshots/settings.png) |

## Installation

Download the latest APK from the [GitHub Releases](https://github.com/balalev/UpDroid/releases) page, or build from source.

## Requirements

- Android 12+ (`minSdk = 31`)
- Built with AGP 9.5, Kotlin 2.5, Compose BOM `2026.12.00`, Material 3 `1.5.0`, Navigation 3 `1.2.2`, Shizuku `13.1.5`

## Building from Source

```bash
./gradlew testDebugUnitTest assembleDebug
```

For an R8-optimized release build:

```bash
./gradlew assembleRelease
```

## License

Licensed under the [Apache License 2.0](LICENSE).
