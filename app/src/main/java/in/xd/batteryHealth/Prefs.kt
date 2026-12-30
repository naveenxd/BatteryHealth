package `in`.xd.batteryHealth

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    val sp: SharedPreferences = context.applicationContext.getSharedPreferences("battery", Context.MODE_PRIVATE)

    /** Legacy combined theme key kept for one-time migration. */
    var theme: Int
        get() = sp.getInt("theme", 0)
        set(v) = sp.edit().putInt("theme", v).apply()
    /** 0 = System, 1 = Light, 2 = Dark */
    var themeMode: Int
        get() {
            if (!sp.contains("theme_mode") && sp.contains("theme")) {
                return when (sp.getInt("theme", 0)) {
                    1 -> 1
                    2, 3 -> 2
                    else -> 0
                }
            }
            return sp.getInt("theme_mode", 0)
        }
        set(v) = sp.edit().putInt("theme_mode", v).apply()
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic_color", true)
        set(v) = sp.edit().putBoolean("dynamic_color", v).apply()
    var amoledDark: Boolean
        get() {
            if (!sp.contains("amoled_dark") && sp.contains("theme")) {
                return sp.getInt("theme", 0) == 3
            }
            return sp.getBoolean("amoled_dark", false)
        }
        set(v) = sp.edit().putBoolean("amoled_dark", v).apply()
    /** 0 = Sapphire (default), 1 = Indigo, 2 = Coral, 3 = Amber, 4 = Teal */
    var accentPreset: Int
        get() = sp.getInt("accent_preset", 0)
        set(v) = sp.edit().putInt("accent_preset", v).apply()
    var showNavLabels: Boolean
        get() = sp.getBoolean("show_nav_labels", true)
        set(v) = sp.edit().putBoolean("show_nav_labels", v).apply()
    var useSystemFont: Boolean
        get() = fontStyle == 1
        set(v) { fontStyle = if (v) 1 else 0 }
    /** 0 = Google Sans Flex, 1 = System, 2 = Space Grotesk, 3 = Plus Jakarta Sans, 4 = JetBrains Mono */
    var fontStyle: Int
        get() {
            if (!sp.contains("font_style") && sp.contains("use_system_font")) {
                return if (sp.getBoolean("use_system_font", false)) 1 else 0
            }
            return sp.getInt("font_style", 0).coerceIn(0, 4)
        }
        set(v) {
            val safe = v.coerceIn(0, 4)
            sp.edit().putInt("font_style", safe).putBoolean("use_system_font", safe == 1).apply()
        }
    var calibrationTipDismissed: Boolean
        get() = sp.getBoolean("calibration_tip_dismissed", false)
        set(v) = sp.edit().putBoolean("calibration_tip_dismissed", v).apply()
    var lastBackupMs: Long
        get() = sp.getLong("last_backup_ms", 0L)
        set(v) = sp.edit().putLong("last_backup_ms", v).apply()
    var bestCareScore: Int
        get() = sp.getInt("best_care_score", 0)
        set(v) = sp.edit().putInt("best_care_score", v).apply()
    var useFahrenheit: Boolean
        get() = sp.getBoolean("use_fahrenheit", false)
        set(v) = sp.edit().putBoolean("use_fahrenheit", v).apply()
    /** 0 = Follow system, 1 = Light, 2 = Dark */
    var widgetTheme: Int
        get() = sp.getInt("widget_theme", 0)
        set(v) = sp.edit().putInt("widget_theme", v).apply()
    var chargerTags: String
        get() = sp.getString("charger_tags", "[]") ?: "[]"
        set(v) = sp.edit().putString("charger_tags", v).apply()
    var lastBgUpdateCheckMs: Long
        get() = sp.getLong("last_bg_update_check_ms", 0L)
        set(v) = sp.edit().putLong("last_bg_update_check_ms", v).apply()
    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(v) = sp.edit().putBoolean("setup_done", v).apply()
    var setupStep: Int
        get() = sp.getInt("setup_step", 0)
        set(v) = sp.edit().putInt("setup_step", v).apply()
    var designMah: Int
        get() = sp.getInt("design_mah", 0)
        set(v) = sp.edit().putInt("design_mah", v).apply()
    var settingsPct: Int
        get() = sp.getInt("settings_pct", 0)
        set(v) = sp.edit().putInt("settings_pct", v).apply()
    var chargeLimit: Int
        get() = sp.getInt("charge_limit", 0)
        set(v) = sp.edit().putInt("charge_limit", v).apply()
    var monitor: Boolean
        get() = sp.getBoolean("monitor", false)
        set(v) = sp.edit().putBoolean("monitor", v).apply()
    /** 0 normal, 1 quiet, 2 hidden */
    var hideNotif: Int
        get() = sp.getInt("hide_notif", 0)
        set(v) = sp.edit().putInt("hide_notif", v).apply()
    var chargeAlert: Boolean
        get() = sp.getBoolean("charge_alert", true)
        set(v) = sp.edit().putBoolean("charge_alert", v).apply()
    var chargeAlertLevel: Int
        get() = sp.getInt("charge_alert_level", 80)
        set(v) = sp.edit().putInt("charge_alert_level", v).apply()
    var tempAlert: Boolean
        get() = sp.getBoolean("temp_alert", true)
        set(v) = sp.edit().putBoolean("temp_alert", v).apply()
    var tempAlertC: Int
        get() = sp.getInt("temp_alert_c", 42)
        set(v) = sp.edit().putInt("temp_alert_c", v).apply()
    /** Mandatory: overnight drain detection is always enabled while Monitor runs. */
    var nightAuto: Boolean
        get() = true
        set(_) = sp.edit().putBoolean("night_auto", true).apply()
    var nightNotify: Boolean
        get() = sp.getBoolean("night_notify", true)
        set(v) = sp.edit().putBoolean("night_notify", v).apply()
    var lastUpdateCheckMs: Long
        get() = sp.getLong("last_update_check_ms", 0L)
        set(v) = sp.edit().putLong("last_update_check_ms", v).apply()
    var dismissedUpdateTag: String
        get() = sp.getString("dismissed_update_tag", "") ?: ""
        set(v) = sp.edit().putString("dismissed_update_tag", v).apply()
    var notifiedUpdateTag: String
        get() = sp.getString("notified_update_tag", "") ?: ""
        set(v) = sp.edit().putString("notified_update_tag", v).apply()
    var lastSeenVersion: String
        get() = sp.getString("last_seen_version", "") ?: ""
        set(v) = sp.edit().putString("last_seen_version", v).apply()
    var updateEtag: String
        get() = sp.getString("update_etag", "") ?: ""
        set(v) = sp.edit().putString("update_etag", v).apply()
    var updateCachedJson: String
        get() = sp.getString("update_cached_json", "") ?: ""
        set(v) = sp.edit().putString("update_cached_json", v).apply()
    var paired: Boolean
        get() = sp.getBoolean("paired", false)
        set(v) = sp.edit().putBoolean("paired", v).apply()
    var cells: Int
        get() = sp.getInt("cells", 0)
        set(v) = sp.edit().putInt("cells", v).apply()
    var currentMicro: Boolean
        get() = sp.getBoolean("current_micro", false)
        set(v) = sp.edit().putBoolean("current_micro", v).apply()
    /** Auto-latched once a device reports |raw current| > 100,000 so low trickle dips stay in µA instead of spiking 1000×. */
    var autoCurrentMicro: Boolean
        get() = sp.getBoolean("auto_current_micro", false)
        set(v) = sp.edit().putBoolean("auto_current_micro", v).apply()
    var currentInverted: Boolean
        get() = sp.getBoolean("current_inverted", false)
        set(v) = sp.edit().putBoolean("current_inverted", v).apply()
    var readings: String
        get() = sp.getString("readings", "") ?: ""
        set(v) = sp.edit().putString("readings", v).apply()
    var capResults: String
        get() = sp.getString("cap_results", "[]") ?: "[]"
        set(v) = sp.edit().putString("cap_results", v).apply()
    var capRun: String?
        get() = sp.getString("cap_run", null)
        set(v) = sp.edit().putString("cap_run", v).apply()
    var lifeResults: String
        get() = sp.getString("life_results", "[]") ?: "[]"
        set(v) = sp.edit().putString("life_results", v).apply()
    var lifeStart: Long
        get() = sp.getLong("life_start", 0L)
        set(v) = sp.edit().putLong("life_start", v).apply()
    var lifeLevel: Int
        get() = sp.getInt("life_level", 0)
        set(v) = sp.edit().putInt("life_level", v).apply()
    var nights: String
        get() = sp.getString("nights", "[]") ?: "[]"
        set(v) = sp.edit().putString("nights", v).apply()
    var nightCand: String?
        get() = sp.getString("night_cand", null)
        set(v) = sp.edit().putString("night_cand", v).apply()
    var discharge: String?
        get() = sp.getString("discharge", null)
        set(v) = sp.edit().putString("discharge", v).apply()
    var lastDischarge: String?
        get() = sp.getString("last_discharge", null)
        set(v) = sp.edit().putString("last_discharge", v).apply()
    var sessions: String
        get() = sp.getString("sessions", "[]") ?: "[]"
        set(v) = sp.edit().putString("sessions", v).apply()
    var activeSession: String?
        get() = sp.getString("active_session", null)
        set(v) = sp.edit().putString("active_session", v).apply()
    var discharges: String
        get() = sp.getString("discharges", "[]") ?: "[]"
        set(v) = sp.edit().putString("discharges", v).apply()
    var activeDischarge: String?
        get() = sp.getString("active_discharge", null)
        set(v) = sp.edit().putString("active_discharge", v).apply()
    var dischargePoints: String
        get() = sp.getString("discharge_points", "[]") ?: "[]"
        set(v) = sp.edit().putString("discharge_points", v).apply()
    var lastDischargePoints: String
        get() = sp.getString("last_discharge_points", "[]") ?: "[]"
        set(v) = sp.edit().putString("last_discharge_points", v).apply()
    var timelinePoints: String
        get() = sp.getString("timeline_points", "[]") ?: "[]"
        set(v) = sp.edit().putString("timeline_points", v).apply()
    var drainStart: Long
        get() = sp.getLong("drain_start", 0L)
        set(v) = sp.edit().putLong("drain_start", v).apply()
    var drainLevel: Int
        get() = sp.getInt("drain_level", 0)
        set(v) = sp.edit().putInt("drain_level", v).apply()
    var drainMah: Int
        get() = sp.getInt("drain_mah", -1)
        set(v) = sp.edit().putInt("drain_mah", v).apply()
    var brightSaved: Boolean
        get() = sp.getBoolean("bright_saved", false)
        set(v) = sp.edit().putBoolean("bright_saved", v).apply()
    var brightMode: Int
        get() = sp.getInt("bright_mode", 0)
        set(v) = sp.edit().putInt("bright_mode", v).apply()
    var brightValue: Int
        get() = sp.getInt("bright_value", 0)
        set(v) = sp.edit().putInt("bright_value", v).apply()
    var statsJson: String?
        get() = sp.getString("advanced_stats", null)
        set(v) = sp.edit().putString("advanced_stats", v).apply()
    var diagLog: String
        get() = sp.getString("diag_log", "") ?: ""
        set(v) = sp.edit().putString("diag_log", v).apply()
    var lastUnplugMs: Long
        get() = sp.getLong("last_unplug_ms", 0L)
        set(v) = sp.edit().putLong("last_unplug_ms", v).apply()
    var lastFullLevel: Int
        get() = sp.getInt("last_full_level", 0)
        set(v) = sp.edit().putInt("last_full_level", v).apply()

    fun flag(name: String): Boolean = sp.getBoolean("flag_$name", false)
    fun setFlag(name: String, value: Boolean) = sp.edit().putBoolean("flag_$name", value).apply()
    fun putString(key: String, value: String?) = sp.edit().putString(key, value).apply()
    fun getString(key: String, def: String? = null): String? = sp.getString(key, def)
    fun putLong(key: String, value: Long) = sp.edit().putLong(key, value).apply()
    fun getLong(key: String, def: Long = 0L): Long = sp.getLong(key, def)
    fun putInt(key: String, value: Int) = sp.edit().putInt(key, value).apply()
    fun getInt(key: String, def: Int = 0): Int = sp.getInt(key, def)
    fun putBool(key: String, value: Boolean) = sp.edit().putBoolean(key, value).apply()
    fun getBool(key: String, def: Boolean = false): Boolean = sp.getBoolean(key, def)
}
