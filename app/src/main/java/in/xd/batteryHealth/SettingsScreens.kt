package `in`.xd.batteryHealth

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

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
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily),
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
            val itemCount = 5 + if (showAccentPicker) 1 else 0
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
            FontStyleCard(
                selected = prefs.fontStyle,
                shape = groupedItemShape(idx++, itemCount),
                onSelect = {
                    prefs.fontStyle = it
                    repo.notifyTheme()
                }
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
private fun FontStyleCard(
    selected: Int,
    shape: androidx.compose.ui.graphics.Shape,
    onSelect: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val current = AppFontStyle.fromId(selected)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.TextFields, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Typography", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(current.fullLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        // Clean balanced mini-hero preview matching the real Health card
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Battery Health",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                )
                Text(
                    "4,976 / 5,000 mAh · Healthy",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
            Text(
                "83%",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = displayFontFamily).tabular(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppFontStyle.entries.forEach { font ->
                val isSel = font.id == selected
                Box(
                    Modifier
                        .clip(PillShape)
                        .background(if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(font.id)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        font.shortLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = font.bodyFamily),
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentPresetRow(selected: Int, shape: androidx.compose.ui.graphics.Shape, onSelect: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val curPreset = AccentPreset.fromId(selected)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(vertical = 14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Accent color", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(curPreset.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AccentPreset.entries.forEach { preset ->
                val isSel = selected == preset.id
                Column(
                    Modifier
                        .width(60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(preset.id)
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSel) 2.5.dp else 1.dp,
                                color = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (preset.isMono) {
                            Canvas(Modifier.size(36.dp)) {
                                drawArc(
                                    color = Color(0xFF1A1C20),
                                    startAngle = 90f, sweepAngle = 180f, useCenter = true
                                )
                                drawArc(
                                    color = Color(0xFFF2F3F5),
                                    startAngle = -90f, sweepAngle = 180f, useCenter = true
                                )
                            }
                        } else {
                            Box(Modifier.size(36.dp).background(preset.swatch))
                        }
                        if (isSel) {
                            if (preset.isMono) {
                                Box(
                                    Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(13.dp))
                                }
                            } else {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        preset.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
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
