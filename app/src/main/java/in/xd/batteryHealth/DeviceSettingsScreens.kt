package `in`.xd.batteryHealth

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.app.Activity
import android.content.ContextWrapper
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CalibrationSettingsScreen(repo: AppRepo, onBack: () -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val prefs = repo.prefs
    val s = repo.snapshot
    val autoCap = remember { BatteryReader.readPhoneCapacity(context) }
    var showSettingsHealth by remember { mutableStateOf(false) }
    var showCapacity by remember { mutableStateOf(false) }
    var showLimit by remember { mutableStateOf(false) }

    SubScreen(title = "Calibration", subtitle = "Capacity & comparison inputs", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    "Original capacity", shape,
                    subtitle = if (prefs.designMah > 0) "Manual override" else "Auto-detected from device",
                    value = s.capacityMah?.let { "${Calc.fmtInt(it)} mAh" } ?: "—",
                    icon = Icons.Rounded.BatteryStd,
                    onClick = { showCapacity = true }
                )
                1 -> GroupedActionTile(
                    "Health in Settings", shape,
                    subtitle = "Optional side-by-side comparison",
                    value = if (prefs.settingsPct > 0) "${prefs.settingsPct}%" else "Off",
                    icon = Icons.Rounded.Shield,
                    onClick = { showSettingsHealth = true }
                )
                else -> GroupedActionTile(
                    "Charge limit hint", shape,
                    subtitle = "Label only · reminds you why readings aren't 100%",
                    value = if (prefs.chargeLimit > 0) "${prefs.chargeLimit}%" else "None",
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = { showLimit = true }
                )
            }
        }
        HelpCard("Charge limit hint does not control your charger or alter health math. It simply tells the Health card if you intentionally cap charging (e.g. 80%) so it reminds you to charge to 100% once for a direct fuel-gauge reading.")
    }

    if (showSettingsHealth) {
        NumberDialog(
            title = "Health in Settings",
            label = "System reported %",
            initial = if (prefs.settingsPct > 0) prefs.settingsPct.toString() else "",
            suffix = "%",
            helper = "Optional reference from your phone's Battery settings to compare alongside our reading.",
            minValue = 50,
            maxValue = 100,
            icon = Icons.Rounded.Shield,
            presets = listOf(80, 85, 90, 95),
            clearLabel = if (prefs.settingsPct > 0) "Clear" else null,
            onClear = if (prefs.settingsPct > 0) { { prefs.settingsPct = 0; repo.notifyPrefs() } } else null,
            onConfirm = { v -> prefs.settingsPct = v; repo.notifyPrefs() },
            onDismiss = { showSettingsHealth = false }
        )
    }
    if (showCapacity) {
        NumberDialog(
            title = "Original capacity",
            label = "Rated capacity",
            initial = if (prefs.designMah > 0) prefs.designMah.toString() else (autoCap?.toString() ?: ""),
            suffix = "mAh",
            helper = "Enter the battery capacity printed on your phone's spec sheet.",
            minValue = 500,
            maxValue = 30000,
            icon = Icons.Rounded.BatteryStd,
            presets = listOf(4500, 5000, 5500, 6000),
            presetFormat = { "${it / 1000.0}k".replace(".0k", "k") },
            clearLabel = if (prefs.designMah > 0) "Use auto" else null,
            onClear = if (prefs.designMah > 0) { { prefs.designMah = 0; repo.recompute(); repo.showNotice("Set to auto") } } else null,
            onConfirm = { v -> prefs.designMah = v; repo.recompute(); repo.showNotice("Set to ${Calc.fmtInt(v)} mAh") },
            onDismiss = { showCapacity = false }
        )
    }
    if (showLimit) {
        NumberDialog(
            title = "Charge limit hint",
            label = "Usual stop level",
            initial = if (prefs.chargeLimit > 0) prefs.chargeLimit.toString() else "",
            suffix = "%",
            helper = "Marks partial-charge readings with a subtle reminder when you stop below 100%.",
            minValue = 50,
            maxValue = 99,
            icon = Icons.Rounded.BatteryChargingFull,
            presets = listOf(75, 80, 85, 90),
            clearLabel = if (prefs.chargeLimit > 0) "No limit" else null,
            onClear = if (prefs.chargeLimit > 0) { { prefs.chargeLimit = 0; repo.notifyPrefs() } } else null,
            onConfirm = { v -> prefs.chargeLimit = v; repo.notifyPrefs() },
            onDismiss = { showLimit = false }
        )
    }
}

@Composable
fun MonitoringHubScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val prefs = repo.prefs
    var showHideNotif by remember { mutableStateOf(false) }

    SubScreen(title = "Monitoring", subtitle = "Background tracking & overnight", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile("Battery Monitor", shape, subtitle = "Foreground service & reboot recovery", value = if (prefs.monitor) "On" else "Off", icon = Icons.Rounded.MonitorHeart, onClick = { open("settings_monitor") })
                1 -> GroupedActionTile("Notification style", shape, subtitle = "Preview Live, Quiet, or Hidden", value = when (prefs.hideNotif) { 1 -> "Quiet"; 2 -> "Hidden"; else -> "Live" }, icon = Icons.Rounded.Notifications, onClick = { showHideNotif = true })
                else -> GroupedActionTile("Usage access", shape, subtitle = "Exact per-app screen-on time", value = if (UsageReader.hasAccess(context)) "Allowed" else "Off", icon = Icons.Rounded.Schedule, onClick = { openUsageAccess(context) })
            }
        }
        SectionLabel("Overnight Drain")
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile("Overnight detection", shape, subtitle = "Always on · logs 3+ h sleep overlapping night (e.g. 9 PM → 10 AM)", value = "Always on", valueColor = MaterialTheme.colorScheme.primary, icon = Icons.Rounded.Bedtime, showChevron = false)
                1 -> GroupedToggleTile("Morning summary", shape, prefs.nightNotify, { prefs.nightNotify = it; repo.notifyPrefs() }, subtitle = "Notify drain rate on wake", icon = Icons.Rounded.Notifications)
                else -> GroupedActionTile("Overnight details", shape, subtitle = "Chart, history & manual test", icon = Icons.Rounded.Bedtime, onClick = { open("overnight") })
            }
        }
        HelpCard("Overnight drain tracking is mandatory while Battery Monitor runs so sleep sessions and morning notifications are never missed.")
    }

    if (showHideNotif) {
        ChoiceDialog(
            title = "Notification style",
            subtitle = "Changes apply immediately so you can preview them.",
            options = listOf("Live · concise single line", "Quiet · minimal status line", "Hidden · monitor keeps running"),
            selectedIndex = prefs.hideNotif.coerceIn(0, 2),
            onSelect = { idx ->
                prefs.hideNotif = idx
                if (prefs.monitor) MonitorJob.refreshMonitor(context)
                repo.notifyPrefs()
            },
            onDismiss = { showHideNotif = false },
            dismissOnSelect = false
        )
    }
}

fun openUsageAccess(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun openAppNotificationSettings(context: Context) {
    val opened = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
    if (!opened) openAppBatterySettings(context)
}

fun openAppBatterySettings(context: Context, preferDirectDialog: Boolean = false) {
    if (preferDirectDialog && !isIgnoringBatteryOptimizations(context)) {
        val dialogOpened = runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (dialogOpened) return
    }
    val opened = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
    if (!opened) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

fun isIgnoringBatteryOptimizations(context: Context): Boolean = try {
    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
} catch (_: Throwable) { false }

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun MonitorSettingsScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val prefs = repo.prefs
    val notif = remember(resumeTick, repo.prefsVersion, repo.uiVersion) { Notifications.hasPermission(context) }
    val batteryFree = remember(resumeTick, repo.uiVersion) { isIgnoringBatteryOptimizations(context) }
    var notifBlocked by remember { mutableStateOf(false) }
    var notifLaunchMs by remember { mutableStateOf(0L) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        resumeTick++
        val elapsed = android.os.SystemClock.elapsedRealtime() - notifLaunchMs
        if (granted) {
            notifBlocked = false
            if (repo.prefs.monitor) MonitorJob.refreshMonitor(context)
            repo.showNotice("Notifications allowed")
        } else {
            val canAskAgain = activity != null &&
                Build.VERSION.SDK_INT >= 33 &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            if (!canAskAgain) {
                notifBlocked = true
                if (elapsed < 250L) openAppNotificationSettings(context)
                else repo.showNotice("Notifications blocked — tap again to open Settings")
            }
        }
        repo.notifyPrefs()
    }

    SubScreen(title = "Battery Monitor", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero(
            container = if (prefs.monitor) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (prefs.monitor) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        ) {
            Text(if (prefs.monitor) "ACTIVE" else "PAUSED", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(if (prefs.monitor) "Tracking in background" else "Enable Battery Monitor", style = MaterialTheme.typography.headlineSmall)
            Text("Logs sessions, screen-on time, deep sleep, overnight drain & alerts.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                if (prefs.monitor) "Turn off monitor" else "Turn on monitor",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (prefs.monitor) {
                        repo.setMonitor(false)
                        repo.showNotice("Monitor turned off")
                    } else {
                        repo.setMonitor(true)
                        if (!notif && Build.VERSION.SDK_INT >= 33 && !notifBlocked) {
                            notifLaunchMs = android.os.SystemClock.elapsedRealtime()
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        repo.showNotice("Monitor turned on")
                    }
                }
            )
        }

        SectionLabel("Notification format")
        ExpressiveSegmentedTabs(
            options = listOf("Live", "Quiet", "Hidden"),
            selectedIndex = prefs.hideNotif.coerceIn(0, 2),
            onSelect = { idx ->
                prefs.hideNotif = idx
                if (prefs.monitor) MonitorJob.refreshMonitor(context)
                repo.notifyPrefs()
            }
        )
        HelpCard("Live shows % icon, watts, Full In ETA, temp, and screen-on drain since unplug — in a concise single line.")

        SectionLabel("Permissions & Reliability")
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    "Notifications", shape,
                    subtitle = when {
                        notif -> "Allowed · tap to manage categories"
                        Build.VERSION.SDK_INT < 33 || notifBlocked -> "Blocked · tap to enable in Settings"
                        else -> "Required for alerts & live status"
                    },
                    value = if (notif) "OK" else if (Build.VERSION.SDK_INT < 33 || notifBlocked) "Settings" else "Grant",
                    icon = Icons.Rounded.Notifications,
                    onClick = {
                        when {
                            notif || Build.VERSION.SDK_INT < 33 || notifBlocked -> openAppNotificationSettings(context)
                            else -> {
                                notifLaunchMs = android.os.SystemClock.elapsedRealtime()
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }
                )
                1 -> GroupedActionTile(
                    "Battery optimization", shape,
                    subtitle = if (batteryFree) "Unrestricted" else "Set Unrestricted to keep logging overnight",
                    value = if (batteryFree) "OK" else "Open",
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = { openAppBatterySettings(context, preferDirectDialog = !batteryFree) }
                )
                else -> GroupedActionTile(
                    "Channel settings", shape,
                    subtitle = "Customize or hide notification categories",
                    icon = Icons.Rounded.Info,
                    onClick = { openAppNotificationSettings(context) }
                )
            }
        }

        val oemGuide = remember { OemPowerGuide.guideFor(Build.MANUFACTURER) }
        val monitorHealth = remember(repo.monitorEvents, repo.uiVersion) { OemPowerGuide.computeMonitorHealth(repo.monitorEvents) }
        SectionLabel("Monitor health & OEM tips")
        AppCard {
            val uptimeText = monitorHealth.uptimePct?.let { "${Calc.fmtNumber(it, 1)}% uptime (7d)" } ?: "Collecting uptime…"
            val killText = if (monitorHealth.killCount7d > 0) {
                "${Calc.plural(monitorHealth.killCount7d, "system kill")} detected"
            } else {
                "No unexpected stops detected"
            }
            Text(oemGuide.brandTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(
                "$uptimeText · $killText",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = if (monitorHealth.killCount7d > 0) batteryColors.caution else batteryColors.healthy
            )
            Spacer(Modifier.height(8.dp))
            oemGuide.steps.forEachIndexed { idx, step ->
                Text(
                    "${idx + 1}. $step",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (idx < oemGuide.steps.lastIndex) Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(10.dp))
            TonalButton("Open App info", onClick = { openAppBatterySettings(context) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun WidgetsHelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { AppRepo.get(context) }
    val widgets = listOf(
        Triple("Battery Pill", "2×1 · Live ring gauge, status & ETA or time left", BatteryPillWidget::class.java),
        Triple("Health Cell", "2×2 · Cell gauge, 80% benchmark & mAh capacity", HealthCellWidget::class.java),
        Triple("Telemetry Strip", "4×1 · Quick-tap level, power, temp & time pills", TelemetryStripWidget::class.java),
        Triple("Battery Dashboard", "4×2 · Health, screen on & ETA or Care score", BatteryDashboardWidget::class.java),
        Triple("Top Drain Apps", "4×2 · Top 3 apps with share bars (Advanced Mode)", TopAppsWidget::class.java)
    )
    SubScreen(title = "Widgets", subtitle = "Material 3 Expressive · Dynamic color", onBack = onBack) {
        repo.prefsVersion
        Spacer(Modifier.height(6.dp))
        SectionLabel("Theme")
        ExpressiveSegmentedTabs(
            options = listOf("System", "Light", "Dark"),
            selectedIndex = repo.prefs.widgetTheme.coerceIn(0, 2),
            onSelect = {
                repo.setWidgetTheme(it)
                repo.showNotice(
                    when (it) {
                        1 -> "Widgets set to Light"
                        2 -> "Widgets set to Dark"
                        else -> "Widgets follow system theme"
                    }
                )
            }
        )
        Spacer(Modifier.height(10.dp))
        GroupedContainer(1) { _, shape ->
            GroupedActionTile(
                title = "Refresh widgets now",
                subtitle = "Also updates on plug, level & heat changes",
                value = "Sync",
                valueColor = MaterialTheme.colorScheme.primary,
                icon = Icons.Rounded.Refresh,
                shape = shape,
                onClick = {
                    repo.tick()
                    runCatching { WidgetUpdater.updateAll(context) }
                    repo.showNotice("Widgets refreshed")
                }
            )
        }
        SectionLabel("Add to home screen")
        GroupedContainer(widgets.size) { i, shape ->
            val (name, desc, cls) = widgets[i]
            GroupedActionTile(
                name, shape,
                subtitle = desc,
                value = "Add",
                valueColor = MaterialTheme.colorScheme.primary,
                icon = Icons.Rounded.Widgets,
                onClick = {
                    runCatching {
                        val ok = android.appwidget.AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, cls), null, null)
                        if (!ok) android.widget.Toast.makeText(context, "Long-press home screen → Widgets → Battery Health", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            )
        }
    }
}
