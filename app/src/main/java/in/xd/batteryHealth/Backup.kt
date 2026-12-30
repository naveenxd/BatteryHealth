package `in`.xd.batteryHealth

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BackupSummary(
    val readings: Int,
    val sessions: Int,
    val discharges: Int,
    val nights: Int,
    val capTests: Int,
    val lifeTests: Int,
    val exportedAt: Long
) {
    fun shortLabel(): String = buildList {
        if (sessions > 0) add("$sessions charge${if (sessions == 1) "" else "s"}")
        if (discharges > 0) add("$discharges drain${if (discharges == 1) "" else "s"}")
        if (nights > 0) add("$nights night${if (nights == 1) "" else "s"}")
        if (readings > 0) add("$readings reading${if (readings == 1) "" else "s"}")
        if (capTests + lifeTests > 0) add("${capTests + lifeTests} test${if (capTests + lifeTests == 1) "" else "s"}")
    }.joinToString(", ").ifEmpty { "settings & empty logs" }
}

object BackupManager {
    private const val FORMAT_ID = "battery_health_backup"
    private const val SCHEMA_VERSION = 1

    fun defaultBackupFilename(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return "battery-health-backup-$stamp.json"
    }

    fun exportJson(context: Context, repo: AppRepo): String {
        val p = repo.prefs
        val prefsJson = JSONObject()
            .put("theme_mode", p.themeMode)
            .put("dynamic_color", p.dynamicColor)
            .put("amoled_dark", p.amoledDark)
            .put("accent_preset", p.accentPreset)
            .put("show_nav_labels", p.showNavLabels)
            .put("use_system_font", p.useSystemFont)
            .put("use_fahrenheit", p.useFahrenheit)
            .put("widget_theme", p.widgetTheme)
            .put("design_mah", p.designMah)
            .put("settings_pct", p.settingsPct)
            .put("charge_limit", p.chargeLimit)
            .put("hide_notif", p.hideNotif)
            .put("charge_alert", p.chargeAlert)
            .put("charge_alert_level", p.chargeAlertLevel)
            .put("temp_alert", p.tempAlert)
            .put("temp_alert_c", p.tempAlertC)
            .put("night_notify", p.nightNotify)
            .put("cells", p.cells)
            .put("current_micro", p.currentMicro)
            .put("current_inverted", p.currentInverted)
            .put("charger_tags", runCatching { JSONArray(p.chargerTags) }.getOrElse { JSONArray() })

        val dataJson = JSONObject()
            .put("readings", runCatching { JSONArray(Reading.encode(repo.readings)) }.getOrElse { JSONArray() })
            .put("sessions", runCatching { JSONArray(ChargeSession.encode(repo.sessions)) }.getOrElse { JSONArray() })
            .put("discharges", runCatching { JSONArray(DischargeRecord.encode(repo.discharges)) }.getOrElse { JSONArray() })
            .put("cap_results", runCatching { JSONArray(CapResult.encode(repo.capResults)) }.getOrElse { JSONArray() })
            .put("nights", runCatching { JSONArray(NightRecord.encode(repo.nights)) }.getOrElse { JSONArray() })
            .put("life_results", runCatching { JSONArray(LifeResult.encode(repo.lifeResults)) }.getOrElse { JSONArray() })
            .put("timeline_points", runCatching { JSONArray(p.timelinePoints) }.getOrElse { JSONArray() })

        return JSONObject()
            .put("format", FORMAT_ID)
            .put("version", SCHEMA_VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("appVersion", AppUpdater.currentVersion(context))
            .put("prefs", prefsJson)
            .put("data", dataJson)
            .toString(2)
    }

    fun inspectJson(jsonText: String): Result<Pair<JSONObject, BackupSummary>> = runCatching {
        val root = JSONObject(jsonText)
        val format = root.optString("format")
        if (format != FORMAT_ID) error("Not a Battery Health backup file.")
        val version = root.optInt("version", 0)
        if (version !in 1..SCHEMA_VERSION) error("Unsupported backup version ($version).")
        val data = root.optJSONObject("data") ?: error("Backup file is missing data section.")
        val summary = BackupSummary(
            readings = data.optJSONArray("readings")?.length() ?: 0,
            sessions = data.optJSONArray("sessions")?.length() ?: 0,
            discharges = data.optJSONArray("discharges")?.length() ?: 0,
            nights = data.optJSONArray("nights")?.length() ?: 0,
            capTests = data.optJSONArray("cap_results")?.length() ?: 0,
            lifeTests = data.optJSONArray("life_results")?.length() ?: 0,
            exportedAt = root.optLong("exportedAt", 0L)
        )
        root to summary
    }

    fun restoreJson(context: Context, repo: AppRepo, root: JSONObject): Result<BackupSummary> = runCatching {
        val data = root.optJSONObject("data") ?: error("Backup file is missing data section.")
        val p = repo.prefs
        root.optJSONObject("prefs")?.let { pj ->
            if (pj.has("theme_mode")) p.themeMode = pj.optInt("theme_mode", 0).coerceIn(0, 2)
            if (pj.has("dynamic_color")) p.dynamicColor = pj.optBoolean("dynamic_color", true)
            if (pj.has("amoled_dark")) p.amoledDark = pj.optBoolean("amoled_dark", false)
            if (pj.has("accent_preset")) p.accentPreset = pj.optInt("accent_preset", 0).coerceIn(0, AccentPreset.entries.lastIndex)
            if (pj.has("show_nav_labels")) p.showNavLabels = pj.optBoolean("show_nav_labels", true)
            if (pj.has("use_system_font")) p.useSystemFont = pj.optBoolean("use_system_font", false)
            if (pj.has("use_fahrenheit")) p.useFahrenheit = pj.optBoolean("use_fahrenheit", false)
            if (pj.has("widget_theme")) p.widgetTheme = pj.optInt("widget_theme", 0).coerceIn(0, 2)
            if (pj.has("design_mah")) p.designMah = pj.optInt("design_mah", 0).coerceAtLeast(0)
            if (pj.has("settings_pct")) p.settingsPct = pj.optInt("settings_pct", 0).coerceIn(0, 100)
            if (pj.has("charge_limit")) p.chargeLimit = pj.optInt("charge_limit", 0).coerceIn(0, 100)
            if (pj.has("hide_notif")) p.hideNotif = pj.optInt("hide_notif", 0).coerceIn(0, 2)
            if (pj.has("charge_alert")) p.chargeAlert = pj.optBoolean("charge_alert", true)
            if (pj.has("charge_alert_level")) p.chargeAlertLevel = pj.optInt("charge_alert_level", 80).coerceIn(50, 100)
            if (pj.has("temp_alert")) p.tempAlert = pj.optBoolean("temp_alert", true)
            if (pj.has("temp_alert_c")) p.tempAlertC = pj.optInt("temp_alert_c", 42).coerceIn(35, 55)
            if (pj.has("night_notify")) p.nightNotify = pj.optBoolean("night_notify", true)
            if (pj.has("cells")) p.cells = pj.optInt("cells", 0).coerceIn(0, 2)
            if (pj.has("current_micro")) p.currentMicro = pj.optBoolean("current_micro", false)
            if (pj.has("current_inverted")) p.currentInverted = pj.optBoolean("current_inverted", false)
            pj.optJSONArray("charger_tags")?.let { p.chargerTags = it.toString() }
        }

        val readings = Reading.decode(data.optJSONArray("readings")?.toString() ?: "[]")
        val sessions = ChargeSession.decode(data.optJSONArray("sessions")?.toString() ?: "[]")
        val discharges = DischargeRecord.decode(data.optJSONArray("discharges")?.toString() ?: "[]")
        val capResults = CapResult.decode(data.optJSONArray("cap_results")?.toString() ?: "[]")
        val nights = NightRecord.decode(data.optJSONArray("nights")?.toString() ?: "[]")
        val lifeResults = LifeResult.decode(data.optJSONArray("life_results")?.toString() ?: "[]")
        val timeline = TimelinePoint.decode(data.optJSONArray("timeline_points")?.toString() ?: "[]")

        p.readings = Reading.encode(readings.takeLast(30))
        p.sessions = ChargeSession.encode(sessions.sortedBy { it.end }.takeLast(120))
        p.discharges = DischargeRecord.encode(discharges.sortedBy { it.end }.takeLast(40))
        p.capResults = CapResult.encode(capResults.sortedBy { it.t }.takeLast(20))
        p.nights = NightRecord.encode(nights.sortedBy { it.createdAt }.takeLast(14))
        p.lifeResults = LifeResult.encode(lifeResults.sortedBy { it.t }.takeLast(50))
        p.timelinePoints = TimelinePoint.encode(timeline.takeLast(480))

        repo.reloadFromPrefs()
        repo.notifyTheme()
        repo.notifyPrefs()
        if (p.monitor) runCatching { MonitorJob.refreshMonitor(context) }
        runCatching { WidgetUpdater.updateAll(context) }
        repo.diag("restored backup (${sessions.size} charges, ${discharges.size} drains, ${readings.size} readings)")

        BackupSummary(
            readings = readings.size,
            sessions = sessions.size,
            discharges = discharges.size,
            nights = nights.size,
            capTests = capResults.size,
            lifeTests = lifeResults.size,
            exportedAt = root.optLong("exportedAt", 0L)
        )
    }

    internal fun csvCell(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw[0] in "=+-@\t\r" && raw.toDoubleOrNull() == null) "'$raw" else raw
        val escaped = safe.replace("\"", "\"\"")
        return if (escaped.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"$escaped\"" else escaped
    }

    internal fun buildSessionsCsv(sessions: List<ChargeSession>): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("date,start_time,end_time,duration_min,start_pct,end_pct,gained_pct,added_mah,avg_w,peak_w,max_temp_c,plug_type,charger_tag,est_capacity_mah")
        sessions.sortedByDescending { it.start }.forEach { s ->
            val plug = when (s.plug) {
                1 -> "AC"
                2 -> "USB"
                4 -> "Wireless"
                8 -> "Dock"
                else -> "Unknown"
            }
            val row = listOf(
                dateFmt.format(Date(s.start)),
                timeFmt.format(Date(s.start)),
                timeFmt.format(Date(s.end)),
                String.format(Locale.US, "%.1f", s.durationMs / 60_000.0),
                s.startLevel.toString(),
                s.endLevel.toString(),
                (s.endLevel - s.startLevel).coerceAtLeast(0).toString(),
                s.addedMah.toString(),
                String.format(Locale.US, "%.2f", s.avgW),
                String.format(Locale.US, "%.2f", s.peakW),
                if (s.maxTemp > 0.0) String.format(Locale.US, "%.1f", s.maxTemp) else "",
                plug,
                s.tag,
                s.capacityMah?.toString().orEmpty()
            )
            sb.appendLine(row.joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    internal fun buildDischargesCsv(discharges: List<DischargeRecord>): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("date,start_time,end_time,duration_min,start_pct,end_pct,used_pct,used_mah,screen_on_min,screen_off_min,deep_sleep_min,full_unplug,avg_drain_pct_per_hr")
        discharges.sortedByDescending { it.start }.forEach { d ->
            val durMs = if (d.totalMs > 0L) d.totalMs else (d.end - d.start).coerceAtLeast(0L)
            val rate = if (durMs > 60_000L && d.levelDrop > 0) d.levelDrop / (durMs / 3_600_000.0) else 0.0
            val row = listOf(
                dateFmt.format(Date(d.start)),
                timeFmt.format(Date(d.start)),
                if (d.end > 0L) timeFmt.format(Date(d.end)) else "",
                String.format(Locale.US, "%.1f", durMs / 60_000.0),
                d.startLevel.toString(),
                d.endLevel.toString(),
                d.levelDrop.toString(),
                d.usedMah.toString(),
                String.format(Locale.US, "%.1f", d.screenOnMs / 60_000.0),
                String.format(Locale.US, "%.1f", d.screenOffMs / 60_000.0),
                String.format(Locale.US, "%.1f", d.deepSleepMs / 60_000.0),
                if (d.fullUnplug) "true" else "false",
                String.format(Locale.US, "%.2f", rate)
            )
            sb.appendLine(row.joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    internal fun buildNightsCsv(nights: List<NightRecord>): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("date,start_time,end_time,duration_hr,start_pct,end_pct,used_pct,used_mah,rate_pct_per_hr,deep_sleep_pct,wake_checks")
        nights.sortedByDescending { it.start }.forEach { n ->
            val row = listOf(
                dateFmt.format(Date(n.start)),
                timeFmt.format(Date(n.start)),
                timeFmt.format(Date(n.end)),
                String.format(Locale.US, "%.2f", n.hours),
                n.startLevel.toString(),
                n.endLevel.toString(),
                (n.startLevel - n.endLevel).coerceAtLeast(0).toString(),
                n.usedMah.toString(),
                String.format(Locale.US, "%.2f", n.rate),
                String.format(Locale.US, "%.1f", n.deepSleepPct),
                n.wakeChecks.toString()
            )
            sb.appendLine(row.joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    internal fun buildReadingsCsv(readings: List<Reading>, originalMah: Int?): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("date,time,capacity_mah,original_mah,health_pct")
        readings.sortedByDescending { it.ts }.forEach { r ->
            val health = originalMah?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", r.mah * 100.0 / it) }.orEmpty()
            val row = listOf(
                dateFmt.format(Date(r.ts)),
                timeFmt.format(Date(r.ts)),
                r.mah.toString(),
                originalMah?.takeIf { it > 0 }?.toString().orEmpty(),
                health
            )
            sb.appendLine(row.joinToString(",") { csvCell(it) })
        }
        return sb.toString()
    }

    private fun writeShareCsv(context: Context, prefix: String, content: String): File {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return File(dir, "battery-health-$prefix-$stamp.csv").apply { writeText(content) }
    }

    fun exportSessionsCsv(context: Context, repo: AppRepo): File =
        writeShareCsv(context, "charges", buildSessionsCsv(repo.sessions))

    fun exportDischargesCsv(context: Context, repo: AppRepo): File =
        writeShareCsv(context, "discharges", buildDischargesCsv(repo.discharges))

    fun exportNightsCsv(context: Context, repo: AppRepo): File =
        writeShareCsv(context, "nights", buildNightsCsv(repo.nights))

    fun exportReadingsCsv(context: Context, repo: AppRepo): File =
        writeShareCsv(context, "readings", buildReadingsCsv(repo.readings, repo.snapshot.capacityMah))

    fun exportDiagnosticsBundleZip(context: Context, repo: AppRepo): File {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val zipFile = File(dir, "battery-health-bundle-$stamp.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            fun addText(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            addText("diagnostics.txt", repo.buildDiagnostics())
            if (repo.sessions.isNotEmpty()) addText("charges.csv", buildSessionsCsv(repo.sessions))
            if (repo.discharges.isNotEmpty()) addText("discharges.csv", buildDischargesCsv(repo.discharges))
            if (repo.nights.isNotEmpty()) addText("nights.csv", buildNightsCsv(repo.nights))
            if (repo.readings.isNotEmpty()) addText("readings.csv", buildReadingsCsv(repo.readings, repo.snapshot.capacityMah))
        }
        return zipFile
    }
}
