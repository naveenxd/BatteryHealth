package `in`.xd.batteryHealth

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.ui.graphics.vector.ImageVector

internal data class SettingsSearchEntry(
    val title: String,
    val subtitle: String,
    val keywords: String,
    val route: String
)

internal fun settingsSearchCatalog(): List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry("Theme & appearance", "System, Light, Dark, Dynamic color, AMOLED, accent", "theme dark light amoled black wallpaper dynamic color accent bottom bar labels", "settings_appearance_top"),
    SettingsSearchEntry("Font & typography", "Google Sans Flex, System, Space Grotesk, Plus Jakarta, JetBrains Mono", "font typography typeface system default curve rounded sans grotesk jakarta mono jetbrains", "settings_appearance_top"),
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
    "settings_appearance_top" -> when {
        entry.title.startsWith("Temperature") -> Icons.Rounded.Thermostat
        entry.title.startsWith("Font") -> Icons.Rounded.TextFields
        else -> Icons.Rounded.Widgets
    }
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
