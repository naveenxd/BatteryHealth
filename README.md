# Battery Health

A local-first Android battery health and usage monitor built with **Kotlin**, **Jetpack Compose**, and **Material 3 Expressive**. Reads hardware data directly from Android's battery APIs and power-supply sysfs — no accounts, ads, or telemetry.

## Screenshots

| Health | Charge | Drain | History |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/health.webp" alt="Health tab" width="200" /> | <img src="docs/screenshots/charge.webp" alt="Charge tab" width="200" /> | <img src="docs/screenshots/drain.webp" alt="Drain tab" width="200" /> | <img src="docs/screenshots/history.webp" alt="History tab" width="200" /> |

## Features

- **Real Battery Health**: Weighted multi-method estimation with confidence scoring, outlier filtering, and a liquid-wave hero cell.
- **4-Tab Layout**: Dedicated **Health**, **Charge**, **Drain**, and **History** tabs, with **Settings** and **Hardware & Chip Info** tucked into sub-screens.
- **Charge Tracking**: Live charging speed, ETA, curves (`W`, `%`, `°C`), cell info, and charge/temperature alerts.
- **Drain & Timeline**: Screen-on / awake-off / deep-sleep split, live `Time left` and `Avg current`, split drain rates, and an interactive `24h` / `Since unplug` graph.
- **History & Benchmarks**: Weekly/monthly summaries, filterable charge/drain/night logs, charger trend charts, and capacity/life tests.
- **Care Score & Wear Estimate**: 14-day charging habit score with wear projection to 80%.
- **Overnight Drain**: Doze-safe sleep drain detection with morning summaries and a manual standby test.
- **In-App Updates**: Automatic GitHub Releases checks with in-app install, **What's new** sheet, and a built-in changelog.
- **Live Notification**: Dynamic status-bar `%` icon with live charging or drain metrics in Live, Quiet, or Hidden modes.
- **Widgets & Shortcuts**: 5 Material 3 widgets with deep links, theme overrides, tap-to-refresh, and launcher shortcuts.
- **Backup & Export**: Local JSON backup/restore and CSV export for charge sessions.
- **Advanced Mode (Optional)**: Per-app drain and wakelocks via **Shizuku**, one-time **ADB** grant, or imported `batterystats` files.
- **Themes**: Dynamic (Material You), Light, Dark, and AMOLED Black.

## Build

Requires Android SDK 37 (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 32`) and JDK 17.

```bash
./gradlew assembleDebug
```

For a signed, R8-shrunk release build (`arm64-v8a`), create `keystore.properties` pointing at your release keystore (excluded by `.gitignore`), then run:

```bash
./gradlew assembleRelease
```

Tagged `v*` releases are built and signed automatically by [`.github/workflows/release.yml`](.github/workflows/release.yml).

## Privacy

All readings, logs, and diagnostics stay on your device. `INTERNET` and `REQUEST_INSTALL_PACKAGES` are used solely to check GitHub Releases for updates and install them with your confirmation.
