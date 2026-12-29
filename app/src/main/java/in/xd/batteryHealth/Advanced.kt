package `in`.xd.batteryHealth

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import java.util.Locale

object AdvancedParser {
    fun packageLabel(context: Context, pkg: String, uid: Int): String {
        if (pkg.isNotBlank()) {
            return try {
                val pm = context.packageManager
                val ai = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(ai).toString()
            } catch (_: Throwable) {
                if (pkg.contains(".")) "Removed App" else "System Process ($uid)"
            }
        }
        return if (uid < 10_000) "System Process ($uid)" else "Removed App"
    }

    private fun pickPackage(names: List<String>): String {
        val cleaned = names.map { it.trim().trim('"') }.filter { it.isNotBlank() }.distinct()
        return cleaned.firstOrNull { it.contains(".") && !it.startsWith("u0") } ?: cleaned.firstOrNull().orEmpty()
    }

    fun parse(context: Context, text: String, source: String): AdvancedStats {
        val power = HashMap<Int, Double>()
        val names = HashMap<Int, MutableList<String>>()
        val wakelocks = mutableListOf<WakelockInfo>()
        var screenPower = 0.0
        var totalPower = 0.0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val cols = line.split(",")
            if (cols.size < 5) continue
            val index = cols[1].toIntOrNull() ?: continue
            val kind = cols[3]
            when (kind) {
                "pwi" -> {
                    val value = cols.getOrNull(5)?.toDoubleOrNull() ?: continue
                    when (cols.getOrNull(4)) {
                        "uid" -> power[index] = (power[index] ?: 0.0) + value
                        "scrn" -> screenPower += value
                    }
                }
                "pws" -> cols.getOrNull(5)?.toDoubleOrNull()?.let { totalPower = it }
                "uid" -> {
                    if (cols.getOrNull(2) == "i") {
                        val uid = cols.getOrNull(4)?.toIntOrNull() ?: continue
                        val name = cols.getOrNull(5) ?: continue
                        names.getOrPut(uid) { mutableListOf() }.add(name)
                    }
                }
                "wl" -> {
                    // Checkin wakelock layout: ...,name, fullTime,'f',count,cur,max,total, partialTime,'p',...
                    val rawName = cols.getOrNull(4)?.trim()?.trim('"') ?: continue
                    val fi = cols.indexOf("f")
                    val pi = cols.indexOf("p")
                    val marker = when {
                        pi > 4 -> pi
                        fi > 4 -> fi
                        else -> -1
                    }
                    if (marker > 4) {
                        val dur = cols.getOrNull(marker - 1)?.toLongOrNull() ?: 0L
                        val count = cols.getOrNull(marker + 1)?.toIntOrNull() ?: 0
                        if (dur > 0) {
                            val uid = cols.getOrNull(1)?.toIntOrNull() ?: 0
                            wakelocks.add(WakelockInfo(rawName, packageLabel(context, rawName.substringBefore(":"), uid), dur, count, uid))
                        }
                    }
                }
            }
        }
        // Merge uid-level entries by app id.
        val merged = HashMap<Int, Double>()
        for ((uid, mah) in power) {
            val appId = uid % 100_000
            merged[appId] = (merged[appId] ?: 0.0) + mah
        }
        val apps = merged.map { (appId, mah) ->
            val candidateNames = names.entries.filter { it.key % 100_000 == appId }.flatMap { it.value }
            val pkg = pickPackage(candidateNames)
            val uid = names.entries.firstOrNull { it.key % 100_000 == appId }?.key ?: appId
            AppUse(pkg, packageLabel(context, pkg, uid), mah)
        }.filter { it.mah >= 0.001 }.sortedByDescending { it.mah }

        val wlAgg = wakelocks.groupBy { it.name to it.uid }.map { (key, list) ->
            WakelockInfo(key.first, list.first().label, list.sumOf { it.ms }, list.sumOf { it.count }, key.second)
        }.sortedByDescending { it.ms }.take(30)

        return AdvancedStats(
            apps = apps, wakelocks = wlAgg, totalMah = totalPower, screenMah = screenPower,
            timestamp = System.currentTimeMillis(), source = source
        )
    }
}

object AdbAccess {
    const val PKG = "in.xd.batteryHealth"
    const val DEFAULT_DENIAL = "ADB permission not granted yet."

    fun grantCommands(pkg: String = PKG): List<List<String>> = listOf(
        listOf("pm", "grant", pkg, "android.permission.DUMP"),
        listOf("pm", "grant", pkg, "android.permission.BATTERY_STATS"),
        listOf("pm", "grant", pkg, "android.permission.INTERACT_ACROSS_USERS"),
        listOf("pm", "grant", pkg, "android.permission.PACKAGE_USAGE_STATS"),
        listOf("appops", "set", pkg, "GET_USAGE_STATS", "allow"),
    )

    val COMMAND: String = grantCommands(PKG).joinToString("\n") { "adb shell ${it.joinToString(" ")}" }

    private val DENIAL_HINTS = listOf(
        "interact_across_users" to "Missing INTERACT_ACROSS_USERS permission",
        "battery_stats" to "Missing BATTERY_STATS permission",
        "package_usage_stats" to "Missing Usage Access permission",
        "get_usage_stats" to "Missing Usage Access permission",
        "android.permission.dump" to "Missing DUMP permission",
    )

    fun validateCheckin(text: String): Result<String> = runCatching {
        val trimmed = text.trim()
        val lower = trimmed.lowercase()
        if (lower.contains("permission denial") ||
            lower.contains("security exception") ||
            lower.contains("requires android.permission") ||
            (lower.contains("requires ") && lower.contains("permission")) ||
            lower.contains("not allowed")
        ) {
            error(DENIAL_HINTS.firstOrNull { lower.contains(it.first) }?.second ?: DEFAULT_DENIAL)
        }
        if (trimmed.isBlank()) error("batterystats returned no data")
        if (lower.contains("no baterystats") || lower.contains("unable to find battery stats")) {
            error("batterystats service is not available")
        }
        text
    }

    /** Reads batterystats through the app's own ADB-granted DUMP/BATTERY_STATS permissions. Call off the main thread. */
    fun fetchCheckin(): Result<String> = runCatching {
        val process = ProcessBuilder("dumpsys", "batterystats", "--checkin")
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        val finished = process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            error("batterystats timed out")
        }
        validateCheckin(text).getOrThrow()
    }

    fun hasDumpAccess(): Boolean = fetchCheckin().isSuccess
}

object UsageReader {
    fun hasAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (android.os.Build.VERSION.SDK_INT >= 36) {
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) { false }
    }

    /** Foreground time per package since [since] using UsageEvents. */
    fun screenTimeByPackage(context: Context, since: Long): Map<String, Long> {
        if (!hasAccess(context)) return emptyMap()
        val out = HashMap<String, Long>()
        try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val events = usm.queryEvents(since, System.currentTimeMillis())
            val e = UsageEvents.Event()
            var current: String? = null
            var start = 0L
            var screenOn = true
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> screenOn = true
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                        if (current != null && start > 0) {
                            out[current] = (out[current] ?: 0L) + (e.timeStamp - start).coerceAtLeast(0)
                        }
                        current = null; start = 0
                        screenOn = false
                    }
                    UsageEvents.Event.ACTIVITY_RESUMED -> if (screenOn) {
                        if (current != null && start > 0) out[current] = (out[current] ?: 0L) + (e.timeStamp - start).coerceAtLeast(0)
                        current = e.packageName; start = e.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                        if (current != null && current == e.packageName && start > 0) {
                            out[current] = (out[current] ?: 0L) + (e.timeStamp - start).coerceAtLeast(0)
                            current = null; start = 0
                        }
                    }
                }
            }
            if (current != null && start > 0) out[current] = (out[current] ?: 0L) + (System.currentTimeMillis() - start).coerceAtLeast(0)
        } catch (_: Throwable) {}
        return out
    }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        val ai = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(ai).toString()
    } catch (_: Throwable) { if (pkg.contains(".")) "Removed App" else "System Process ($pkg)" }

    fun availableLaunchers(context: Context): List<String> {
        return try {
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.distinct()
        } catch (_: Throwable) { emptyList() }
    }

    fun totalScreenOnMs(context: Context, since: Long): Long? {
        if (!hasAccess(context) || since <= 0L) return null
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(since, now)
            val e = UsageEvents.Event()
            var interactiveStart: Long? = null
            var total = 0L
            var sawEvent = false
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> {
                        sawEvent = true
                        if (interactiveStart == null) interactiveStart = e.timeStamp
                    }
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                        if (interactiveStart != null) {
                            total += (e.timeStamp - interactiveStart).coerceAtLeast(0L)
                            interactiveStart = null
                        } else if (!sawEvent) {
                            // Screen was already on when the discharge window started.
                            total += (e.timeStamp - since).coerceAtLeast(0L)
                        }
                        sawEvent = true
                    }
                }
            }
            if (interactiveStart != null) {
                total += (now - interactiveStart).coerceAtLeast(0L)
            }
            if (sawEvent) total else null
        } catch (_: Throwable) { null }
    }

    fun formatScreenTime(ms: Long): String {
        val min = ms / 60000
        return when {
            min >= 60 -> String.format(Locale.US, "%d h %02d m", min / 60, min % 60)
            min > 0 -> "$min m"
            else -> "0 h 0 m"
        }
    }
}
