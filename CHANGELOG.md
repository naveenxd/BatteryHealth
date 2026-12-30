# Changelog

All notable changes to **Battery Health** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses semantic versioning (`vX.Y.Z`).

## [Unreleased]

## [v1.9.2] - 2026-12-30

### Fixed
- **Estimated power for truncated-volt drivers (e.g. realme 12+ `RMX3867` on Android 16)**: when a phone reports raw integer Volts (`3..5` single-cell or `6..9` dual-cell) and blocks sysfs, estimates per-cell voltage from a Li-ion curve to keep live power, charge curves, and charging time tracking working — while keeping the real **Voltage** chip honest (`—`) and marking estimated values with `~` across **Info**, **Charge**, **Health**, **Notification**, and **Widgets**.
- **Missing-power charge session charts**: saved sessions with no live power readings now open on the **Level** tab automatically instead of a blank `0–10 W` grid, and tapping **Power** displays an honest note with a charge-counter average watt estimate.
- **Cross-OEM sensor normalization**: added voltage support for µV, mV, centivolts (`420`/`840`), and decivolts (`42`/`84`); tightened the auto-µA latch (`40,000`) with `150 W` charging / `35 W` discharging guards and `Int.MAX_VALUE` / `>100 A` rejection; added `EXTRA_TEMPERATURE` millidegree scaling; fixed the `thermal_zone` `0.1 °C` CPU temperature scaling bug (`450` → `45.0 °C`); bounded `charge_counter` to `50,000 mAh`; clamped `level` to `0..100` and phone ETA to `1 s..24 h`; used `estimatedVoltageMv` inside `chargeEtaMs`; and added a non-root dual-cell `counterMah` hint.

## [v1.9.1] - 2026-12-30

### Fixed
- **Dual-cell trickle charging watt spikes (e.g. `426.8 W`)**: auto-latches µA current scaling (`autoCurrentMicro`) once a device reports `|raw current| > 100,000` and scales implausible `> 240 W` single reads to µA so low trickle dips on dual-cell tablets stay accurate instead of spiking 1,000×.

### Changed
- **Balanced tablet Health Bento grid**: redesigned the wide-screen **Health** tab into two aligned `1.15 : 1` Bento rows with zero dead space regardless of learned cards (`0`, `1`, or `2`), a flush `Details` card header with nested `surfaceContainer` tiles, and matching top/bottom card edges.
- **Richer tablet History List-Detail**: added selected-row highlight borders across all 4 filter tabs (`All`, `Charges`, `Drains`, `Nights`), hid inline expand chevrons in `twoPane` mode, added early live-charge stats fallback when `< 2` samples exist, enriched **Night** previews with a 2×2 stat grid, and enriched **Discharge** previews with a 2×2 stat grid, a 3-color **Screen / Awake / Deep** breakdown bar, and top draining apps.

## [v1.9.0] - 2026-12-30

### Added
- **Android 11 support (`minSdk 30`)**: lowered minimum requirement from Android 12L to Android 11 with API 31+ guards for splash screens, dynamic widget tints, `PendingIntent` mutability, and `PackageInstaller.setRequireUserAction` — runtime-tested on both Android 11 (API 30) and Android 14 (API 34).
- **WAL-mode SQLite storage (`BatteryDb`)**: migrated logs, readings, sessions, discharges, overnight records, tests, and timeline points from capped `SharedPreferences` JSON blobs into an indexed WAL-mode SQLite database with automatic one-time migration and zero data loss.
- **Bundled typography & mini-hero preview**: added **Space Grotesk**, **Plus Jakarta Sans**, and **JetBrains Mono** alongside **Google Sans Flex** and **System** in **Settings → Appearance**, with a redesigned `FontStyleCard` mini-hero preview and all 5 font chips fitting in one row on 360dp phones.
- **Refreshed accent presets & pure Monochrome**: replaced the previous palette with 7 distinct presets (**Sapphire**, **Mono** with split black/white swatch, **Crimson**, **Lime**, **Iris**, **Copper**, and **Lagoon**) synced with share cards.
- **Compare Charges screen**: overlay any two saved charge sessions side by side by battery percentage with **Power (W)** and **Temp (°C)** curves plus peak/temperature comparisons.
- **Heat-aware 24-month health projection**: added a temperature-adjusted projection chart on **Wear Estimate**.
- **Per-app active drain trends**: tracks active drain efficiency snapshots in SQLite for **7d / 30d** per-app trends in **Usage**.
- **OEM kill-recovery guide & monitor uptime**: surfaces manufacturer-specific background-limit tips and logs monitor uptime events for diagnostics.
- **Tablet two-pane layouts**: added two-column **Health Bento** and **History List-Detail** layouts for wide screens and tablets.
- **Expanded unit test suite**: grew JVM unit tests from 50 to 56 covering OEM guides, monitor uptime, app drain trends, health projection, charge comparison, and update sheet auto-show/skip logic.

### Fixed
- **Update sheet reopen & skip reliability**: `Later` and swipe-dismiss now reopen the update sheet cleanly from verified cache even during the 3s reopen debounce or transient network/rate-limit errors, while `Skip vX.Y.Z` (case- and `v`-prefix normalized) stays quiet until the next release tag is published.
- **360dp phone typography & card layout**: tightened **JetBrains Mono** display/title/body scale so `"Battery Health"` never truncates on compact phones, shortened learned summary titles (`Full lasts` / `Full charge` / `0→100% avg pace`) with equalized row heights, and trimmed the paused monitor subtitle to fit cleanly without ellipses.
- **Duplicate tablet header Settings button**: introduced `LocalHasNavRail` so top-right header Settings buttons hide automatically when the floating tablet capsule rail is visible.

## [v1.8.0] - 2026-12-30

### Added
- **Use system font toggle**: switch instantly between rounded Google Sans Flex and your device's default font in **Settings → Appearance**, complete with a live typography preview, Settings search support, and backup/restore sync.
- **Floating tablet navigation rail**: replaced the bare edge-docked `NavigationRail` on tablets and wide screens with a floating M3 Expressive capsule rail featuring a Cookie badge, centered tab pills, live charging dot, and an ergonomic bottom Settings button.
- **Individual log deletion**: delete single saved charge sessions, discharges, overnight records, and 100% full-charge readings with confirmation dialogs instead of wiping all history.
- **Per-charger comparison card**: once you tag charges with 2+ different chargers/cables (via `History → Charges → charge → Details & tag`), a **Fastest / Coolest** comparison strip appears automatically.
- **Charge throttling detection**: highlights sustained post-peak power drops (`≤65%` of peak, `≥10 W`) inside **Charge Session → Details**.
- **Care Score highlights**: tracks your best Care Score and surfaces your cleanest habit and biggest wear source on **Battery Care**.
- **Week-over-week History deltas**: shows compact `↑/↓` trend deltas against the previous 7 days on **This week** (`Avg SOT`, `Night /h`, and `Charges`) with equal-height pill tiles.
- **Full-charge readings CSV export & last backup timestamp**: export saved 100% readings from **Settings → Maintenance & data**, and see when your last JSON backup was saved.
- **Raw sensor probe & ZIP diagnostics bundle**: inspect raw `EXTRA_VOLTAGE`, `CURRENT_NOW`, `CHARGE_COUNTER`, and readable sysfs nodes in Diagnostics, and share a single `.zip` bundling `diagnostics.txt` plus all non-empty CSV logs.
- **Calibration guide & reading outlier flags**: shows a dismissible `Charge to 100% once` tip on **Health** before your first full-charge reading, flags `>6%` median outliers in **Saved Readings**, and adds dual-cell mismatch and raw-voltage hints on **Hardware & Chip Info**.
- **Unit test expansion**: grew JVM unit tests from 38 to 50 covering voltage normalization, health badges, year-boundary relative dates, font search, weekly comparisons, charger comparison, reading outliers, care insights, throttle detection, dual-cell hints, and readings CSV export.

### Fixed
- **OEM raw voltage bug (e.g. realme Android 16)**: rejects implausible raw `EXTRA_VOLTAGE` values (such as raw Volts `3` displaying as `0.003 V`), continues checking remaining sysfs nodes when earlier files return invalid values, and logs raw voltage values in Diagnostics.
- **Misleading `Like New` health badge**: low-confidence single partial-charge estimates and `>100%` non-direct readings now display **`Preliminary`** (disagreeing methods show **`Mixed`**) with a clearer footer prompt and share card label.
- **Onboarding permissions overhaul**: made **Setup → Permissions** react to `ON_RESUME`, pref updates, and monitor state; checked `NotificationManagerCompat.areNotificationsEnabled()`; handled denied/blocked notifications by routing to App Notification Settings; added live `Unrestricted` / `Set up` battery optimization status with a one-tap system dialog (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) and App Info fallback; updated **All set** and **Advanced Mode** summaries; and added `BackHandler` step navigation.
- **Thread safety & edge conditions**: synchronized repository mutation methods and log writes (`diagLock`), moved backup restore off `Dispatchers.IO`, guarded full-charge readings (`500..30,000 mAh`), made integer-boundary `lb` tracking strictly monotonic, fixed year-boundary `Dec 31 → Jan 1` relative dates, removed unreachable `capRun` code, and renamed `"overnight candidate started"` to `"screen-off candidate started"`.
- **UI & copy polish**: equalized `WeeklySummaryStrip` pill heights, aligned `ReadingsScreen` row spacing and typography, and fixed `"Need 1 more charges"` → `"Need 1 more charge"` on **Care score**.

## [v1.7.0] - 2026-12-29

### Added
- **Live Settings search**: filter settings instantly with a pill search bar, per-setting icons, match count, and a clear empty state.
- **Discharge & overnight CSV exports**: export saved discharge sessions and overnight deep-sleep logs alongside charges from **Settings → Maintenance & data**.
- **Unit test suite**: added 38 JVM unit tests across 8 suites covering health weighting, Care Score, wear regression, charge ETA, updater helpers, ADB validation, CSV escaping, and Settings search.

### Fixed
- **Overnight charging detection in Care Score**: charges starting before midnight (such as 11 PM → 6 AM) are now correctly counted toward overnight charging habits instead of being skipped.
- **Formula-safe CSV exports**: quotes non-numeric cells starting with formula characters (`=`, `+`, `-`, `@`, tab, CR) so spreadsheets open exports safely.
- **Widget ProGuard keep rule**: updated `proguard-rules.pro` from stale `BaseWidget` to `BaseBatteryWidget`.
- **Singular & plural labels**: fixed counts like `1 saved full-charge reading`, `1 night`, `1 charge`, `1 discharge`, `1 app`, and `1 wakelock` across screens.

### Changed
- **Modular codebase splits**: split `Charts.kt` and `SettingsScreens.kt` into focused modules (`ChartMath`, `BatteryGauges`, `SessionCharts`, `TimelineChart`, `TrendCharts`, `SettingsSearch`, `DeviceSettingsScreens`, `SupportSettingsScreens`, `MaintenanceScreen`) and removed dead placeholders.
- **README refresh**: added 4 real device screenshots and aligned privacy wording.

## [v1.6.2] - 2026-12-29

### Changed
- **Redesigned Update & What's New bottom sheets**: replaced the monochrome slab and boxed markdown dump with a cohesive emerald tonal hero card, subtle glow accents, grouped highlight tiles with semantic icons, a clean text-only full-width update button, and a joined `Later` / `Skip vX.Y.Z` split-pill pair.
- **Cleaner release note formatting**: automatically capitalizes highlight descriptions and removes the leftover `Direct self-update` footer text.

### Fixed
- **Stuck update & download race hardening**: added monotonic download tokens so cancelling and restarting never lets a stale attempt overwrite progress or delete the new file, handled HTTP `416` resume edge cases and `Content-Range` totals, switched indeterminate chunked downloads to a live byte readout, kept `Ready` APKs cached on reopen, cleared corrupt `304` cached release JSON, abandoned failed `PackageInstaller` sessions, and auto-recovered stuck `Installing…` states on app resume (after 10s).
- **About screen update tap**: tapping **Updates** while downloading or installing now opens the update sheet so you can view progress or cancel anytime.
- **Health Cell widget 2×2 alignment**: stacked the capacity, rated capacity, and badge rows full-width beneath the cell art + auto-sized health % so numbers no longer clip into ellipses on narrow 2×2 launcher grids.

## [v1.6.1] - 2026-12-29

### Added
- **Optional Shizuku support (no PC needed)**: in **Advanced Mode**, grant the one-time permissions directly via Shizuku so stats keep working even after Shizuku stops. On strict ROMs that block `pm grant`, it automatically falls back to reading `dumpsys batterystats --checkin` over a Shizuku pipe (no Binder 1 MB limit).
- **Direct Shizuku read option**: added **Read stats via Shizuku only** for users who prefer not to change app permission grants.

### Kept
- **PC ADB command & stats file import**: both remain available alongside Shizuku in **Advanced Mode**.

## [v1.6.0] - 2026-12-29

### Added
- **Backup & Restore (JSON) + CSV Export**: save and restore all logs, readings, tests, charger tags, and preferences from **Settings → Maintenance & data**, or export charge sessions as a spreadsheet-ready CSV.
- **Charger & cable tags**: label any live or saved charge (`Wall adapter`, `Fast charger`, `Power bank`, `Car`, `Wireless`, `USB PC`, or custom tags) from the charge session screen.
- **Charging trend chart**: interactive `Peak W` / `Avg W` / `Max temp` bar chart in **History → Charges** with charger-tag filtering and tap-to-inspect details.
- **Background update checks**: `MonitorJob` now checks GitHub Releases every 12 hours when internet is validated (ETag-cached) and notifies you once per new version.
- **App shortcuts**: long-press the app icon to jump straight to `Charge`, `Drain`, `History`, or `Settings`.
- **Temperature unit toggle (°C / °F)**: switch between Celsius and Fahrenheit in **Settings → Appearance** across screens, charts, notifications, widgets, and alerts.
- **Widget theme override & tap-to-refresh**: pick `System`, `Light`, or `Dark` for all home screen widgets in **Settings → Widgets**, sync manually with **Refresh widgets now**, or tap the timestamp on **Battery Dashboard**.

### Changed
- **Refreshed shareable health card**: matches your selected light/dark/AMOLED theme and accent color (or Material You wallpaper accent), and now includes Care Score and wear estimate.
- **Unified History icon badges**: matched all three `This week` pill tile icon badges to the primary tonal container.

## [v1.5.2] - 2026-12-28

### Fixed
- **Active tab re-tap crash**: removed `TopAppBarState.heightOffset` mutation that could crash when tapping the current bottom-nav tab, keeping scroll-to-top safe and smooth.

### Changed
- **Restored clean tab headers**: switched `Health`, `Charge`, `Drain`, and `History` back to the static `PageHeader` layout.
- **Redesigned This week summary**: replaced the flat strip in History → All with 3 grouped pill tiles (`Avg SOT`, `Night /h`, `Charges`) with tinted mini icon badges.
- **Cleaner Health cell benchmark**: removed the `80%` micro-label above the dashed threshold line.

## [v1.5.1] - 2026-12-28

### Fixed
- **In-app updater stalls & stuck progress**: moved downloads onto an app-scoped coroutine so rotation, sheet dismissal, or navigation cannot kill them, stopped blocking the IO loop on the main thread, added `Accept-Encoding: identity` with `15s` read timeouts, and added automatic HTTP `Range` resume retries (`206 Partial Content`) with atomic `.part` → `.apk` promotion.
- **Cancel download & sheet unlock**: added an active **Cancel** button that immediately disconnects a stalled socket, and allowed dismissing the update sheet while downloading.

### Added
- **Live byte progress**: shows downloaded size (`MB / MB`) in the update bottom sheet, **Settings → About**, and **Changelog**.

## [v1.5.0] - 2026-12-28

### Added
- **5 new home screen widgets**: replaced the old widgets with `Battery Pill` (2×1), `Health Cell` (2×2), `Telemetry Strip` (4×1 with thermal tinting), `Battery Dashboard` (4×2 with wavy charging bar), and `Top Drain Apps` (4×2 with share bars). Each tile opens its matching screen directly, with separate light, dark, and dynamic color tokens.
- **Hold-and-drag bottom bar scrubbing**: slide across the floating bottom bar to preview tabs with haptics while keeping the exact capsule design.
- **Re-tap tab to scroll top**: tapping the active tab smoothly scrolls back to the top and expands the header.
- **Post-update What's new sheet**: automatically opens once after updating so highlights are easy to spot.
- **Weekly summary strip**: glanceable `Avg screen on`, `Night drain`, and `Charges` summary in History → All.
- **80% benchmark label**: added a subtle `80%` marker beside the dashed line in the Health cell so it is clearly distinct from your live fill.

### Changed
- **Upgraded charging hero cell**: layered liquid meniscus waves, vertical shimmer, 12 rim-lit wobbling bubbles with pop ripples, and a pulsing bolt halo while charging.
- **Collapsing flexible tab headers**: smooth scrolling title transitions across `Health`, `Charge`, `Drain`, and `History`.
- **Navigation polish**: switched `Drain` to a clearer trending-down icon, switched top-bar Settings to a gear icon, and added a universal back stack across tabs and sub-screens.
- **Updater & Changelog polish**: moved Changelog to **Settings → Changelog**, added ETag caching, remote release dates, a smooth download progress bar, a refresh spinner, and a redesigned update sheet.
- **Instant widget sync**: widgets now update immediately on plug/unplug, level, charging state, or thermal changes instead of waiting for the 15-second throttle.

### Fixed
- **API 36 deprecation cleanup**: switched `AppOpsManager` checks to `checkOpNoThrow` on Android 16+ and upgraded `ModalBottomSheet` state handling.
- **How It's Measured & Drain graph clarity**: matched the hero cell design to Home and sharpened the contrast between the graph title and drag hint.
- **CI release workflow**: upgraded GitHub Actions to current majors.

## [v1.4.1] - 2026-12-28

### Changed
- **Cleaner What's new page**: flattened nested cards into one calm card per version with simple section headers and short readable notes.
- **Settings cleanup**: removed the extra Charge & heat alerts link since alerts live in Charge.

### Added
- **Update notifications**: notifies you once when a new release is out; tap to open the update sheet.
- **Check on every open**: removed the 6-hour wait between automatic update checks.

### Fixed
- **Collapse current version**: tapping the open version card now minimizes it even when no other card is open.

## [v1.4.0] - 2026-12-28

### Changed
- **4-tab layout**: replaced `Health | Usage | Info | Settings` with `Health | Charge | Drain | History`.
- **Charge tab**: live charging speed, ETA, charge curve, cell config, and alerts in one place.
- **Drain tab**: screen-on split, time left, live rates, timeline graph, and breakdown links.
- **History tab**: all charges, discharges, nights, monthly totals, and tests with simple filters.
- **Streamlined Health tab**: removed duplicate overnight row and extra top-bar icon.
- **Settings & Hardware Info**: moved behind the top-right Settings button.

### Added
- **What's new page**: view release notes anytime from Settings → About.
- **Proper back stack**: going back from nested screens returns to the previous page.

### Fixed
- **Today / Yesterday labels**: stay accurate across New Year's Day.
- **Cleanup & lint fixes**: removed dead dialogs and fixed compose warnings.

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
