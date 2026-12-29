# Battery Health

A local-first Android battery health and usage monitor built with **Kotlin**, **Jetpack Compose**, and **Material 3 Expressive**. Reads real hardware data directly from Android's battery APIs and power-supply sysfs — no accounts, no ads, and no telemetry (internet permission is used only when checking GitHub Releases for updates).

## Screenshots

| Health | Charge | Drain | History |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/health.webp" alt="Health tab" width="200" /> | <img src="docs/screenshots/charge.webp" alt="Charge tab" width="200" /> | <img src="docs/screenshots/drain.webp" alt="Drain tab" width="200" /> | <img src="docs/screenshots/history.webp" alt="History tab" width="200" /> |

## Features

- **Real Battery Health**: Weighted multi-method health calculation (battery chip `charge_full`/`soh`, saved 100% charge-counter readings, charging session estimates, and full-discharge capacity test) with confidence scoring, outlier exclusion, and a liquid-wave hero cell.
- **AccuBattery-Style 4-Tab Layout**: Dedicated **`Health`**, **`Charge`**, **`Drain`**, and **`History`** tabs with collapsing flexible headers, hold-and-drag bottom bar scrubbing, re-tap-to-scroll-top, and `Settings` (gear icon) & `Hardware & Chip Info` neatly tucked into sub-screens with a universal back stack.
- **Charge Tab**: Live charging speed & ETA with wavy progress indicator, live/last charge curve (`W`, `%`, `°C`), cell configuration, and charge/temperature alerts.
- **Drain Tab**: Screen-on / awake-off / deep-sleep split, live `Time left` & `Avg current`, split drain rates, `24h` / `Since unplug` interactive timeline graph (`%`, `W`, `°C` with scrubbing and gap markers), and links to Top Battery Use, Overnight Drain, and Screen-On From 100%.
- **Unified History Tab**: Weekly summary strip, **`All | Charges | Drains | Nights`** filters, day-grouped feed (`Today` / `Yesterday` / date), monthly charging totals, charger/cable tags with `Peak W` / `Avg W` / `Max temp` trend chart, 7-night drain chart, and benchmarks (Discharge Capacity Test & Battery Life Test).
- **Battery Care Score & Wear Estimate**: 14-day charging habit score plus cycle-based or regression-based wear projection to 80%.
- **Overnight Drain**: Doze-safe sleep drain detection with morning summary and manual standby test.
- **In-App Updates & Changelog**: Checks GitHub Releases on every open and every 12 h in the background (ETag-cached), sends a one-time notification for new versions, installs via Android `PackageInstaller`, shows a post-update **What's new** sheet, and provides a full **Changelog** screen in **Settings → Changelog**.
- **Live Monitor Notification**: Dynamic numeric status-bar `%` icon, level-accented badge, live charging metrics (`W`, `Full In` ETA, `°C`), and on-battery screen-on/drain readout with Live, Quiet, and Hidden modes.
- **Home Screen Widgets & App Shortcuts**: 5 Material 3 Expressive widgets (`Battery Pill`, `Health Cell`, `Telemetry Strip`, `Battery Dashboard`, and `Top Drain Apps`) with per-tile deep-links, instant state updates, light/dark/system theme override, tap-to-refresh, and launcher icon shortcuts (`Charge`, `Drain`, `History`, `Settings`).
- **Backup & Export**: Local JSON backup/restore (all logs, readings, tests & preferences) plus CSV export of charge sessions under **Settings → Maintenance & data**.
- **Advanced Mode (Optional)**: Per-app battery use and wakelocks via **Shizuku** (no PC needed — one-time grant or direct pipe read), one-time **PC ADB** permission, or local `dumpsys batterystats --checkin` file import.
- **Themes**: Dynamic (Material You), Light, Dark, and AMOLED Black using variable `Google Sans Flex` typography and expressive spring motion.

## Build

Requires Android SDK 37 (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 32`) and JDK 17.

```bash
./gradlew assembleDebug
```

For a signed, R8-shrunk release build (`arm64-v8a`), create `keystore.properties` and point it at your release keystore (excluded by `.gitignore`), then run:

```bash
./gradlew assembleRelease
```

## Privacy

All battery readings, logs, sessions, and diagnostics stay exclusively on your device with zero ads or tracking. `INTERNET` and `REQUEST_INSTALL_PACKAGES` are used solely to check GitHub Releases for app updates (on open, every 12 h in the background, or manually in **Settings → About**) and install them with your confirmation.

## Automated Signed Releases (GitHub Actions)

Tagging `vX.Y.Z` triggers `.github/workflows/release.yml`, which builds an R8-shrunk `arm64-v8a` APK signed with the **same release keystore** (required so updates install cleanly over existing builds) and publishes it to GitHub Releases.

Configure these repository secrets once:

```bash
base64 -w0 keystore/release.keystore | gh secret set RELEASE_KEYSTORE_BASE64
gh secret set RELEASE_STORE_PASSWORD
gh secret set RELEASE_KEY_ALIAS
gh secret set RELEASE_KEY_PASSWORD
```
