package `in`.xd.batteryHealth

import android.app.AppOpsManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class AppRepo private constructor(context: Context) {
    private val appContext = context.applicationContext
    val prefs = Prefs(appContext)
    val db = BatteryDb.get(appContext)

    var uiVersion by mutableStateOf(0)
        private set
    var prefsVersion by mutableStateOf(0)
        private set
    var themeVersion by mutableStateOf(0)
        private set
    var snapshot by mutableStateOf(BatteryReader.read(appContext, prefs))
        private set
    var readings by mutableStateOf<List<Reading>>(emptyList())
        private set
    var sessions by mutableStateOf<List<ChargeSession>>(emptyList())
        private set
    var activeSession by mutableStateOf(prefs.activeSession?.let { runCatching { ChargeSession.fromJson(JSONObject(it)) }.getOrNull() })
        private set
    var discharges by mutableStateOf<List<DischargeRecord>>(emptyList())
        private set
    var activeDischarge by mutableStateOf(prefs.activeDischarge?.let { runCatching { DischargeRecord.fromJson(JSONObject(it)) }.getOrNull() })
        private set
    var lastDischarge by mutableStateOf(prefs.lastDischarge?.let { runCatching { DischargeRecord.fromJson(JSONObject(it)) }.getOrNull() })
        private set
    var capResults by mutableStateOf<List<CapResult>>(emptyList())
        private set
    var capRun by mutableStateOf(prefs.capRun?.let { runCatching { CapRun.fromJson(JSONObject(it)) }.getOrNull() })
        private set
    var nights by mutableStateOf<List<NightRecord>>(emptyList())
        private set
    var lifeResults by mutableStateOf<List<LifeResult>>(emptyList())
        private set
    var appDrainSnapshots by mutableStateOf<List<AppDrainSnapshot>>(emptyList())
        private set
    var monitorEvents by mutableStateOf<List<MonitorEvent>>(emptyList())
        private set
    var advancedStats by mutableStateOf(prefs.statsJson?.let { runCatching { AdvancedStats.fromJson(JSONObject(it)) }.getOrNull() })
        private set
    var health by mutableStateOf(HealthResult(null, null, null, "Real Health", "", emptyList()))
        private set
    var care by mutableStateOf(CareScore(null, "Not enough data", 0, emptyList()))
        private set
    var wear by mutableStateOf(Calc.WearEstimate(false))
        private set
    var cpuTemp by mutableStateOf<Double?>(null)
        private set
    var thermalStatus by mutableStateOf(0)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var lastTickElapsed = 0L
    private var lastTickUptime = 0L
    private var lastTickWall = 0L
    private var lastScreenOn = isScreenInteractive(appContext)
    private var lastPointsAt = 0L
    private var lastTimelineAt = 0L
    private var lastWidgetUpdate = 0L
    private var lastWidgetKey = ""
    private var timelineCache: List<TimelinePoint> = emptyList()
    private val recentCurrents = ArrayDeque<Pair<Long, Double>>()
    private val diagLock = Any()

    init {
        Calc.useFahrenheit = prefs.useFahrenheit
        runCatching { db.migrateFromPrefsIfNeeded(prefs) }
        loadFromDb()
        recompute()
        if (prefs.activeDischarge == null) prefs.activeDischarge = null
    }

    private fun loadFromDb() {
        val now = System.currentTimeMillis()
        runCatching {
            readings = db.loadReadings()
            sessions = db.loadSessions()
            discharges = db.loadDischarges()
            nights = db.loadNights()
            capResults = db.loadCapResults()
            lifeResults = db.loadLifeResults()
            timelineCache = db.loadTimelinePoints()
            appDrainSnapshots = db.loadAppDrainSnapshots(now - 60L * 86_400_000L)
            monitorEvents = db.loadMonitorEvents(now - 14L * 86_400_000L)
        }
    }

    fun recordMonitorEvent(event: String, detail: String = "", ts: Long = System.currentTimeMillis()) {
        runCatching {
            db.recordMonitorEvent(event, detail, ts)
            monitorEvents = db.loadMonitorEvents(ts - 14L * 86_400_000L)
        }
    }

    fun appContextCompat(): Context = appContext
    fun clearNotice() { notice = null }
    fun showNotice(msg: String) { notice = msg }

    @Synchronized
    fun recompute() {
        health = Calc.computeHealth(snapshot, readings, sessions, capResults)
        care = Calc.careScore(sessions, prefs)
        if (care.score != null && care.score!! > prefs.bestCareScore) {
            prefs.bestCareScore = care.score!!
        }
        wear = Calc.wearEstimate(health.healthPct, snapshot.chip.cycles, readings)
        thermalStatus = Calc.thermalStatus(appContext)
        uiVersion++
    }

    fun bump() { recompute() }

    /** Lightweight UI refresh for preference/toggle/slider updates without heavy math or Binder IPC. */
    fun notifyPrefs() { prefsVersion++ }

    /** Lightweight theme refresh so only theme-reading composables recompose. */
    fun notifyTheme() {
        themeVersion++
        prefsVersion++
    }

    fun setFahrenheit(enabled: Boolean) {
        prefs.useFahrenheit = enabled
        Calc.useFahrenheit = enabled
        notifyPrefs()
        if (prefs.monitor) runCatching { MonitorJob.refreshMonitor(appContext) }
        runCatching { WidgetUpdater.updateAll(appContext) }
    }

    fun setWidgetTheme(mode: Int) {
        prefs.widgetTheme = mode.coerceIn(0, 2)
        notifyPrefs()
        runCatching { WidgetUpdater.updateAll(appContext) }
    }

    fun customChargerTags(): List<String> = runCatching {
        val arr = JSONArray(prefs.chargerTags)
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())

    fun allChargerTags(): List<String> = (DEFAULT_CHARGER_TAGS + customChargerTags()).distinct()

    fun addCustomChargerTag(raw: String): String {
        val clean = raw.trim().replace(Regex("\\s+"), " ").take(24)
        if (clean.isEmpty()) return ""
        val existing = customChargerTags()
        if (DEFAULT_CHARGER_TAGS.none { it.equals(clean, ignoreCase = true) } &&
            existing.none { it.equals(clean, ignoreCase = true) }
        ) {
            val next = (existing + clean).takeLast(12)
            val arr = JSONArray()
            next.forEach { arr.put(it) }
            prefs.chargerTags = arr.toString()
            notifyPrefs()
        }
        return clean
    }

    @Synchronized
    fun updateSessionTag(startKey: Long, tag: String) {
        val clean = tag.trim().replace(Regex("\\s+"), " ").take(24)
        if (clean.isNotEmpty()) addCustomChargerTag(clean)
        val act = activeSession
        if (act != null && act.start == startKey) {
            saveActiveSession(act.copy(tag = clean))
            uiVersion++
            return
        }
        val idx = sessions.indexOfFirst { it.start == startKey }
        if (idx >= 0) {
            val updated = sessions.toMutableList()
            updated[idx] = updated[idx].copy(tag = clean)
            saveSessions(updated)
            uiVersion++
        }
    }

    fun diag(message: String) {
        val ts = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())
        val line = "$ts $message\n"
        synchronized(diagLock) {
            val log = (prefs.diagLog + line).takeLast(24000)
            prefs.diagLog = log
            runCatching {
                val f = File(appContext.filesDir, "diag.log")
                if (f.length() > 200_000) {
                    val old = File(appContext.filesDir, "diag.old.log")
                    if (old.exists()) old.delete()
                    f.renameTo(old)
                }
                f.appendText(line)
            }
        }
    }

    private fun saveReadings(list: List<Reading>) {
        val sorted = list.sortedBy { it.ts }
        readings = sorted
        runCatching { db.replaceReadings(sorted) }
    }

    private fun saveSessions(list: List<ChargeSession>) {
        val sorted = list.sortedBy { it.end }
        // Thin older sessions (>30 newest) to 200 inflection-preserving points to keep multi-year storage compact.
        val keepFullFrom = (sorted.size - 30).coerceAtLeast(0)
        val trimmed = sorted.mapIndexed { idx, s ->
            if (idx < keepFullFrom && s.samples.size > 200) s.copy(samples = ChargeSession.thinSamples(s.samples, 200))
            else if (s.samples.size > 720) s.copy(samples = ChargeSession.thinSamples(s.samples, 720))
            else s
        }
        sessions = trimmed
        runCatching { db.replaceSessions(trimmed) }
    }

    private fun saveDischarges(list: List<DischargeRecord>) {
        val sorted = list.sortedBy { it.end }
        discharges = sorted
        runCatching { db.replaceDischarges(sorted) }
    }

    private fun saveCapResults(list: List<CapResult>) {
        val sorted = list.sortedBy { it.t }
        capResults = sorted
        runCatching { db.replaceCapResults(sorted) }
    }

    private fun saveNights(list: List<NightRecord>) {
        val sorted = list.sortedBy { it.createdAt }
        nights = sorted
        runCatching { db.replaceNights(sorted) }
    }

    private fun saveLifeResults(list: List<LifeResult>) {
        val sorted = list.sortedBy { it.t }
        lifeResults = sorted
        runCatching { db.replaceLifeResults(sorted) }
    }

    private fun saveActiveSession(s: ChargeSession?) {
        activeSession = s
        prefs.activeSession = s?.toJson()?.toString()
    }

    private fun saveActiveDischarge(r: DischargeRecord?) {
        activeDischarge = r
        prefs.activeDischarge = r?.toJson()?.toString()
    }

    private fun persistDischargePoints(points: JSONArray) {
        prefs.dischargePoints = points.toString()
    }

    fun dischargePoints(): JSONArray = try { JSONArray(prefs.dischargePoints) } catch (_: Throwable) { JSONArray() }
    fun lastDischargePoints(): JSONArray = try { JSONArray(prefs.lastDischargePoints) } catch (_: Throwable) { JSONArray() }

    private fun appendTimelinePoint(now: Long, level: Int, charging: Boolean, screenOn: Boolean, watts: Double, tempC: Double, force: Boolean = false) {
        val last = timelineCache.lastOrNull()
        val minInterval = if (screenOn || charging) 60_000L else 180_000L
        val shouldAdd = force || last == null ||
            now - last.ts >= minInterval ||
            last.level != level ||
            last.charging != charging ||
            last.screenOn != screenOn
        if (!shouldAdd) return
        val point = TimelinePoint(now, level.coerceIn(0, 100), charging, screenOn, watts, tempC)
        timelineCache = (timelineCache + point).takeLast(10_000)
        runCatching { db.upsertTimelinePoint(point) }
        lastTimelineAt = now
    }

    /** Returns combined charging + discharging timeline points filtered for spikes/glitches. */
    fun unifiedTimeline(windowMs: Long = 24L * 3_600_000L, minTs: Long = 0L): List<TimelinePoint> {
        val map = LinkedHashMap<Long, TimelinePoint>()
        fun addPoint(p: TimelinePoint) {
            if (p.ts <= 0L || p.level !in 1..100) return
            val bucket = (p.ts / 15_000L) * 15_000L
            map[bucket] = p
        }
        val now = System.currentTimeMillis()
        val cutoff = max(minTs, if (windowMs > 0L) now - windowMs else 0L)
        // Seed from recent discharge point buffers
        listOf(lastDischargePoints(), dischargePoints()).forEach { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.optJSONArray(i) ?: continue
                val ts = a.optLong(0, 0L)
                val lvl = a.optInt(1, 0)
                if (ts < cutoff || lvl !in 1..100) continue
                addPoint(TimelinePoint(ts, lvl, charging = false, screenOn = a.optInt(2, 0) == 1))
            }
        }
        // Seed from recent charge sessions (only sane samples inside window)
        (sessions + listOfNotNull(activeSession)).filter { it.end >= cutoff || it.start >= cutoff }.forEach { s ->
            if (s.samples.isNotEmpty()) {
                var prevLvl = s.startLevel.coerceIn(1, 100)
                s.samples.forEach { sm ->
                    if (sm.t >= cutoff && sm.level in 1..100 && abs(sm.level - prevLvl) <= 25) {
                        addPoint(TimelinePoint(sm.t, sm.level, charging = true, screenOn = false, watts = sm.watts, tempC = sm.tempC))
                        prevLvl = sm.level
                    }
                }
            } else if (s.start >= cutoff) {
                addPoint(TimelinePoint(s.start, s.startLevel.coerceIn(1, 100), charging = true, screenOn = false, watts = s.avgW, tempC = s.maxTemp))
                if (s.end >= cutoff && s.end > s.start) {
                    addPoint(TimelinePoint(s.end, s.endLevel.coerceIn(1, 100), charging = true, screenOn = false, watts = s.avgW, tempC = s.maxTemp))
                }
            }
        }
        // Overlay live unified timeline points (highest fidelity)
        timelineCache.forEach { if (it.ts >= cutoff) addPoint(it) }
        val rawSorted = map.values.sortedBy { it.ts }
        // Remove isolated single-point level spikes (>20% jump away from both immediate neighbors).
        val cleaned = rawSorted.filterIndexed { i, p ->
            if (i == 0 || i == rawSorted.lastIndex) true
            else {
                val prev = rawSorted[i - 1]
                val next = rawSorted[i + 1]
                val jumpPrev = abs(p.level - prev.level)
                val jumpNext = abs(p.level - next.level)
                val neighborSpan = abs(next.level - prev.level)
                !(jumpPrev > 20 && jumpNext > 20 && neighborSpan < 10)
            }
        }
        // Anchor the latest point at current snapshot
        val s = snapshot
        val curLevel = s.level?.takeIf { it in 1..100 }
        return if (curLevel != null && (cleaned.isEmpty() || s.ts - cleaned.last().ts >= 5_000L || cleaned.last().level != curLevel)) {
            cleaned + TimelinePoint(s.ts, curLevel, s.charging, lastScreenOn, s.powerW ?: 0.0, s.tempC ?: 0.0)
        } else cleaned
    }

    /** Rolling 1-min average current in mA (uses hardware average first, then live sample ring buffer). */
    fun avgCurrentMa(now: Long = System.currentTimeMillis()): Double? {
        val hw = BatteryReader.readAverageCurrent(appContext, prefs)?.let { abs(it) }
        if (hw != null && hw in 5.0..25_000.0) return hw
        while (recentCurrents.isNotEmpty() && now - recentCurrents.first().first > 90_000L) {
            recentCurrents.removeFirst()
        }
        if (recentCurrents.isNotEmpty()) {
            return recentCurrents.sumOf { it.second } / recentCurrents.size
        }
        return snapshot.currentMa?.let { abs(it) }?.takeIf { it in 5.0..25_000.0 }
    }

    data class TimeLeftEstimate(
        val ms: Long,
        val ratePctPerHr: Double,
        val sourceLabel: String // e.g. "Live", "Recent", "Mixed avg"
    )

    /** Live remaining battery estimate based on real-time draw / recent rolling drain instead of sleep-diluted averages. */
    fun liveTimeLeft(rec: DischargeRecord?, now: Long = System.currentTimeMillis()): TimeLeftEstimate? {
        val s = snapshot
        val level = s.level ?: return null
        if (s.plugged || level <= 0) return null
        val capMah = s.capacityMah?.takeIf { it in 500..30_000 }

        // 1) Recent rolling drain from last 45 min of unplugged timeline (if >= 2% dropped)
        val windowStart = now - 45 * 60_000L
        val recentPts = timelineCache.filter { it.ts >= windowStart && !it.charging && it.level in 1..100 }
        var recentRate: Double? = null
        if (recentPts.size >= 2) {
            val dtMs = recentPts.last().ts - recentPts.first().ts
            val dropped = recentPts.first().level - recentPts.last().level
            if (dtMs >= 10 * 60_000L && dropped >= 2) {
                recentRate = (dropped / (dtMs / 3_600_000.0)).takeIf { it in 0.5..60.0 }
            }
        }

        // 2) Live current draw rate (%/h) from 1-min avg current / rated capacity
        val curMa = avgCurrentMa(now)
        val liveRate = if (curMa != null && capMah != null) {
            (curMa / capMah * 100.0).takeIf { it in 0.5..60.0 }
        } else null

        val split = rec?.let { drainSplit(it, now, level) }
        val (rate, label) = when {
            liveRate != null && recentRate != null -> ((liveRate * 0.55) + (recentRate * 0.45)) to "Live"
            liveRate != null -> liveRate to "Live"
            recentRate != null -> recentRate to "Recent"
            split?.screenOnPctPerHr != null && lastScreenOn -> split.screenOnPctPerHr to "Active avg"
            split?.overallPctPerHr != null && split.overallPctPerHr > 0.2 -> split.overallPctPerHr to "Mixed avg"
            else -> return null
        }
        val ms = (level / rate * 3_600_000.0).toLong().coerceIn(60_000L, 10L * 86_400_000L)
        return TimeLeftEstimate(ms, rate, label)
    }

    /** Unified chronological feed mixing charge sessions and discharges (AccuBattery-style Usage stream). */
    fun activityFeed(limit: Int = 40): List<ActivityEntry> {
        val items = mutableListOf<ActivityEntry>()
        val activeS = activeSession?.takeIf { it.end > it.start }
        if (activeS != null) items.add(ActivityEntry.Charge(activeS, live = true))
        sessions.forEach { s ->
            if (activeS == null || s.start != activeS.start) items.add(ActivityEntry.Charge(s, live = false))
        }
        val activeD = activeDischarge?.takeIf { it.end == 0L && it.start > 0L }
        if (activeD != null) items.add(ActivityEntry.Drain(activeD, live = true))
        discharges.forEach { d ->
            if (activeD == null || d.start != activeD.start) items.add(ActivityEntry.Drain(d, live = false))
        }
        return items.sortedByDescending { it.sortTs }.take(limit)
    }

    /** Returns exact screen-on ms using UsageEvents when granted, falling back to monitor-tracked timestamp accumulation. */
    fun accurateScreenOnMs(rec: DischargeRecord, now: Long): Long {
        val tracked = rec.liveScreenOnMs(now)
        val endRef = if (rec.end > 0L) rec.end else now
        if (rec.end == 0L) {
            val fromUsage = UsageReader.totalScreenOnMs(appContext, rec.start)
            if (fromUsage != null && fromUsage > tracked) {
                return fromUsage.coerceAtMost((endRef - rec.start).coerceAtLeast(0L))
            }
        }
        return tracked.coerceAtMost(rec.liveTotalMs(now).coerceAtLeast(tracked))
    }

    data class DrainSplit(
        val overallPctPerHr: Double?,
        val screenOnPctPerHr: Double?,
        val screenOffPctPerHr: Double?,
        val screenOnDropPct: Double,
        val screenOffDropPct: Double,
        val screenOnMs: Long,
        val screenOffMs: Long,
        val screenOnBasisMs: Long,
        val screenOffBasisMs: Long,
        val totalMs: Long
    )

    /** Splits discharge drain into overall (combined), screen-on, and screen-off rates with matched numerators & denominators. */
    fun drainSplit(rec: DischargeRecord, now: Long, currentLevel: Int?): DrainSplit {
        val endRef = if (rec.end > 0L) rec.end else now
        val totalMs = rec.liveTotalMs(now)
        val screenOnMs = accurateScreenOnMs(rec, now)
        val screenOffMs = (totalMs - screenOnMs).coerceAtLeast(0L)
        val endLvl = if (rec.end == 0L) (currentLevel ?: rec.endLevel) else rec.endLevel
        val drop = max(0, rec.startLevel - endLvl)
        val overall = if (totalMs >= 60_000L && drop > 0) drop / (totalMs / 3_600_000.0) else null

        var onDrop = rec.screenOnDropPct
        var offDrop = rec.screenOffDropPct
        var onBasisMs = rec.screenOnTrackedMs
        var offBasisMs = rec.screenOffTrackedMs

        val trackedEnough = (onBasisMs >= 300_000L || offBasisMs >= 600_000L) && (onDrop + offDrop >= max(1.0, drop * 0.45))
        if (!trackedEnough) {
            // Compute matched drops & durations strictly from continuous timeline segments (never mixing partial drops with full session duration!).
            var tlOnDrop = 0.0
            var tlOffDrop = 0.0
            var tlOnMs = 0L
            var tlOffMs = 0L
            val pts = timelineCache.filter { it.ts in rec.start..endRef && !it.charging && it.level in 1..100 }
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val cur = pts[i]
                val dt = (cur.ts - prev.ts).coerceAtLeast(0L)
                // Skip huge unlogged gaps when attributing state duration
                if (dt > 30 * 60_000L) continue
                val d = (prev.level - cur.level).coerceAtLeast(0).toDouble()
                if (prev.screenOn) {
                    tlOnMs += dt
                    tlOnDrop += d
                } else {
                    tlOffMs += dt
                    tlOffDrop += d
                }
            }
            if (tlOnMs >= 300_000L || tlOffMs >= 600_000L) {
                onDrop = tlOnDrop
                offDrop = tlOffDrop
                onBasisMs = tlOnMs
                offBasisMs = tlOffMs
            } else if (rec.screenOnTrackedMs >= 300_000L || rec.screenOffTrackedMs >= 600_000L) {
                onDrop = rec.screenOnDropPct
                offDrop = rec.screenOffDropPct
                onBasisMs = rec.screenOnTrackedMs
                offBasisMs = rec.screenOffTrackedMs
            } else {
                onDrop = 0.0
                offDrop = 0.0
                onBasisMs = 0L
                offBasisMs = 0L
            }
        }
        val onRate = if (onBasisMs >= 300_000L && onDrop >= 1.0) onDrop / (onBasisMs / 3_600_000.0) else null
        val offRate = if (offBasisMs >= 600_000L && (offDrop > 0.0 || offBasisMs >= 1_800_000L)) {
            offDrop / (offBasisMs / 3_600_000.0)
        } else null
        return DrainSplit(overall, onRate, offRate, onDrop, offDrop, screenOnMs, screenOffMs, onBasisMs, offBasisMs, totalMs)
    }

    @Synchronized
    fun onScreenChanged(screenOn: Boolean) {
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val uptime = SystemClock.uptimeMillis()
        val snap = BatteryReader.read(appContext, prefs)
        snapshot = snap
        val active = activeDischarge
        if (!snap.plugged && active != null && active.end == 0L) {
            val refTs = if (active.lastScreenChangeTs > 0L) active.lastScreenChangeTs else now
            val delta = (now - refTs).coerceAtLeast(0L)
            val rebooted = active.startElapsed > 0L && (elapsed < active.startElapsed || uptime < active.startUptime)
            val deep = if (rebooted) active.deepSleepMs else active.liveDeepSleepMs(elapsed, uptime)
            val nextLevel = snap.level ?: active.endLevel
            val prevTrack = if (active.lastTrackLevel >= 0) active.lastTrackLevel else -1
            val lvlDrop = if (prevTrack >= 0) (prevTrack - nextLevel).coerceAtLeast(0).toDouble() else 0.0
            val trackDelta = if (prevTrack >= 0) delta else 0L
            val updated = active.copy(
                endLevel = nextLevel,
                screenOnMs = active.screenOnMs + if (active.screenOnNow) delta else 0L,
                screenOffMs = active.screenOffMs + if (!active.screenOnNow) delta else 0L,
                deepSleepMs = deep,
                totalMs = (now - active.start).coerceAtLeast(0L),
                screenOnNow = screenOn,
                lastScreenChangeTs = now,
                startElapsed = if (rebooted) elapsed else active.startElapsed,
                startUptime = if (rebooted) uptime else active.startUptime,
                screenOnDropPct = active.screenOnDropPct + if (active.screenOnNow) lvlDrop else 0.0,
                screenOffDropPct = active.screenOffDropPct + if (!active.screenOnNow) lvlDrop else 0.0,
                lastTrackLevel = nextLevel,
                screenOnTrackedMs = active.screenOnTrackedMs + if (active.screenOnNow) trackDelta else 0L,
                screenOffTrackedMs = active.screenOffTrackedMs + if (!active.screenOnNow) trackDelta else 0L
            )
            saveActiveDischarge(updated)
            snap.level?.let { lvl ->
                appendPoint(dischargePoints(), now, lvl, screenOn)
                appendTimelinePoint(now, lvl, charging = false, screenOn = screenOn, watts = snap.powerW ?: 0.0, tempC = snap.tempC ?: 0.0, force = true)
            }
        } else if (snap.level != null) {
            appendTimelinePoint(now, snap.level, charging = snap.charging, screenOn = screenOn, watts = snap.powerW ?: 0.0, tempC = snap.tempC ?: 0.0, force = true)
        }
        if (lastScreenOn != screenOn) {
            handleScreenTransition(now, elapsed, uptime, snap, screenOn)
            lastScreenOn = screenOn
        }
        recompute()
    }

    private fun appendPoint(points: JSONArray, now: Long, level: Int, screenOn: Boolean) {
        val last = if (points.length() > 0) points.optJSONArray(points.length() - 1) else null
        val lastTs = last?.optLong(0) ?: 0L
        val lastLevel = last?.optInt(1, -1) ?: -1
        if (points.length() == 0 || now - lastTs >= 60_000L || lastLevel != level) {
            points.put(JSONArray().put(now).put(level).put(if (screenOn) 1 else 0))
            while (points.length() > 240) points.remove(0)
            persistDischargePoints(points)
        }
    }

    private fun dayKey(now: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))

    private fun addFullTime(now: Long, dt: Long) {
        if (dt <= 0) return
        val key = "full_ms_${dayKey(now)}"
        prefs.putLong(key, prefs.getLong(key, 0L) + dt)
    }

    /**
     * Returns true when a screen-off stretch (>= 3 h) overlaps the 00:00–06:00 night window
     * by at least 2 hours — cleanly matching 9 PM → 10 AM, 12:30 AM → 8:30 AM, 2 AM → 9 AM,
     * 10 PM → 5 AM, etc., while skipping daytime naps.
     */
    private fun coversNightWindow(start: Long, end: Long): Boolean {
        if (end - start < 3 * 3_600_000L) return false
        var overlapMs = 0L
        val cal = Calendar.getInstance().apply {
            timeInMillis = start
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        while (cal.timeInMillis <= end) {
            val ws = cal.timeInMillis
            val we = ws + 6 * 3_600_000L
            val lo = max(start, ws)
            val hi = min(end, we)
            if (hi > lo) overlapMs += hi - lo
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return overlapMs >= 2 * 3_600_000L
    }

    @Synchronized
    fun tick() {
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val uptime = SystemClock.uptimeMillis()
        val dtElapsed = if (lastTickElapsed > 0) (elapsed - lastTickElapsed).coerceAtLeast(0) else 0L
        val dtUptime = if (lastTickUptime > 0) (uptime - lastTickUptime).coerceAtLeast(0) else 0L
        val dtWall = if (lastTickWall > 0) (now - lastTickWall).coerceAtLeast(0) else 0L
        val snap = BatteryReader.read(appContext, prefs)
        snapshot = snap
        snap.currentMa?.let { ma ->
            val mag = abs(ma)
            if (mag in 5.0..25_000.0) {
                recentCurrents.addLast(now to mag)
                while (recentCurrents.isNotEmpty() && now - recentCurrents.first().first > 90_000L) {
                    recentCurrents.removeFirst()
                }
            }
        }
        cpuTemp = BatteryReader.readCpuTemp()
        thermalStatus = Calc.thermalStatus(appContext)
        val level = snap.level
        val counter = snap.counterMah
        val screenOn = isScreenInteractive(appContext)

        // 1. Save full-charge readings (100% with sane charge counter).
        if (level != null && level >= 100 && counter != null && counter in 500..30_000) {
            val last = readings.lastOrNull()
            if (last == null || now - last.ts >= 3_600_000L || abs(last.mah - counter) >= 5) {
                saveReadings(readings + Reading(now, counter))
                diag("saved full-charge reading ${counter} mAh")
            }
        }

        // 2. Charge session tracking (with 2-min replug resume, boundary delta capture & smart thinning).
        val chargingSession = snap.plugged && snap.status != 4
        if (chargingSession && level != null) {
            val w = snap.powerW ?: 0.0
            val temp = snap.tempC ?: 0.0
            val mah = counter ?: 0
            val uah = mah.toLong() * 1000L
            var current = activeSession
            // Replug resume: if plugged back in within 2 min at ±1% of last saved session, continue it.
            if (current == null && sessions.isNotEmpty()) {
                val newest = sessions.maxByOrNull { it.end }
                if (newest != null && now >= newest.end && now - newest.end <= 120_000L && abs(level - newest.endLevel) <= 1) {
                    current = newest
                    saveSessions(sessions.filterNot { it.start == newest.start })
                    diag("resumed charge session from ${newest.startLevel}% -> $level%")
                }
            }
            if (current == null) {
                saveActiveSession(ChargeSession(
                    start = now, end = now, startLevel = level, endLevel = level,
                    startMah = mah, endMah = mah, peakW = w, sumW = w, nW = 1, maxTemp = temp,
                    plug = snap.plug, samples = listOf(Sample(now, level, w, temp, mah, highW = w))
                ))
            } else {
                val dtCharge = if (now > current.end && now - current.end <= 600_000L && w >= 0.5) (now - current.end) else 0L
                val lastSample = current.samples.lastOrNull()
                val samples = when {
                    lastSample == null || now - lastSample.t >= 10_000L -> {
                        val added = current.samples + Sample(now, level, w, temp, mah, highW = w)
                        if (added.size > 720) ChargeSession.thinSamples(added, 720) else added
                    }
                    w > lastSample.highW -> {
                        current.samples.dropLast(1) + lastSample.copy(highW = w)
                    }
                    else -> current.samples
                }
                // Record exact integer-% boundary chargeCounter crossings (level == endLevel + 1)
                var fb = current.firstBoundary
                var fbu = current.firstBoundaryUah
                var lb = current.lastBoundary
                var lbu = current.lastBoundaryUah
                if (level == current.endLevel + 1 && uah > 0L) {
                    if (fb < 0) {
                        fb = level
                        fbu = uah
                        lb = level
                        lbu = uah
                    } else if (level > lb) {
                        lb = level
                        lbu = uah
                    }
                }
                val fixedStartMah = if (current.startMah > 0) current.startMah else mah
                saveActiveSession(current.copy(
                    end = now, endLevel = level,
                    startMah = fixedStartMah,
                    endMah = if (mah > 0) mah else current.endMah,
                    peakW = max(current.peakW, w), sumW = current.sumW + w, nW = current.nW + 1,
                    maxTemp = max(current.maxTemp, temp), plug = snap.plug, samples = samples,
                    firstBoundary = fb, firstBoundaryUah = fbu, lastBoundary = lb, lastBoundaryUah = lbu,
                    chargingMs = current.chargingMs + dtCharge
                ))
            }
        } else if (activeSession != null) {
            val s = activeSession!!
            if (s.end - s.start >= 60_000L && (s.endLevel > s.startLevel || s.endMah > s.startMah)) {
                saveSessions(sessions + s)
                diag("charge session saved ${s.startLevel}% -> ${s.endLevel}%, cap=${s.capacityMah}")
            }
            saveActiveSession(null)
        }

        // 3. Discharge tracking (Doze-safe timestamp + elapsed/uptime + counter delta accounting).
        if (!snap.plugged && level != null) {
            val active = activeDischarge
            if (active == null) {
                val rec = DischargeRecord(
                    start = now, end = 0L, startLevel = level, endLevel = level,
                    screenOnMs = 0L, screenOffMs = 0L, deepSleepMs = 0L, totalMs = 0L,
                    fullUnplug = level >= 100,
                    screenOnNow = screenOn, lastScreenChangeTs = now,
                    startElapsed = elapsed, startUptime = uptime,
                    startMah = counter ?: 0, usedMah = 0,
                    lastTrackLevel = level
                )
                saveActiveDischarge(rec)
                prefs.lastUnplugMs = now
                val pts = JSONArray()
                persistDischargePoints(pts)
                appendPoint(pts, now, level, screenOn)
                appendTimelinePoint(now, level, charging = false, screenOn = screenOn, watts = snap.powerW ?: 0.0, tempC = snap.tempC ?: 0.0, force = true)
                lastPointsAt = now
            } else if (active.end == 0L) {
                val refTs = if (active.lastScreenChangeTs > 0L) active.lastScreenChangeTs else now
                val delta = (now - refTs).coerceAtLeast(0L)
                val nextScreenOnMs = active.screenOnMs + if (active.screenOnNow) delta else 0L
                val nextScreenOffMs = active.screenOffMs + if (!active.screenOnNow) delta else 0L
                val rebooted = active.startElapsed > 0L && (elapsed < active.startElapsed || uptime < active.startUptime)
                val startEl = if (rebooted || active.startElapsed <= 0L) elapsed else active.startElapsed
                val startUp = if (rebooted || active.startUptime <= 0L) uptime else active.startUptime
                val deep = if (rebooted) active.deepSleepMs else ((elapsed - startEl) - (uptime - startUp)).coerceAtLeast(0L)
                val total = (now - active.start).coerceAtLeast(0L)
                val sm = if (active.startMah > 0) active.startMah else (counter ?: 0)
                val usedMah = if (sm > 0 && counter != null && counter > 0 && sm >= counter) (sm - counter) else active.usedMah
                val prevTrack = if (active.lastTrackLevel >= 0) active.lastTrackLevel else -1
                val lvlDrop = if (prevTrack >= 0) (prevTrack - level).coerceAtLeast(0).toDouble() else 0.0
                val trackDelta = if (prevTrack >= 0) delta else 0L
                val updated = active.copy(
                    endLevel = level,
                    screenOnMs = nextScreenOnMs,
                    screenOffMs = nextScreenOffMs,
                    deepSleepMs = deep,
                    totalMs = total,
                    screenOnNow = screenOn,
                    lastScreenChangeTs = now,
                    startElapsed = startEl,
                    startUptime = startUp,
                    startMah = sm,
                    usedMah = usedMah,
                    screenOnDropPct = active.screenOnDropPct + if (active.screenOnNow) lvlDrop else 0.0,
                    screenOffDropPct = active.screenOffDropPct + if (!active.screenOnNow) lvlDrop else 0.0,
                    lastTrackLevel = level,
                    screenOnTrackedMs = active.screenOnTrackedMs + if (active.screenOnNow) trackDelta else 0L,
                    screenOffTrackedMs = active.screenOffTrackedMs + if (!active.screenOnNow) trackDelta else 0L
                )
                saveActiveDischarge(updated)
                if (now - lastPointsAt >= 60_000L || updated.totalMs == 0L) {
                    val pts = dischargePoints()
                    appendPoint(pts, now, level, screenOn)
                    lastPointsAt = now
                }
                appendTimelinePoint(now, level, charging = false, screenOn = screenOn, watts = snap.powerW ?: 0.0, tempC = snap.tempC ?: 0.0)
            }
        } else if (snap.plugged && activeDischarge != null && activeDischarge!!.end == 0L) {
            val active = activeDischarge!!
            val refTs = if (active.lastScreenChangeTs > 0L) active.lastScreenChangeTs else now
            val delta = (now - refTs).coerceAtLeast(0L)
            val flushedOn = active.screenOnMs + if (active.screenOnNow) delta else 0L
            val rebooted = active.startElapsed > 0L && (elapsed < active.startElapsed || uptime < active.startUptime)
            val deep = if (rebooted || active.startElapsed <= 0L) active.deepSleepMs else {
                ((elapsed - active.startElapsed) - (uptime - active.startUptime)).coerceAtLeast(0L)
            }
            val usageScreenOn = UsageReader.totalScreenOnMs(appContext, active.start)
            val total = (now - active.start).coerceAtLeast(0L)
            val finalScreenOn = if (usageScreenOn != null && usageScreenOn > flushedOn) {
                usageScreenOn.coerceAtMost(total)
            } else flushedOn.coerceAtMost(total)
            val finalUsedMah = if (active.startMah > 0 && counter != null && counter > 0 && active.startMah >= counter) {
                active.startMah - counter
            } else active.usedMah
            val finalEndLevel = level ?: active.endLevel
            val prevTrack = if (active.lastTrackLevel >= 0) active.lastTrackLevel else -1
            val lvlDrop = if (prevTrack >= 0) (prevTrack - finalEndLevel).coerceAtLeast(0).toDouble() else 0.0
            val trackDelta = if (prevTrack >= 0) delta else 0L
            val rec = active.copy(
                end = now,
                endLevel = finalEndLevel,
                screenOnMs = finalScreenOn,
                screenOffMs = (total - finalScreenOn).coerceAtLeast(0L),
                deepSleepMs = deep.coerceAtMost(total),
                totalMs = total,
                fullUnplug = active.startLevel >= 100,
                endElapsed = elapsed,
                endUptime = uptime,
                usedMah = finalUsedMah,
                screenOnDropPct = active.screenOnDropPct + if (active.screenOnNow) lvlDrop else 0.0,
                screenOffDropPct = active.screenOffDropPct + if (!active.screenOnNow) lvlDrop else 0.0,
                lastTrackLevel = finalEndLevel,
                screenOnTrackedMs = active.screenOnTrackedMs + if (active.screenOnNow) trackDelta else 0L,
                screenOffTrackedMs = active.screenOffTrackedMs + if (!active.screenOnNow) trackDelta else 0L
            )
            if (rec.totalMs >= 60_000L || rec.end - rec.start >= 60_000L) {
                val withApps = rec.copy(
                    apps = advancedStats?.apps?.take(10) ?: emptyList(),
                    screenApps = usageScreenApps(rec.start).take(10)
                )
                saveDischarges(discharges + withApps)
                lastDischarge = withApps
                prefs.lastDischarge = withApps.toJson().toString()
                prefs.lastDischargePoints = prefs.dischargePoints
                diag("discharge saved ${withApps.startLevel}% -> ${withApps.endLevel}%, screen-on ${withApps.screenOnMs}ms, deep ${withApps.deepSleepMs}ms")
            }
            saveActiveDischarge(null)
            prefs.lastUnplugMs = 0L
            if (level != null) {
                appendTimelinePoint(now, level, charging = snap.charging, screenOn = screenOn, watts = snap.powerW ?: 0.0, tempC = snap.tempC ?: 0.0, force = true)
            }
        } else if (snap.plugged && level != null) {
            appendTimelinePoint(now, level, charging = snap.charging, screenOn = screenOn, watts = snap.powerW ?: 0.0, tempC = snap.tempC ?: 0.0)
        }

        // 4. Full discharge capacity test.
        if (capRun != null && level != null) {
            val run = capRun!!
            val mah = counter ?: 0
            val delivered = if (run.startMah > 0 && mah > 0) max(0, run.startMah - mah) else 0
            val updated = run.copy(
                lastTs = now, lastLevel = level, lastMah = mah, latestLevel = level,
                usedMah = delivered, measuredMah = if (run.startMah > 0 && mah > 0) delivered else 0,
                elapsedMs = now - run.start
            )
            capRun = updated
            prefs.capRun = updated.toJson().toString()
            val drop = run.startLevel - level
            if (drop >= 50 && delivered > 0) {
                val capacity = (delivered * 100.0 / drop).roundToInt()
                if (capacity in 500..30000) {
                    val result = CapResult(now, run.startLevel, level, delivered, capacity, (now - run.start) / 3_600_000.0, delivered)
                    saveCapResults(capResults + result)
                    diag("discharge capacity test saved ${capacity} mAh after ${drop}% drop")
                    notice = "Discharge test saved: ${Calc.fmtInt(capacity)} mAh"
                }
                capRun = null
                prefs.capRun = null
            } else if (snap.plugged) {
                capRun = null
                prefs.capRun = null
                notice = "Discharge test ended: plug-in stops the test before 50% drop"
            }
        } else if (capRun != null && snap.plugged) {
            capRun = null
            prefs.capRun = null
            notice = "Discharge test ended when charger was plugged in"
        }

        // 5. Screen transition / mandatory automatic overnight drain (always enabled).
        if (lastScreenOn != screenOn) {
            handleScreenTransition(now, elapsed, uptime, snap, screenOn)
            lastScreenOn = screenOn
        }
        val candNow = readCand()
        if (candNow == null && !screenOn && !snap.plugged && level != null) {
            // Catch screen-off sessions started when unplugged after screen turned off or after a restart.
            startNightCand(now, elapsed, uptime, snap)
        } else if (candNow != null) {
            if (snap.plugged) {
                // Finalize right away if plugging in right after waking up (don't lose the whole night!).
                if (!candNow.has("ps")) {
                    candNow.put("ps", now).put("pes", elapsed).put("pus", uptime)
                        .put("pl", level ?: candNow.optInt("l"))
                        .put("pm", counter ?: candNow.optInt("m"))
                }
                finalizeCand(candNow)
                prefs.nightCand = null
            } else if (screenOn) {
                if (!candNow.has("ps")) {
                    // Process restarted while screen was turning on after Doze — stamp end right now.
                    candNow.put("ps", now).put("pes", elapsed).put("pus", uptime)
                        .put("pl", level ?: candNow.optInt("l"))
                        .put("pm", counter ?: candNow.optInt("m"))
                    prefs.nightCand = candNow.toString()
                }
                val ps = candNow.optLong("ps")
                if (now - ps >= 2 * 60_000L) {
                    finalizeCand(candNow)
                    prefs.nightCand = null
                }
            }
        }

        // 6. Battery Life Test auto-finish if plugged.
        if (prefs.lifeStart > 0 && snap.plugged) {
            stopLifeTest(isAuto = true)
        }

        // 7. Alerts.
        if (snap.plugged) {
            if (prefs.chargeAlert && level != null && level >= prefs.chargeAlertLevel && !prefs.flag("charge_fired")) {
                prefs.setFlag("charge_fired", true)
                Notifications.chargeAlert(appContext, level, prefs.chargeAlertLevel)
                diag("charge alert fired at $level%")
            }
        } else if (prefs.flag("charge_fired")) {
            prefs.setFlag("charge_fired", false)
        }
        val temp = snap.tempC
        if (temp != null) {
            if (prefs.tempAlert && temp >= prefs.tempAlertC && !prefs.flag("temp_fired")) {
                prefs.setFlag("temp_fired", true)
                Notifications.tempAlert(appContext, temp, prefs.tempAlertC)
                diag("temperature alert fired at $temp°C")
            } else if (prefs.flag("temp_fired") && temp < prefs.tempAlertC - 2) {
                prefs.setFlag("temp_fired", false)
            }
        }

        // 8. Time at 100% (Doze-safe up to 15 min interval).
        if (snap.plugged && level != null && level >= 100 && dtElapsed in 1..900_000L) {
            addFullTime(now, dtElapsed)
        }

        lastTickElapsed = elapsed
        lastTickUptime = uptime
        lastTickWall = now
        recompute()
        if (prefs.monitor) {
            runCatching { Notifications.showMonitor(appContext, this, snap, prefs) }
        }
        val widgetKey = "${snap.plugged}:${snap.charging}:${snap.full}:${snap.level}:${thermalStatus}"
        if (widgetKey != lastWidgetKey || now - lastWidgetUpdate >= 15_000L) {
            lastWidgetKey = widgetKey
            lastWidgetUpdate = now
            runCatching { WidgetUpdater.updateAll(appContext) }
        }
    }

    private fun readCand(): JSONObject? = try {
        prefs.nightCand?.let { JSONObject(it) }
    } catch (_: Throwable) { null }

    private fun startNightCand(now: Long, elapsed: Long, uptime: Long, snap: Snapshot) {
        val level = snap.level ?: return
        val c = JSONObject()
            .put("s", now).put("l", level).put("m", snap.counterMah ?: 0)
            .put("w", 0).put("es", elapsed).put("us", uptime)
        prefs.nightCand = c.toString()
        diag("screen-off candidate started at $level%")
    }

    private fun handleScreenTransition(now: Long, elapsed: Long, uptime: Long, snap: Snapshot, screenOn: Boolean) {
        val cand = readCand()
        if (screenOn && cand != null) {
            // Start a potential quick check. Do not finalize until it lasts 2 minutes (or plug-in).
            if (!cand.has("ps")) {
                cand.put("ps", now)
                cand.put("pes", elapsed)
                cand.put("pus", uptime)
                cand.put("pl", snap.level ?: cand.optInt("l"))
                cand.put("pm", snap.counterMah ?: cand.optInt("m"))
                prefs.nightCand = cand.toString()
            }
        } else if (!screenOn && cand != null) {
            if (cand.has("ps")) {
                val ps = cand.optLong("ps")
                val pause = now - ps
                if (pause < 2 * 60_000L) {
                    cand.put("w", cand.optInt("w", 0) + 1)
                    cand.remove("ps"); cand.remove("pes"); cand.remove("pus"); cand.remove("pl"); cand.remove("pm")
                    prefs.nightCand = cand.toString()
                } else {
                    finalizeCand(cand)
                    prefs.nightCand = null
                    if (!snap.plugged && snap.level != null) startNightCand(now, elapsed, uptime, snap)
                }
            }
        } else if (!screenOn && cand == null && !snap.plugged && snap.level != null) {
            startNightCand(now, elapsed, uptime, snap)
        }
    }

    private fun finalizeCand(cand: JSONObject) {
        val start = cand.optLong("s")
        val end = cand.optLong("ps", 0L)
        if (end <= start) return
        val dur = end - start
        if (dur < 3 * 3_600_000L) return
        if (!coversNightWindow(start, end)) return
        if (nights.any { abs(it.start - start) < 60_000L }) return
        val es = cand.optLong("es", 0L)
        val us = cand.optLong("us", 0L)
        val pes = cand.optLong("pes", 0L)
        val pus = cand.optLong("pus", 0L)
        val deepPct = if (es > 0L && pes >= es && pus >= us) {
            val elapsedTotal = (pes - es).coerceAtLeast(1L)
            val awake = (pus - us).coerceIn(0L, elapsedTotal)
            ((elapsedTotal - awake).toDouble() / elapsedTotal * 100.0).coerceIn(0.0, 100.0)
        } else 0.0
        val startLevel = cand.optInt("l")
        val endLevel = cand.optInt("pl", startLevel)
        val startMah = cand.optInt("m", 0)
        val endMah = cand.optInt("pm", startMah)
        val usedMah = if (startMah > 0 && endMah > 0) max(0, startMah - endMah) else 0
        val hours = dur / 3_600_000.0
        val levelDrop = max(0, startLevel - endLevel)
        val original = snapshot.capacityMah
        val rate = if (usedMah > 0 && original != null && original > 0) {
            usedMah.toDouble() / original * 100.0 / hours
        } else levelDrop.toDouble() / hours
        val night = NightRecord(
            start = start, end = end, startLevel = startLevel, endLevel = endLevel,
            usedMah = usedMah, rate = rate, wakeChecks = cand.optInt("w", 0),
            deepSleepPct = deepPct, createdAt = System.currentTimeMillis()
        )
        saveNights(nights + night)
        if (prefs.nightNotify) Notifications.morningSummary(appContext, night)
        diag("overnight saved ${startLevel}%->${endLevel}% rate=${Calc.fmtNumber(rate)}%/h deep=${Calc.fmtNumber(deepPct, 0)}%")
    }

    private fun usageScreenApps(since: Long): List<AppUse> {
        val map = UsageReader.screenTimeByPackage(appContext, since)
        return map.entries.sortedByDescending { it.value }.filter { it.value >= 60_000L }.map {
            AppUse(it.key, UsageReader.label(appContext, it.key), 0.0, it.value)
        }
    }

    fun usageScreenAppsNow(): List<AppUse> {
        val since = activeDischarge?.start ?: lastDischarge?.start ?: (System.currentTimeMillis() - 24 * 3_600_000L)
        return usageScreenApps(since)
    }

    @Synchronized
    fun parseAdvanced(text: String, source: String): String {
        val stats = AdvancedParser.parse(appContext, text, source)
        val looksLikeCheckin = text.contains(",vers,") || text.contains(",pws,") || text.contains(",pwi,")
        if (!looksLikeCheckin) {
            return "That is not a batterystats checkin file. Save the output of dumpsys batterystats --checkin."
        }
        advancedStats = stats
        prefs.statsJson = stats.toJson().toString()
        runCatching {
            db.recordAppDrainSnapshot(stats)
            appDrainSnapshots = db.loadAppDrainSnapshots(System.currentTimeMillis() - 60L * 86_400_000L)
        }
        diag("advanced stats loaded from $source: ${stats.apps.size} apps, ${stats.wakelocks.size} wakelocks")
        bump()
        return if (stats.apps.isEmpty() && stats.wakelocks.isEmpty())
            "Loaded battery stats, but there is no app use since the last full charge yet."
        else "Loaded ${Calc.plural(stats.apps.size, "app")} and ${Calc.plural(stats.wakelocks.size, "wakelock")}."
    }

    @Synchronized
    fun saveAdvanced(stats: AdvancedStats, source: String) {
        advancedStats = stats
        prefs.statsJson = stats.toJson().toString()
        runCatching {
            db.recordAppDrainSnapshot(stats)
            appDrainSnapshots = db.loadAppDrainSnapshots(System.currentTimeMillis() - 60L * 86_400_000L)
        }
        diag("advanced stats loaded from $source: ${stats.apps.size} apps, ${stats.wakelocks.size} wakelocks")
        bump()
    }

    // ── Tests ────────────────────────────────────────────────────────────────

    @Synchronized
    fun startCapTest(): String? {
        val s = snapshot
        if (s.plugged) return "Unplug the charger first."
        if (s.level != 100) return "Charge to 100% first, then unplug and start the test."
        if (s.counterMah == null || s.counterMah <= 0) return "Charge counter is not available on this phone."
        if (capRun != null) return "A discharge test is already running."
        val run = CapRun(System.currentTimeMillis(), 100, s.counterMah, System.currentTimeMillis(), 100, s.counterMah, 100, 0, 0, 0)
        capRun = run
        prefs.capRun = run.toJson().toString()
        diag("discharge capacity test started")
        bump()
        return null
    }

    @Synchronized
    fun stopCapTest() {
        val run = capRun ?: return
        val level = snapshot.level
        val mah = snapshot.counterMah
        if (level != null && mah != null && run.startMah > 0) {
            val delivered = max(0, run.startMah - mah)
            val drop = run.startLevel - level
            if (drop >= 50 && delivered > 0) {
                val capacity = (delivered * 100.0 / drop).roundToInt()
                if (capacity in 500..30000) {
                    saveCapResults(capResults + CapResult(
                        System.currentTimeMillis(), run.startLevel, level, delivered, capacity,
                        (System.currentTimeMillis() - run.start) / 3_600_000.0, delivered
                    ))
                    notice = "Discharge test saved: ${fmt(capacity)} mAh"
                }
            } else {
                notice = "Discharge test discarded: needs at least a 50% drop."
            }
        }
        capRun = null
        prefs.capRun = null
        bump()
    }

    @Synchronized
    fun startLifeTest(): String? {
        val s = snapshot
        if (s.plugged) return "Unplug the charger before starting the test."
        if (s.level == null) return "Battery level is not available."
        if (prefs.lifeStart > 0) return "A battery life test is already running."
        prefs.lifeStart = System.currentTimeMillis()
        prefs.lifeLevel = s.level
        applyTestBrightness()
        diag("battery life test started at ${s.level}%")
        bump()
        return null
    }

    @Synchronized
    fun stopLifeTest(isAuto: Boolean = false) {
        val start = prefs.lifeStart
        if (start <= 0) return
        val level = snapshot.level
        val startLevel = prefs.lifeLevel
        val elapsedMin = (System.currentTimeMillis() - start) / 60_000.0
        val used = if (level != null) max(0, startLevel - level) else 0
        if (elapsedMin >= 15.0 && used >= 1) {
            val hours = elapsedMin / 60.0
            val rate = used / hours
            val projected = if (rate > 0) (100.0 / rate * 3_600_000L).toLong() else 0L
            val result = LifeResult(
                t = System.currentTimeMillis(), device = "${Build.MANUFACTURER} ${Build.MODEL}",
                minutes = elapsedMin, usedPct = used, ratePerHour = rate, projectedMs = projected,
                brightness = if (prefs.brightSaved) prefs.brightValue else -1
            )
            saveLifeResults(lifeResults + result)
            notice = "Battery life test saved."
            diag("life test saved ${Calc.fmtNumber(rate)}%/h from ${Calc.fmtNumber(elapsedMin, 1)} min")
        } else {
            notice = if (isAuto) "Life test ended when charger was plugged in."
            else "Life test discarded: needs at least 15 minutes and 1% battery used."
        }
        prefs.lifeStart = 0L
        restoreTestBrightness()
        bump()
    }

    private fun applyTestBrightness() {
        try {
            if (Settings.System.canWrite(appContext)) {
                if (!prefs.brightSaved) {
                    prefs.brightMode = Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
                    prefs.brightValue = Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                    prefs.brightSaved = true
                }
                Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                val max = 255
                // ~50% of the brightness range; preserve the system max where reported.
                val target = (max * 0.5).roundToInt()
                Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, target)
            }
        } catch (_: Throwable) {}
    }

    private fun restoreTestBrightness() {
        try {
            if (prefs.brightSaved && Settings.System.canWrite(appContext)) {
                Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, prefs.brightValue)
                Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, prefs.brightMode)
            }
        } catch (_: Throwable) {}
        prefs.brightSaved = false
    }

    fun startManualDrain() {
        val s = snapshot
        prefs.drainStart = System.currentTimeMillis()
        prefs.drainLevel = s.level ?: 0
        prefs.drainMah = s.counterMah ?: -1
        bump()
    }

    fun stopManualDrain() {
        prefs.drainStart = 0L
        prefs.drainLevel = 0
        prefs.drainMah = -1
        bump()
    }

    // ── Settings mutations ──────────────────────────────────────────────────

    @Synchronized
    fun setMonitor(enabled: Boolean) {
        prefs.monitor = enabled
        if (enabled) {
            MonitorJob.schedule(appContext)
            MonitorJob.startMonitor(appContext)
            Notifications.showMonitor(appContext, snapshot, prefs)
        } else {
            MonitorJob.cancel(appContext)
            MonitorJob.stopMonitor(appContext)
            (appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).cancel(Notifications.ID_MONITOR)
        }
        bump()
    }

    // ── Sharing / diagnostics ───────────────────────────────────────────────

    fun buildDiagnostics(): String {
        val s = snapshot
        val sb = StringBuilder()
        sb.appendLine("Battery Health — Diagnostics")
        sb.appendLine("Generated: ${SimpleDateFormat("d MMM yyyy, HH:mm:ss", Locale.US).format(Date())}")
        sb.appendLine("App: ${AppUpdater.currentVersion(appContext)} (${AppUpdater.currentVersionCode(appContext)}) · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine()
        sb.appendLine("— Battery now —")
        sb.appendLine("Level: ${s.level?.let { "$it%" } ?: "Not available"}")
        sb.appendLine("Status: ${s.statusLabel} · ${s.plugLabel}")
        sb.appendLine("Charge counter: ${Calc.fmtMah(s.counterMah)}")
        sb.appendLine("Original capacity: ${Calc.fmtMah(s.capacityMah)}")
        val voltLine = when {
            s.voltageMv != null -> "${Calc.fmtNumber(s.voltageMv / 1000.0, 3)} V"
            s.rawVoltage != null -> "Not available (raw=${s.rawVoltage})"
            else -> "Not available"
        }
        sb.appendLine("Voltage: $voltLine")
        sb.appendLine("Temperature: ${Calc.fmtTemp(s.tempC)}")
        sb.appendLine("Current: ${s.currentMa?.let { Calc.fmtNumber(it) + " mA" } ?: "Not available"}")
        sb.appendLine("Chip: full=${s.chip.fullMah ?: "n/a"} design=${s.chip.designMah ?: "n/a"} cycles=${s.chip.cycles ?: "n/a"} soh=${s.chip.soh ?: "n/a"}")
        sb.appendLine("Real health: ${health.healthPct?.let { Calc.fmtNumber(it) + "%" } ?: "not measured"} · ${health.confidence}")
        sb.appendLine("Sessions saved: ${sessions.size} · readings: ${readings.size} · discharges: ${discharges.size}")
        sb.appendLine("Database: ${db.tableSummary()}")
        sb.appendLine("Monitor: ${prefs.monitor} · Advanced stats: ${advancedStats?.source ?: "none"}")
        sb.appendLine()
        sb.appendLine("— Raw sensors —")
        sb.appendLine("EXTRA_VOLTAGE raw: ${s.rawVoltage ?: "n/a"}")
        sb.appendLine("CURRENT_NOW raw: ${s.rawCurrentUa ?: "n/a"}")
        sb.appendLine("CHARGE_COUNTER raw: ${BatteryReader.readRawChargeCounter(appContext) ?: "n/a"}")
        val (totalNodes, readableNodes) = BatteryReader.probeSensorNodes()
        if (readableNodes.isEmpty()) {
            sb.appendLine("Sysfs readable (0/$totalNodes): none (blocked)")
        } else {
            sb.appendLine("Sysfs readable (${readableNodes.size}/$totalNodes):")
            readableNodes.forEach { (node, value) -> sb.appendLine("  $node = $value") }
        }
        sb.appendLine()
        sb.appendLine("— Diagnostics log —")
        sb.append(prefs.diagLog.takeLast(6000))
        return sb.toString()
    }

    fun writeDiagnosticsFile(): File {
        val dir = File(appContext.cacheDir, "share").apply { mkdirs() }
        val name = "battery-diagnostics-${SimpleDateFormat("MMdd-HHmm", Locale.US).format(Date())}.txt"
        val f = File(dir, name)
        f.writeText(buildDiagnostics())
        return f
    }

    @Synchronized
    fun reloadFromPrefs() {
        Calc.useFahrenheit = prefs.useFahrenheit
        activeSession = prefs.activeSession?.let { runCatching { ChargeSession.fromJson(JSONObject(it)) }.getOrNull() }
        activeDischarge = prefs.activeDischarge?.let { runCatching { DischargeRecord.fromJson(JSONObject(it)) }.getOrNull() }
        lastDischarge = prefs.lastDischarge?.let { runCatching { DischargeRecord.fromJson(JSONObject(it)) }.getOrNull() }
        capRun = prefs.capRun?.let { runCatching { CapRun.fromJson(JSONObject(it)) }.getOrNull() }
        loadFromDb()
        recompute()
    }

    @Synchronized
    fun applyRestoredData(
        newReadings: List<Reading>,
        newSessions: List<ChargeSession>,
        newDischarges: List<DischargeRecord>,
        newCapResults: List<CapResult>,
        newNights: List<NightRecord>,
        newLifeResults: List<LifeResult>,
        newTimeline: List<TimelinePoint>
    ) {
        saveReadings(newReadings)
        saveSessions(newSessions)
        saveDischarges(newDischarges)
        saveCapResults(newCapResults)
        saveNights(newNights)
        saveLifeResults(newLifeResults)
        timelineCache = newTimeline.takeLast(10_000)
        runCatching { db.replaceTimelinePoints(timelineCache) }
        recompute()
    }

    @Synchronized
    fun clearReadings() {
        readings = emptyList()
        prefs.readings = ""
        runCatching { db.replaceReadings(emptyList()) }
        recompute()
    }

    @Synchronized
    fun clearDischarges() {
        discharges = emptyList()
        activeDischarge = null
        lastDischarge = null
        timelineCache = emptyList()
        prefs.discharges = "[]"
        prefs.activeDischarge = null
        prefs.lastDischarge = null
        prefs.dischargePoints = "[]"
        prefs.lastDischargePoints = "[]"
        prefs.timelinePoints = "[]"
        runCatching {
            db.replaceDischarges(emptyList())
            db.replaceTimelinePoints(emptyList())
        }
        recompute()
    }

    @Synchronized
    fun clearTests() {
        capResults = emptyList()
        capRun = null
        lifeResults = emptyList()
        prefs.capResults = "[]"
        prefs.capRun = null
        prefs.lifeResults = "[]"
        prefs.lifeStart = 0L
        prefs.brightSaved = false
        runCatching {
            db.replaceCapResults(emptyList())
            db.replaceLifeResults(emptyList())
        }
        recompute()
    }

    @Synchronized
    fun clearNights() {
        nights = emptyList()
        prefs.nights = "[]"
        prefs.nightCand = null
        prefs.drainStart = 0L
        runCatching { db.replaceNights(emptyList()) }
        recompute()
    }

    @Synchronized
    fun deleteSession(startKey: Long): Boolean {
        val next = sessions.filterNot { it.start == startKey }
        val removedSaved = next.size != sessions.size
        val removedActive = activeSession?.start == startKey
        if (!removedSaved && !removedActive) return false
        if (removedSaved) saveSessions(next)
        if (removedActive) saveActiveSession(null)
        diag("charge session deleted start=$startKey")
        recompute()
        return true
    }

    @Synchronized
    fun deleteDischarge(startKey: Long): Boolean {
        if (activeDischarge?.start == startKey) return false
        val next = discharges.filterNot { it.start == startKey }
        if (next.size == discharges.size) return false
        saveDischarges(next)
        if (lastDischarge?.start == startKey) {
            val replacement = next.maxByOrNull { it.end }
            lastDischarge = replacement
            prefs.lastDischarge = replacement?.toJson()?.toString()
            prefs.lastDischargePoints = "[]"
        }
        diag("discharge deleted start=$startKey")
        recompute()
        return true
    }

    @Synchronized
    fun deleteReading(ts: Long): Boolean {
        val next = readings.filterNot { it.ts == ts }
        if (next.size == readings.size) return false
        saveReadings(next)
        diag("full-charge reading deleted ts=$ts")
        recompute()
        return true
    }

    @Synchronized
    fun deleteNight(startKey: Long): Boolean {
        val next = nights.filterNot { it.start == startKey }
        if (next.size == nights.size) return false
        saveNights(next)
        diag("overnight record deleted start=$startKey")
        recompute()
        return true
    }

    @Synchronized
    fun clearSessionsOnly() {
        sessions = emptyList()
        activeSession = null
        prefs.sessions = "[]"
        prefs.activeSession = null
        runCatching { db.replaceSessions(emptyList()) }
        recompute()
    }

    @Synchronized
    fun resetAllData(includeSetup: Boolean = false) {
        prefs.sessions = "[]"
        prefs.readings = ""
        prefs.capResults = "[]"
        prefs.lifeResults = "[]"
        prefs.nights = "[]"
        prefs.discharges = "[]"
        prefs.lastDischarge = null
        prefs.lastDischargePoints = "[]"
        prefs.dischargePoints = "[]"
        prefs.timelinePoints = "[]"
        timelineCache = emptyList()
        appDrainSnapshots = emptyList()
        monitorEvents = emptyList()
        runCatching { db.clearAll() }
        prefs.capRun = null
        prefs.activeSession = null
        prefs.activeDischarge = null
        prefs.nightCand = null
        prefs.lifeStart = 0L
        prefs.lifeLevel = 0
        prefs.brightSaved = false
        prefs.drainStart = 0L; prefs.drainLevel = 0; prefs.drainMah = -1
        prefs.lastUnplugMs = 0L
        prefs.settingsPct = 0
        prefs.designMah = 0
        prefs.chargeLimit = 0
        prefs.chargeAlert = true; prefs.chargeAlertLevel = 80
        prefs.tempAlert = true; prefs.tempAlertC = 42
        prefs.nightAuto = true; prefs.nightNotify = true
        prefs.calibrationTipDismissed = false
        prefs.bestCareScore = 0
        prefs.setFlag("charge_fired", false); prefs.setFlag("temp_fired", false)
        if (includeSetup) { prefs.setupDone = false; prefs.setupStep = 0 }
        // Drop any day-keyed time-at-100% counters as part of the full reset.
        val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        for (i in 0 until 7) {
            val c = Calendar.getInstance().apply { timeInMillis = System.currentTimeMillis() - i * 86_400_000L }
            val key = "full_ms_${dayFmt.format(c.time)}"
            prefs.sp.edit().remove(key).apply()
        }
        reloadFromPrefs()
        diag("data reset")
    }

    companion object {
        val DEFAULT_CHARGER_TAGS = listOf("Wall adapter", "Fast charger", "Power bank", "Car", "Wireless", "USB PC")
        @Volatile private var instance: AppRepo? = null
        fun get(context: Context): AppRepo {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: AppRepo(context.applicationContext).also { instance = it }
            }
        }
    }
}

private fun fmt(v: Int): String = Calc.fmtInt(v)
