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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal data class SettingsSearchEntry(
    val title: String,
    val subtitle: String,
    val keywords: String,
    val route: String
)

internal fun settingsSearchCatalog(): List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry("Theme & appearance", "System, Light, Dark, Dynamic color, AMOLED, accent", "theme dark light amoled black wallpaper dynamic color accent bottom bar labels", "settings_appearance_top"),
    SettingsSearchEntry("Temperature unit (°C / °F)", "Switch between Celsius and Fahrenheit across screens", "fahrenheit celsius temp unit degrees", "settings_appearance_top"),
    SettingsSearchEntry("Hardware & chip info", "Fuel gauge, voltage, current & specs", "hardware chip gauge voltage current specs model", "info"),
    SettingsSearchEntry("Calibration & inputs", "Capacity, Settings % & charge limit hint", "calibration design capacity mah settings pct charge limit cells dual single", "settings_calibration"),
    SettingsSearchEntry("Monitoring & overnight", "Style, usage access & night detection", "monitor background notification live quiet hidden usage access overnight sleep", "settings_monitoring"),
    SettingsSearchEntry("Advanced Mode", "Per-app drain via Shizuku, ADB, or file", "advanced adb shizuku batterystats dumpsys wakelocks apps permission", "advanced"),
    SettingsSearchEntry("Home screen widgets", "5 Material 3 Expressive widgets & theme", "widget pill health cell strip dashboard top apps theme light dark refresh", "settings_widgets"),
    SettingsSearchEntry("Changelog", "Version history & release notes", "changelog whats new release notes history", "whats_new"),
    SettingsSearchEntry("About Battery Health", "Updates, version & developer info", "about version update github release download developer", "settings_about"),
    SettingsSearchEntry("Diagnostics & device", "Logs, device info & calibration checks", "diagnostics logs device model debug bug", "settings_diagnostics"),
    SettingsSearchEntry("Maintenance & data", "Backup JSON, restore, export CSV & reset", "maintenance backup restore json export csv charges discharges overnight clear reset", "settings_maintenance"),
)

internal fun filterSettingsEntries(query: String, catalog: List<SettingsSearchEntry> = settingsSearchCatalog()): List<SettingsSearchEntry> {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    return catalog.filter { entry ->
        val haystack = "${entry.title} ${entry.subtitle} ${entry.keywords}".lowercase()
        tokens.all { haystack.contains(it) }
    }
}

internal fun settingsSearchIcon(entry: SettingsSearchEntry): ImageVector = when (entry.route) {
    "settings_appearance_top" -> if (entry.title.startsWith("Temperature")) Icons.Rounded.Thermostat else Icons.Rounded.Widgets
    "info" -> Icons.Rounded.Memory
    "settings_calibration" -> Icons.Rounded.BatteryStd
    "settings_monitoring" -> Icons.Rounded.Notifications
    "advanced" -> Icons.Rounded.Terminal
    "settings_widgets" -> Icons.Rounded.Widgets
    "whats_new" -> Icons.Rounded.NewReleases
    "settings_about" -> Icons.Rounded.Info
    "settings_diagnostics" -> Icons.Rounded.BugReport
    "settings_maintenance" -> Icons.Rounded.RestartAlt
    else -> Icons.Rounded.Search
}

@Composable
fun SettingsScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val prefs = repo.prefs
    val s = repo.snapshot
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (prefs.themeMode) { 1 -> false; 2 -> true; else -> systemDark }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searching = searchQuery.isNotBlank()
    val searchResults = remember(searchQuery) { filterSettingsEntries(searchQuery) }

    SubScreen(title = "Settings", subtitle = "On-device · local-first", onBack = onBack) {
        Spacer(Modifier.height(6.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search settings, backup, Shizuku…", style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { searchQuery = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            } else null,
            singleLine = true,
            shape = PillShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        )

        if (searching) {
            SectionLabel(if (searchResults.isEmpty()) "No matches" else "${searchResults.size} ${if (searchResults.size == 1) "match" else "matches"}")
            if (searchResults.isEmpty()) {
                AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(18.dp)) {
                    Text(
                        "No settings found for \"${searchQuery.trim()}\"",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Try searching for theme, Shizuku, backup, CSV, widgets, or updates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                GroupedContainer(searchResults.size) { i, shape ->
                    val item = searchResults[i]
                    GroupedActionTile(
                        title = item.title,
                        shape = shape,
                        subtitle = item.subtitle,
                        icon = settingsSearchIcon(item),
                        onClick = {
                            if (item.route == "settings_appearance_top") searchQuery = ""
                            else open(item.route)
                        }
                    )
                }
            }
            return@SubScreen
        }

        // Redesigned Monitor Status Hero Banner
        val usageOk = remember(repo.uiVersion) { UsageReader.hasAccess(context) }
        val notifStyle = when (prefs.hideNotif) { 1 -> "Quiet"; 2 -> "Hidden"; else -> "Live" }
        AppHero(
            modifier = Modifier.staggeredEnter(0),
            container = if (prefs.monitor) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (prefs.monitor) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            accentGlow = if (prefs.monitor) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f) else Color.Transparent,
            onClick = { open("settings_monitor") }
        ) {
            val ink = if (prefs.monitor) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            val subInk = if (prefs.monitor) ink.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (prefs.monitor) {
                    PulseDot(ink, active = true, size = 7.dp)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    "BACKGROUND MONITOR",
                    style = MaterialTheme.typography.labelMedium,
                    color = subInk,
                    letterSpacing = 1.0.sp,
                    modifier = Modifier.weight(1f)
                )
                Pill(
                    text = if (prefs.monitor) "Active" else "Paused",
                    container = ink.copy(alpha = if (prefs.monitor) 0.14f else 0.10f),
                    content = ink
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ink.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MonitorHeart, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (prefs.monitor) "Monitor active" else "Monitor paused",
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansDisplay),
                        fontWeight = FontWeight.Bold,
                        color = ink
                    )
                    Text(
                        if (prefs.monitor) "${Build.MODEL} · ${repo.health.healthPct?.let { "${it.roundToInt()}% health" } ?: "${s.level ?: "—"}% now"}"
                        else "Tap to enable logging, overnight & alerts",
                        style = MaterialTheme.typography.bodySmall,
                        color = subInk,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ink.copy(alpha = 0.09f))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text("Notification · $notifStyle", style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ink.copy(alpha = 0.09f))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text("Usage access · ${if (usageOk) "On" else "Off"}", style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
                }
            }
        }

        // Clean orthogonal Appearance configuration: Light/Dark/System · Dynamic color · AMOLED pure black · Accent · Nav labels
        SectionLabel("Appearance")
        ExpressiveSegmentedTabs(
            options = listOf("System", "Light", "Dark"),
            selectedIndex = prefs.themeMode.coerceIn(0, 2),
            onSelect = {
                prefs.themeMode = it
                repo.notifyTheme()
            },
            modifier = Modifier.staggeredEnter(1)
        )
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().staggeredEnter(1), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val dynamicSupported = Build.VERSION.SDK_INT >= 31
            val showAccentPicker = !prefs.dynamicColor || !dynamicSupported
            val itemCount = 4 + if (showAccentPicker) 1 else 0
            var idx = 0
            if (dynamicSupported) {
                GroupedToggleTile(
                    title = "Dynamic color",
                    subtitle = "Match colors to your wallpaper",
                    shape = groupedItemShape(idx++, itemCount),
                    checked = prefs.dynamicColor,
                    onCheckedChange = {
                        prefs.dynamicColor = it
                        repo.notifyTheme()
                    },
                    icon = Icons.Rounded.Widgets
                )
            }
            if (showAccentPicker) {
                AccentPresetRow(
                    selected = prefs.accentPreset,
                    shape = groupedItemShape(idx++, itemCount),
                    onSelect = {
                        prefs.accentPreset = it
                        repo.notifyTheme()
                    }
                )
            }
            GroupedToggleTile(
                title = "AMOLED pure black",
                subtitle = if (effectiveDark) "True black background, keeps your accent" else "Applies when Dark mode is active",
                shape = groupedItemShape(idx++, itemCount),
                checked = prefs.amoledDark,
                onCheckedChange = {
                    prefs.amoledDark = it
                    repo.notifyTheme()
                },
                icon = Icons.Rounded.Bedtime
            )
            GroupedToggleTile(
                title = "Bottom bar labels",
                subtitle = if (prefs.showNavLabels) "Show tab names under icons" else "Icon-only floating pill",
                shape = groupedItemShape(idx++, itemCount),
                checked = prefs.showNavLabels,
                onCheckedChange = {
                    prefs.showNavLabels = it
                    repo.notifyPrefs()
                },
                icon = Icons.AutoMirrored.Rounded.Label
            )
            GroupedToggleTile(
                title = "Use Fahrenheit (°F)",
                subtitle = if (prefs.useFahrenheit) "Showing temperatures in °F" else "Showing temperatures in °C",
                shape = groupedItemShape(idx, itemCount),
                checked = prefs.useFahrenheit,
                onCheckedChange = { repo.setFahrenheit(it) },
                icon = Icons.Rounded.Thermostat
            )
        }

        // Streamlined sub-page hubs (alerts live exclusively in Charge tab)
        SectionLabel("Battery & Monitoring")
        GroupedContainer(4, modifier = Modifier.staggeredEnter(2)) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    "Hardware & chip info", shape,
                    subtitle = "Fuel gauge, voltage, current & specs",
                    icon = Icons.Rounded.Memory,
                    onClick = { open("info") }
                )
                1 -> GroupedActionTile(
                    "Calibration & inputs", shape,
                    subtitle = "Capacity, Settings % & charge limit hint",
                    value = s.capacityMah?.let { "${Calc.fmtInt(it)} mAh" },
                    icon = Icons.Rounded.BatteryStd,
                    onClick = { open("settings_calibration") }
                )
                2 -> GroupedActionTile(
                    "Monitoring & overnight", shape,
                    subtitle = "Style, usage access & night detection",
                    value = when (prefs.hideNotif) { 1 -> "Quiet"; 2 -> "Hidden"; else -> "Live" },
                    icon = Icons.Rounded.Notifications,
                    onClick = { open("settings_monitoring") }
                )
                else -> GroupedActionTile(
                    "Advanced Mode", shape,
                    subtitle = repo.advancedStats?.source ?: "Per-app drain via ADB or file",
                    value = if (repo.advancedStats != null) "On" else "Off",
                    icon = Icons.Rounded.Terminal,
                    onClick = { open("advanced") }
                )
            }
        }

        SectionLabel("App")
        GroupedContainer(5, modifier = Modifier.staggeredEnter(3)) { i, shape ->
            when (i) {
                0 -> GroupedActionTile("Home screen widgets", shape, subtitle = "5 Material 3 Expressive widgets", icon = Icons.Rounded.Widgets, onClick = { open("settings_widgets") })
                1 -> GroupedActionTile("Changelog", shape, subtitle = "Version history · v${AppUpdater.currentVersion(context)}", icon = Icons.Rounded.NewReleases, onClick = { open("whats_new") })
                2 -> GroupedActionTile("About Battery Health", shape, subtitle = "v${AppUpdater.currentVersion(context)} · Updates & developer", icon = Icons.Rounded.Info, iconBg = MaterialTheme.colorScheme.primaryContainer, iconTint = MaterialTheme.colorScheme.onPrimaryContainer, onClick = { open("settings_about") })
                3 -> GroupedActionTile("Diagnostics & device", shape, subtitle = "${Build.MODEL} · Logs & calibration", icon = Icons.Rounded.BugReport, onClick = { open("settings_diagnostics") })
                else -> GroupedActionTile("Maintenance & data", shape, subtitle = "Backup, export CSV, clear data", icon = Icons.Rounded.RestartAlt, iconBg = MaterialTheme.colorScheme.surfaceContainerHighest, iconTint = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { open("settings_maintenance") })
            }
        }
    }
}

@Composable
private fun AccentPresetRow(selected: Int, shape: androidx.compose.ui.graphics.Shape, onSelect: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text("Accent color", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AccentPreset.entries.forEach { preset ->
                val isSel = selected == preset.id
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(preset.id)
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(preset.swatch)
                            .border(
                                width = if (isSel) 2.5.dp else 0.dp,
                                color = if (isSel) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSel) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        preset.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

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

@Composable
fun MonitorSettingsScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val prefs = repo.prefs
    val notif = Notifications.hasPermission(context)
    val batteryFree = remember(repo.uiVersion) {
        try {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Throwable) { false }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { repo.notifyPrefs() }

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
                        if (!notif && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        repo.setMonitor(true)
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
                    subtitle = if (notif) "Allowed" else "Required for alerts & live status",
                    value = if (notif) "OK" else "Grant",
                    icon = Icons.Rounded.Notifications,
                    onClick = { if (!notif && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                )
                1 -> GroupedActionTile(
                    "Battery optimization", shape,
                    subtitle = if (batteryFree) "Unrestricted" else "Set Unrestricted to keep logging overnight",
                    value = if (batteryFree) "OK" else "Open",
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                )
                else -> GroupedActionTile(
                    "Channel settings", shape,
                    subtitle = "Customize or hide notification categories",
                    icon = Icons.Rounded.Info,
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                )
            }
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

@Composable
fun FeedbackScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    val topics = listOf("Bug or crash", "Wrong reading", "Feature idea", "Design", "Other")
    var topic by rememberSaveable { mutableIntStateOf(0) }
    var message by rememberSaveable { mutableStateOf("") }
    var includeDetails by rememberSaveable { mutableStateOf(true) }
    var showTopics by remember { mutableStateOf(false) }

    SubScreen(title = "Feedback", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        GroupedContainer(1) { _, shape ->
            GroupedActionTile("Topic", shape, value = topics[topic], onClick = { showTopics = true })
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = message, onValueChange = { message = it.take(3500) },
            placeholder = { Text("Describe what happened…") },
            modifier = Modifier.fillMaxWidth().height(140.dp),
            shape = RoundedCornerShape(22.dp)
        )
        Spacer(Modifier.height(10.dp))
        GroupedContainer(1) { _, shape ->
            GroupedToggleTile("Include device snapshot", shape, includeDetails, { includeDetails = it }, subtitle = "Model, Android version & battery readings")
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Open GitHub Issue", modifier = Modifier.fillMaxWidth(), onClick = {
            val url = Sharing.feedbackUrl(context, repo, topics[topic], message, includeDetails)
            if (!Sharing.openUrl(context, url)) {
                Sharing.copy(context, "feedback", Sharing.feedbackText(context, repo, topics[topic], message, includeDetails))
                repo.showNotice("Copied to clipboard")
            }
        })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton("Share text", { runCatching { Sharing.shareText(context, Sharing.feedbackText(context, repo, topics[topic], message, includeDetails)) } }, Modifier.weight(1f))
            TonalButton("Copy", { Sharing.copy(context, "feedback", Sharing.feedbackText(context, repo, topics[topic], message, includeDetails)); repo.showNotice("Copied") }, Modifier.weight(1f))
        }
    }
    if (showTopics) ChoiceDialog("Topic", topics, topic, { topic = it }, { showTopics = false })
}

@Composable
fun DiagnosticsScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val prefs = repo.prefs
    val text = remember(repo.uiVersion) { repo.buildDiagnostics() }

    SubScreen(title = "Diagnostics", subtitle = "${Build.MODEL} · Android ${Build.VERSION.RELEASE}", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Share file", icon = Icons.Rounded.Share, modifier = Modifier.weight(1f), onClick = {
                runCatching { Sharing.shareFile(context, repo.writeDiagnosticsFile(), "text/plain", "Diagnostics") }
            })
            TonalButton("Copy", icon = Icons.Rounded.ContentCopy, modifier = Modifier.weight(1f), onClick = {
                Sharing.copy(context, "diagnostics", text); repo.showNotice("Copied")
            })
        }
        SectionLabel("Calibration & info")
        GroupedContainer(4) { i, shape ->
            when (i) {
                0 -> GroupedToggleTile("Raw current in µA", shape, prefs.currentMicro, { prefs.currentMicro = it; repo.bump() }, subtitle = "Divide driver value by 1000")
                1 -> GroupedToggleTile("Flip current sign", shape, prefs.currentInverted, { prefs.currentInverted = it; repo.bump() }, subtitle = "Multiply by −1 if charging reads negative")
                2 -> GroupedActionTile("How it's measured", shape, subtitle = "Health methods & weights", icon = Icons.Rounded.Shield, onClick = { open("how") })
                else -> GroupedActionTile("Phone & device info", shape, subtitle = "${Build.MANUFACTURER} ${Build.MODEL}", icon = Icons.Rounded.Smartphone, onClick = { open("settings_info") })
            }
        }
        SectionLabel("Snapshot")
        AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(14.dp)) {
            Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVer = remember { AppUpdater.currentVersion(context) }
    val currentCode = remember { AppUpdater.currentVersionCode(context) }
    val updateState = AppUpdater.updateState

    fun triggerUpdateAction() {
        when (updateState) {
            is UpdateState.Available, is UpdateState.Ready, is UpdateState.Downloading, is UpdateState.Installing -> {
                AppUpdater.showSheet = true
            }
            else -> {
                AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = true)
            }
        }
    }

    SubScreen(title = "About", subtitle = "Battery Health & developer", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveShapeBadge(
                    shape = PolarShape.Cookie,
                    bgColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    fgColor = MaterialTheme.colorScheme.primaryContainer,
                    size = 64.dp,
                    icon = Icons.Rounded.Bolt,
                    iconFraction = 0.5f
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Battery Health",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = GoogleSansDisplay, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Version $currentVer ($currentCode)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Honest, local-first battery health and usage monitor reading Android's fuel gauge and power-supply stats directly on-device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Kotlin", MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), MaterialTheme.colorScheme.onPrimaryContainer)
                Pill("Compose", MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), MaterialTheme.colorScheme.onPrimaryContainer)
                Pill("Local Data", MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }

        SectionLabel("About the app")
        val updateSubtitle = when (val st = updateState) {
            UpdateState.Idle -> "Tap to check GitHub releases"
            UpdateState.Checking -> "Checking GitHub…"
            is UpdateState.UpToDate -> "You're up to date (v${st.currentVersion})"
            is UpdateState.Available -> "${st.info.tag} available · tap to view changelog"
            is UpdateState.Downloading -> {
                if (st.totalBytes > 0L) {
                    "Downloading ${st.info.tag} · ${(st.progress * 100).roundToInt()}% · ${AppUpdater.formatBytes(st.downloadedBytes)} / ${AppUpdater.formatBytes(st.totalBytes)}"
                } else {
                    val b = AppUpdater.formatBytes(st.downloadedBytes)
                    if (b.isNotEmpty()) "Downloading ${st.info.tag} · $b" else "Downloading ${st.info.tag}…"
                }
            }
            is UpdateState.Ready -> "Ready to install ${st.info.tag} · tap to install"
            is UpdateState.Installing -> "Installing ${st.info.tag}…"
            is UpdateState.Error -> "${st.message} · tap to retry"
        }
        val updateValue = when (updateState) {
            UpdateState.Idle -> "Check"
            UpdateState.Checking -> "…"
            is UpdateState.UpToDate -> "Latest"
            is UpdateState.Available -> "View"
            is UpdateState.Downloading -> null
            is UpdateState.Ready -> "Install"
            is UpdateState.Installing -> null
            is UpdateState.Error -> "Retry"
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val isDownloading = updateState is UpdateState.Downloading
            val isInstalling = updateState is UpdateState.Installing
            GroupedActionTile(
                "Updates",
                shape = groupedItemShape(0, 3, openBottom = isDownloading || isInstalling),
                subtitle = updateSubtitle,
                value = updateValue,
                valueColor = if (updateState is UpdateState.Available || updateState is UpdateState.Ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Rounded.SystemUpdate,
                iconBg = if (updateState is UpdateState.Available || updateState is UpdateState.Ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                iconTint = if (updateState is UpdateState.Available || updateState is UpdateState.Ready) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = ::triggerUpdateAction
            )
            androidx.compose.animation.AnimatedVisibility(visible = isDownloading || isInstalling) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(groupedItemShape(0, 3, openTop = true))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                ) {
                    if (updateState is UpdateState.Downloading && updateState.totalBytes > 0L) {
                        val smoothP = smoothDownloadProgress(updateState.progress)
                        LinearWavyProgressIndicator(
                            progress = { smoothP },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer,
                            amplitude = { 0.85f },
                            wavelength = 28.dp
                        )
                    } else {
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    }
                }
            }
            GroupedActionTile(
                "Source code",
                shape = groupedItemShape(1, 3),
                subtitle = "github.com/naveenxd/BatteryHealth",
                icon = Icons.Rounded.Code,
                onClick = { Sharing.openUrl(context, "https://github.com/naveenxd/BatteryHealth") }
            )
            GroupedActionTile(
                "Releases",
                shape = groupedItemShape(2, 3),
                subtitle = "Open GitHub releases page",
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = { Sharing.openUrl(context, "https://github.com/naveenxd/BatteryHealth/releases") }
            )
        }

        SectionLabel("About the developer")
        AppCard(padding = PaddingValues(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveShapeBadge(
                    shape = PolarShape.Sunny,
                    bgColor = MaterialTheme.colorScheme.primary,
                    fgColor = MaterialTheme.colorScheme.onPrimary,
                    size = 56.dp,
                    labelText = "N"
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Naveen.xD",
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansDisplay, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Full Stack & Mobile Developer",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Crafting high-performance web apps, native Android applications, and open-source tools with Vue, Flutter, Go, and Python.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        GroupedContainer(2) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    "Portfolio", shape,
                    subtitle = "nxd.devh.in",
                    icon = Icons.Rounded.Language,
                    onClick = { Sharing.openUrl(context, "https://nxd.devh.in") }
                )
                else -> GroupedActionTile(
                    "GitHub", shape,
                    subtitle = "github.com/naveenxd",
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    onClick = { Sharing.openUrl(context, "https://github.com/naveenxd") }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        GroupedContainer(1) { _, shape ->
            GroupedActionTile(
                "Send feedback", shape,
                subtitle = "Report a bug or suggest a feature",
                icon = Icons.Rounded.Feedback,
                onClick = { open("settings_feedback") }
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Battery data stays on your device. Internet is used only when you check GitHub for updates.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

@Composable
fun PhoneInfoScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    SubScreen(title = "Phone & App Info", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero {
            Text("BATTERY HEALTH", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp)
            Text("v${AppUpdater.currentVersion(context)} (${AppUpdater.currentVersionCode(context)})", style = MaterialTheme.typography.headlineMedium)
            Text("${context.packageName} · Local data · No ads", style = MaterialTheme.typography.bodySmall)
        }
        SectionLabel("Device")
        val rows = listOf(
            "Manufacturer" to Build.MANUFACTURER,
            "Model" to Build.MODEL,
            "Android" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            "Build" to Build.DISPLAY,
            "Security patch" to Build.VERSION.SECURITY_PATCH,
            "ABIs" to Build.SUPPORTED_ABIS.joinToString(", ")
        )
        GroupedContainer(rows.size) { i, shape ->
            GroupedActionTile(rows[i].first, shape, value = rows[i].second.ifBlank { "—" }, showChevron = false)
        }
    }
}

@Composable
fun MaintenanceScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = repo.prefs
    var pending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showResetAll by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<JSONObject, BackupSummary>?>(null) }
    var dataBusy by remember { mutableStateOf(false) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dataBusy = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val json = BackupManager.exportJson(context, repo)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open file for writing.")
                }
            }
            dataBusy = false
            res.onSuccess { repo.showNotice("Backup saved") }
                .onFailure { repo.showNotice(it.message ?: "Could not save backup") }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dataBusy = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Could not read file.")
                    BackupManager.inspectJson(text).getOrThrow()
                }
            }
            dataBusy = false
            res.onSuccess { pendingRestore = it }
                .onFailure { repo.showNotice(it.message ?: "Invalid backup file") }
        }
    }

    val actions: List<Triple<String, String, () -> Unit>> = listOf(
        Triple("Clear full-charge readings", "${repo.readings.size} saved") { prefs.readings = ""; repo.reloadFromPrefs(); repo.showNotice("Readings cleared") },
        Triple("Clear charge sessions", "${repo.sessions.size} saved") { repo.clearSessionsOnly(); repo.showNotice("Sessions cleared") },
        Triple("Clear discharge history", "${repo.discharges.size} saved") {
            prefs.discharges = "[]"; prefs.activeDischarge = null; prefs.lastDischarge = null
            prefs.dischargePoints = "[]"; prefs.lastDischargePoints = "[]"; prefs.timelinePoints = "[]"
            repo.reloadFromPrefs(); repo.showNotice("History cleared")
        },
        Triple("Clear test results", "${repo.capResults.size + repo.lifeResults.size} saved") {
            prefs.capResults = "[]"; prefs.capRun = null; prefs.lifeResults = "[]"; prefs.lifeStart = 0L; prefs.brightSaved = false
            repo.reloadFromPrefs(); repo.showNotice("Tests cleared")
        },
        Triple("Clear overnight data", Calc.plural(repo.nights.size, "night")) {
            prefs.nights = "[]"; prefs.nightCand = null; prefs.drainStart = 0L
            repo.reloadFromPrefs(); repo.showNotice("Overnight cleared")
        },
        Triple("Clear share cache", "Temp images & logs") {
            java.io.File(context.cacheDir, "share").listFiles()?.forEach { it.delete() }
            prefs.diagLog = ""; repo.showNotice("Cache cleared")
        }
    )

    SubScreen(title = "Maintenance & Data", subtitle = "Backup, export CSV & reset", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        SectionLabel("Backup & export")
        GroupedContainer(5) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    title = "Save JSON backup",
                    shape = shape,
                    subtitle = "All logs, readings, tests & preferences",
                    value = if (dataBusy) "Busy…" else "Save",
                    icon = Icons.Rounded.Save,
                    onClick = {
                        if (!dataBusy) runCatching { saveBackupLauncher.launch(BackupManager.defaultBackupFilename()) }
                    }
                )
                1 -> GroupedActionTile(
                    title = "Restore JSON backup",
                    shape = shape,
                    subtitle = "Replaces saved logs with a backup file",
                    value = "Open",
                    icon = Icons.Rounded.Download,
                    onClick = {
                        if (!dataBusy) runCatching { openBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }
                    }
                )
                2 -> GroupedActionTile(
                    title = "Export charges CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.sessions.size, "saved charge")} with tags & power",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.sessions.isEmpty()) {
                            repo.showNotice("No charge sessions to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportSessionsCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export charge sessions") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
                3 -> GroupedActionTile(
                    title = "Export discharges CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.discharges.size, "saved discharge")} & drain rates",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.discharges.isEmpty()) {
                            repo.showNotice("No discharge sessions to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportDischargesCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export discharge history") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
                else -> GroupedActionTile(
                    title = "Export overnight CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.nights.size, "saved night")} & deep sleep",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.nights.isEmpty()) {
                            repo.showNotice("No overnight records to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportNightsCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export overnight drain") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
            }
        }
        SectionLabel("Cleanup & reset")
        GroupedContainer(actions.size + 2) { i, shape ->
            when {
                i < actions.size -> {
                    val (t, s, a) = actions[i]
                    GroupedActionTile(t, shape, subtitle = s, onClick = { pending = t to a })
                }
                i == actions.size -> GroupedActionTile("Run setup again", shape, subtitle = "Replays welcome flow; keeps data", onClick = { prefs.setupDone = false; prefs.setupStep = 0; repo.notifyPrefs() })
                else -> GroupedActionTile("Reset all data", shape, subtitle = "Wipes history, readings & alerts", valueColor = MaterialTheme.colorScheme.error, onClick = { showResetAll = true })
            }
        }
    }
    if (pendingRestore != null) {
        val (root, summary) = pendingRestore!!
        val whenLabel = if (summary.exportedAt > 0L) " from ${Calc.fmtDateTime(summary.exportedAt)}" else ""
        AlertDialog(
            onDismissRequest = { pendingRestore = null }, shape = RoundedCornerShape(32.dp),
            title = { Text("Restore backup?") },
            text = { Text("Restores ${summary.shortLabel()}$whenLabel. Current saved logs will be replaced.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        dataBusy = true
                        val res = withContext(Dispatchers.IO) { BackupManager.restoreJson(context, repo, root) }
                        dataBusy = false
                        res.onSuccess { repo.showNotice("Restored ${it.shortLabel()}") }
                            .onFailure { repo.showNotice(it.message ?: "Restore failed") }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pending = null }, shape = RoundedCornerShape(32.dp),
            title = { Text(pending!!.first) }, text = { Text("This cannot be undone.") },
            confirmButton = { TextButton(onClick = { val a = pending!!.second; pending = null; a() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
        )
    }
    if (showResetAll) {
        AlertDialog(
            onDismissRequest = { showResetAll = false }, shape = RoundedCornerShape(32.dp),
            title = { Text("Reset all data?") }, text = { Text("Clears all logged sessions, readings, tests and alerts.") },
            confirmButton = { TextButton(onClick = { repo.resetAllData(false); showResetAll = false; repo.showNotice("All data reset") }) { Text("Reset", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { showResetAll = false }) { Text("Cancel") } }
        )
    }
}
