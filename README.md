# CleanTV — Universal Android TV Companion App

Clean up any Android TV and install **CleanTvHome v1.1** straight from your Android phone — **no laptop, no cables, no coding agent**.

Inspired by [`udhaykumarbala/cleanyourtv-app`](https://github.com/udhaykumarbala/cleanyourtv-app) and built for [`TANUJDHAMA/foxsky-appletv-tv`](https://github.com/TANUJDHAMA/foxsky-appletv-tv).

---

## Architecture

Multi-module Kotlin + Gradle project:

| Module | Purpose |
| :--- | :--- |
| **`:adb:wire`** | Zero-dependency pure-Kotlin ADB-over-TCP client (`CNXN`, `AUTH` RSA-2048 token signing, `shell:`, and `sync:` file push) |
| **`:adb:session`** | TV fingerprinting, profile matcher, queued shell commands, **150-second Home-switch safety watchdog**, and restore point snapshot/undo |
| **`:app`** | Jetpack Compose Material 3 phone app (`minSdk 26`, `targetSdk 34`) with mDNS + LAN scanner, offline bundled **`CleanTvHome-v1.1.apk`**, and local restore points |

---

## Built-In TV Profiles (12 Profiles — `app/src/main/assets/profiles/`)

- **`foxsky_hi3751v350.json`** — Full profile for Foxsky / HiSilicon `hi352l` (`userdebug` root-capable)
- **`tcl_android_tv.json`** — Safe bloat/telemetry cleanup for TCL Android TV / Google TV
- **`xiaomi_mi_tv.json`** — Safe PatchWall / ad cleanup for Xiaomi & Redmi TVs
- **`hisense_android_tv.json`** — Conservative cleanup for Hisense TVs
- **`sony_bravia.json`** — Safe demo/promo cleanup for Sony Bravia TVs
- **`oneplus_tv.json`** — OnePlus TV safe bloat & stats cleanup
- **`realme_tv.json`** — Realme Smart TV safe promo cleanup
- **`philips_android_tv.json`** — Philips TV demo & recommendation cleanup
- **`onn_google_tv.json`** — onn. 4K / Pro Google TV boxes
- **`kodak_thomson_tv.json`** — Kodak / Thomson / Blaupunkt (SPPL) TVs
- **`amazon_fire_tv.json`** — Amazon Fire TV (clean-up only, keeps Fire TV Home safe)
- **`generic_android_tv.json`** — Safe universal fallback for any other Android TV over ADB `5555`

## Key Features (`v1.1`)
- **Custom adaptive launcher icon** (`#0E1117` dark tile with gold `#E8A84C` TV glyph)
- **Manual function switches + individual bloat package picker** (checkbox every single matched app before disabling)
- **Root / `userdebug` detection & options** (enables hidden API policy toggle automatically when `userdebug` is detected)
- **Android 11–14 Wireless Debugging pairing guide** built right into the Connect screen (supports custom `IP:PORT`)

---

## Safety & Privacy

- **150-second Home-switch watchdog:** If Wi-Fi drops or the phone dies while switching launchers, the TV automatically re-enables its stock launcher and restores Home.
- **1-tap Restore Points:** Pre-change state (previous Home, disabled packages, animation scales, Private DNS) is saved locally on your phone before any change is applied.
- **Minimal permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` only — zero location, storage, camera, or contacts permissions.
- **No accounts, no analytics, no tracking.** The RSA ADB key stays strictly in app-private storage.

---

## Building

### GitHub Actions (Recommended — zero local setup)
Push to `main` and `.github/workflows/build.yml` automatically:
1. Runs unit tests (`:adb:wire:test :adb:session:test`)
2. Builds `app/build/outputs/apk/debug/app-debug.apk`
3. Uploads the APK as an artifact (`CleanTvApp-debug`)

### Local (with Gradle 8.9 + JDK 17+)
```powershell
gradle :adb:wire:test :adb:session:test
gradle :app:assembleDebug
```
