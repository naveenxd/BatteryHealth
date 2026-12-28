# Changelog

All notable changes to **Battery Health** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses semantic versioning (`vX.Y.Z`).

## [Unreleased]

## [v1.4.0] - 2026-12-28

### Changed
- **AccuBattery-style 4-tab navigation**: replaced `Health | Usage | Info | Settings` with **`Health | Charge | Drain | History`** so every feature has one obvious home instead of crowding everything into `Usage`.
- **Dedicated `Charge` tab**: live charging hero, `Phone ETA` & cell config, live/last charge curve (`W / % / °C`), single home for **Charge & Temperature alerts**, and direct link to `History → Charges`.
- **Dedicated `Drain` tab**: screen-on / awake-off / deep-sleep split hero, live `Time left` & `Avg current`, split screen-on / screen-off drain rates (or `Combined drain` until split rates are ready), `24h / Since unplug` timeline graph, and `Breakdown` links (`Top battery use`, `Overnight drain`, `Screen-on from 100%`).
- **Unified `History` tab**: one home for all past logs with **`All | Charges | Drains | Nights`** filters, day grouping (`Today` / `Yesterday` / date), monthly charging summary in `Charges`, 7-night drain bar chart in `Nights`, pagination (`Show all`), and **`Benchmarks & Tests`** (`Discharge Capacity Test`, `Battery Life Test`).
- **Streamlined `Health` tab**: kept the Style 4 liquid-wave hero, Care score, Temperature, and Health trend sparkline while removing duplicated `Overnight drain` and redundant `Info` top-bar icon.
- **`Settings` & `Hardware & Chip Info` as sub-screens**: accessible via the top-right Settings button on every tab with a single quiet summary link row to `Charge & heat alerts` (no duplicate sliders) and `Hardware & chip info` inside `Settings`.
- **Upgraded update bottom sheet**: replaced the plain dotted changelog box with the same sectioned cards, bold lead-in titles, and semantic icon headers as the `What's new` page.

### Added
- **Sectioned `What's new` changelog page**: open anytime from **Settings → About → What's new** (or **Full changelog** in the update sheet) with a collapsible card per version, release dates, `Current` / `New` badges, semantic section headers (`Added`, `Changed`, `Fixed`), and each change on its own grouped row card — backed automatically by bundled `CHANGELOG.md` plus live GitHub release checks.
- **Multi-step route back stack**: pressing Back from nested screens (e.g. `Settings → About` or `Settings → Hardware & chip info`) now returns to the previous screen instead of jumping straight back to the tab.

### Fixed
- **Year-boundary day grouping**: `Today` / `Yesterday` labels in `History` and `Charge History` now compare calendar midnights safely across year rollovers (e.g. `Dec 31` → `Jan 1`).
- **Compose Lint & dead code cleanup**: fixed `StableSwapText` `UnusedContentLambdaTargetStateParameter` error, moved floating nav-pill `offset` to the lambda overload to avoid per-frame recomposition, removed dead `showHideNotif` dialog from `SettingsScreen`, and fixed an unnecessary cast warning in `AboutScreen`.

## [v1.3.2] - 2026-12-27

### Fixed
- **Live `batterystats` ADB permissions**: declared `android.permission.BATTERY_STATS` in `AndroidManifest.xml` and added `INTERACT_ACROSS_USERS` and `BATTERY_STATS` to `AdbAccess.COMMAND` (fixing `Security exception: MATCH_ANY_USER flag requires INTERACT_ACROSS_USERS permission` on Android 17 / ColorOS 17 devices) (#1, @amitxd75).
- **Permission-specific ADB failure notices & import race**: expanded `AdbAccess.fetchCheckin()` denial detection (including `security exception` and generic `requires ... permission` errors) to report which permission is missing, shared `AdbAccess.DEFAULT_DENIAL` across Advanced Mode and Top Battery Use, and added request versioning so stale ADB checks cannot overwrite newer file-import results (#1).

### Changed
- **Notice banner readability**: changed the in-app notice surface from a pill to a rounded rectangle (`20.dp`) with centered text capped at 3 lines so longer error messages stay readable (#1).

## [v1.3.1] - 2026-12-27

### Added
- **Style 4 Liquid Meniscus Battery Hero**: calm static vertical Health `%` cell with an `80%` dashed threshold when on battery, transitioning to an emerald live charging card featuring dual counter-scrolling sine waves, vertical sheen, and 9 rising wobbling translucent bubbles that fade at the meniscus.
- **High-DPI PNG widget previews (`android:previewImage`)** alongside `android:previewLayout` for all 6 home screen widgets so ColorOS, realme UI, and OxygenOS launchers always render real previews in the widget picker.
- **`24h` / `Since unplug` toggle** on the Usage timeline graph plus live rolling **`Time left`** (`Live` / `Recent` / `Active avg` / `Mixed avg`) and live draw wattage on **Avg current**.

### Fixed
- **Usage graph spikes & fake bridges**: filtered out `0%` / isolated `>20%` spike samples, broke curves cleanly across unlogged gaps (`>15 min` charging / `>60 min` discharging) with subtle dotted connectors instead of drawing false domes, and moved Y-axis labels (`100% / 50% / 0%`) to a clean right-aligned column with a structured `Screen on` baseline track.
- **Split drain rate math**: tracked `screenOnTrackedMs` and `screenOffTrackedMs` separately so post-update or mid-session drops are never divided by the full pre-update discharge duration (preventing bogus `0.3%/h` screen-on rates).
- **Live remaining time & Avg current**: replaced sleep-diluted `Combined drain` in `Time left` with live rolling current / recent 45-min drain rate, and added a 90-second `currentMa` ring buffer fallback when `BATTERY_PROPERTY_CURRENT_AVERAGE` is unavailable on ColorOS/realme UI devices.

## [v1.3.0] - 2026-12-27

### Added
- Automatic in-app update check on launch with a Material 3 Expressive bottom sheet showing the formatted changelog, APK size, download progress, and direct install actions.
- Direct self-update installation via Android `PackageInstaller` Session API (`UPDATE_PACKAGES_WITHOUT_USER_ACTION` + `USER_ACTION_NOT_REQUIRED`) so Android 12+ skips the confirmation prompt after the first update installed by the app.
- Live split drain tracking separating **Combined**, **Screen on**, and **Screen off** drain rates on Usage, Discharge Detail, and Info screens.
- Dedicated `android:previewLayout` previews for all 6 home screen widgets (Battery, Temperature, Charging Power, Voltage, Status, Top Battery Use).
- Release workflow integration that automatically pulls the tagged version's release notes from `CHANGELOG.md`.

### Fixed
- **Overnight drain detection**: made overnight logging mandatory (always enabled while Monitor runs) and fixed the midnight/wake window logic so real sleep sessions like 9:00 PM → 10:00 AM, 12:30 AM → 8:30 AM, or 2:00 AM → 9:00 AM are properly logged and trigger morning notifications. Fixed missed end timestamps after Doze/process restarts and plug-ins shortly after waking.
- **Dynamic color in Dark / Auto mode**: removed an over-aggressive luminance guard that replaced monochrome grey wallpaper palettes with static Sapphire blue in dark mode.
- **Usage → Charge state**: fixed unplugged state showing `"CHARGING · ON BATTERY"`, discharge watts labeled as charging power, and `"Calculating full-charge ETA…"` when no charger is connected.
- **Recent Discharges list**: fixed the active (live) discharge session missing from Usage → Drain → Recent Discharges.
- **Screen-on accounting & reboot safety**: fixed duplicate `SCREEN_NON_INTERACTIVE` events inflating UsageEvents screen-on totals, rebased deep-sleep timers cleanly after device reboots, initialized charge-session `startMah` when missing, expanded timeline retention to 1,440 points, and fixed hardcoded app version in diagnostics exports.
- **Button sizing & duplicates**: matched `PrimaryButton` and `TonalButton` heights (`52.dp`) so Diagnostics `Share file` and `Copy` are identical, and removed the duplicate `"Run setup again"` entry from About (kept in Maintenance).

### Changed
- Redesigned the **Battery Health** hero card with a bold typographic readout and architectural battery cell gauge.
- Smoothed all charts (`UnifiedTimelineChart`, `SessionDetailChart`, `LineChart`) by reducing redundant integer-`%` plateaus and applying light curve smoothing with monotone cubic splines and pixel-aligned scrubbing.
- Unified icon container colors across Home Insights, Usage Deep Dive, and Apps & Awake lists.
- Redesigned the **Info** tab and the **Settings → Monitor active** card for cleaner hierarchy and contrast.
- Improved color contrast on the **Screen on since unplug** card (`LiveDischargingHero`) and fixed `AppHero` gradient blending against secondary containers.

## [v1.2.0] - 2026-12-27

### Changed
- Streamlined Settings into dedicated sub-pages (Calibration, Monitoring & overnight, Maintenance) and trimmed About developer links.
- Added original 2-state battery health meter, smooth spline charts, live Setup welcome card, and overnight bar chart.
- Added instant optimistic toggles/sliders, scroll retention across tabs, and contrast guards.
- Split Theme controls into System/Light/Dark, Dynamic color, AMOLED pure black, and non-green accent presets.

## [v1.1.0] - 2026-12-26

### Added
- Built-in GitHub Releases updater, About screen, and signed release CI workflow.
- OEM permission hints and updated local-data privacy copy.
- Interactive morphing onboarding flow with confetti burst.
- Upgraded Health, Usage, Charging screens, bottom bar label toggle, expressive motion, and 3-mode session charts.
- Upgraded battery math, EMA ETA smoothing, and concise notifications.

## [v1.0.0] - 2026-12-25

### Added
- Initial release with multi-method Battery Health estimation, merged Usage tab, charging history, overnight drain & benchmark tests, Info, Advanced Mode (ADB / file import), Settings, 6 Material 3 home screen widgets, and shareable health card generator.
