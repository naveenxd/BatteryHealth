package `in`.xd.batteryHealth

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

data class ChipInfo(
    val fullMah: Int? = null,
    val designMah: Int? = null,
    val cycles: Int? = null,
    val soh: Double? = null,
    val cyclesSource: String? = null
)

data class Snapshot(
    val level: Int?,
    val status: Int,
    val plug: Int,
    val voltageMv: Int?,
    val tempC: Double?,
    val counterMah: Int?,
    val currentMa: Double?,
    val rawCurrentUa: Long?,
    val technology: String?,
    val healthFlag: Int,
    val capacityMah: Int?,
    val chip: ChipInfo,
    val cells: Int,
    val ts: Long,
    val etaPhoneMs: Long?,
    val rawVoltage: Int? = null,
    val estimatedVoltageMv: Int? = null
) {
    val charging: Boolean get() = plugged && (status == 2 || status == 5)
    val full: Boolean get() = plugged && (status == 5 || level == 100)
    val plugged: Boolean get() = plug != 0
    val statusLabel: String
        get() = when (status) {
            2 -> "Charging"
            3 -> "Discharging"
            4 -> "Not Charging"
            5 -> "Full"
            else -> "Unknown"
        }
    val plugLabel: String
        get() = when (plug) {
            1 -> "AC"
            2 -> "USB"
            4 -> "Wireless"
            8 -> "Dock"
            else -> "On Battery"
        }
    /** True when watts use a nominal cell-voltage estimate (corrupt driver voltage). */
    val powerIsEstimated: Boolean
        get() = voltageMv == null && estimatedVoltageMv != null && currentMa != null

    /** Watts into the battery while charging, watts out while discharging. */
    val powerW: Double?
        get() {
            val c = currentMa ?: return null
            val v = voltageMv ?: estimatedVoltageMv ?: return null
            return abs(c) * v * cells / 1_000_000.0
        }
    val perCellVoltage: Double? get() = voltageMv?.let { it / 1000.0 }
    val healthFlagLabel: String
        get() = when (healthFlag) {
            2 -> "Good"
            3 -> "Overheat"
            4 -> "Dead"
            5 -> "Over Voltage"
            6 -> "Failure"
            7 -> "Cold"
            else -> "Unknown"
        }
    val cellLabel: String
        get() = when (cells) {
            2 -> "Dual cell"
            1 -> "Single cell"
            else -> "Unknown"
        }
}

data class Reading(val ts: Long, val mah: Int) {
    fun toJson(): JSONObject = JSONObject().put("t", ts).put("b", mah)
    companion object {
        fun fromJson(o: JSONObject) = Reading(o.getLong("t"), o.getInt("b"))
        fun encode(list: List<Reading>): String {
            val a = JSONArray()
            list.forEach { a.put(it.toJson()) }
            return a.toString()
        }
        fun decode(s: String?): List<Reading> = try {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }.sortedBy { it.ts }
        } catch (_: Throwable) { emptyList() }
    }
}

data class Sample(
    val t: Long,
    val level: Int,
    val watts: Double,
    val tempC: Double,
    val counterMah: Int,
    val highW: Double = watts
) {
    val isCharging: Boolean get() = maxOf(watts, highW) >= 0.5
    fun toJson(): JSONArray = JSONArray().put(t).put(level).put(watts).put(tempC).put(counterMah).let { a ->
        if (highW > watts + 0.05) a.put(highW) else a
    }
    companion object {
        fun fromJson(a: JSONArray): Sample {
            val w = a.optDouble(2, 0.0).takeIf { !it.isNaN() } ?: 0.0
            val hw = a.optDouble(5, w).takeIf { !it.isNaN() } ?: w
            return Sample(a.optLong(0), a.optInt(1), w, a.optDouble(3, 0.0), a.optInt(4), maxOf(w, hw))
        }
    }
}

data class ChargeSession(
    val start: Long,
    val end: Long,
    val startLevel: Int,
    val endLevel: Int,
    val startMah: Int,
    val endMah: Int,
    val peakW: Double,
    val sumW: Double,
    val nW: Int,
    val maxTemp: Double,
    val plug: Int,
    val samples: List<Sample> = emptyList(),
    val firstBoundary: Int = -1,
    val firstBoundaryUah: Long = 0L,
    val lastBoundary: Int = -1,
    val lastBoundaryUah: Long = 0L,
    val chargingMs: Long = 0L,
    val tag: String = ""
) {
    val durationMs: Long get() = (end - start).coerceAtLeast(0)
    val effectiveChargingMs: Long get() = if (chargingMs > 0L) chargingMs else durationMs
    val avgW: Double get() = if (nW > 0) sumW / nW else 0.0
    val addedMah: Int get() = (endMah - startMah).coerceAtLeast(0)
    val boundarySpan: Int
        get() = if (firstBoundary >= 0 && lastBoundary > firstBoundary) lastBoundary - firstBoundary else 0
    val capacitySpan: Int
        get() = if (boundarySpan >= 15) boundarySpan else (endLevel - startLevel).coerceAtLeast(0)
    val capacityMah: Int?
        get() {
            // Prefer exact integer-% boundary chargeCounter deltas (ColorOS Enhancer method: >=15% span & >=20% charge).
            val gain = (endLevel - startLevel).coerceAtLeast(0)
            if (boundarySpan >= 15 && maxOf(boundarySpan, gain) >= 20 && lastBoundaryUah > firstBoundaryUah && firstBoundaryUah > 0L) {
                val cap = ((lastBoundaryUah - firstBoundaryUah) / 10.0) / boundarySpan.toDouble()
                if (cap in 500.0..30_000.0) return cap.roundToInt()
            }
            // Legacy fallback for older sessions saved before boundary tracking.
            if (gain < 60) return null
            val dm = endMah - startMah
            val raw = if (dm > 0) dm.toDouble() else addedMahFallback()
            val cap = raw * 100.0 / gain
            return if (cap in 500.0..30_000.0) cap.roundToInt() else null
        }
    private fun addedMahFallback(): Double = (sumW * durationMs / 3_600_000.0) / 4.0

    fun toJson(): JSONObject {
        val a = JSONArray()
        samples.forEach { a.put(it.toJson()) }
        return JSONObject()
            .put("start", start).put("end", end)
            .put("sl", startLevel).put("el", endLevel)
            .put("sm", startMah).put("em", endMah)
            .put("pw", peakW).put("sw", sumW).put("nw", nW)
            .put("mt", maxTemp).put("pt", plug).put("s", a)
            .put("fb", firstBoundary).put("fbu", firstBoundaryUah)
            .put("lb", lastBoundary).put("lbu", lastBoundaryUah)
            .put("cm", chargingMs)
            .also { if (tag.isNotBlank()) it.put("tag", tag.trim()) }
    }

    companion object {
        /** Smart curve compression preserving peak-watt point & weighting power/level/temp inflections. */
        fun thinSamples(list: List<Sample>, maxPoints: Int): List<Sample> {
            if (list.size <= maxPoints || maxPoints < 4) return list
            val work = list.toMutableList()
            while (work.size > maxPoints) {
                var peakIdx = 0
                for (i in 1 until work.size) {
                    if (work[i].highW > work[peakIdx].highW) peakIdx = i
                }
                var minWeight = Double.MAX_VALUE
                var removeIdx = 1
                for (i in 1 until work.lastIndex) {
                    if (i == peakIdx) continue
                    val prev = work[i - 1]
                    val cur = work[i]
                    val next = work[i + 1]
                    val spanMs = (next.t - prev.t).coerceAtLeast(1L).toDouble()
                    val frac = (cur.t - prev.t) / spanMs
                    val wDiff = abs((cur.watts - prev.watts) - (next.watts - prev.watts) * frac)
                    val highDiff = ((cur.highW - cur.watts) - maxOf(prev.highW - prev.watts, next.highW - next.watts)).coerceAtLeast(0.0)
                    val lDiff = abs((cur.level - prev.level) - (next.level - prev.level) * frac)
                    val tDiff = if (cur.tempC > 0.0 && prev.tempC > 0.0 && next.tempC > 0.0) {
                        abs((cur.tempC - prev.tempC) - (next.tempC - prev.tempC) * frac) * 2.0
                    } else 0.0
                    val weight = (wDiff + highDiff + lDiff + tDiff + 0.05) * (spanMs / 1000.0)
                    if (weight < minWeight) {
                        minWeight = weight
                        removeIdx = i
                    }
                }
                work.removeAt(removeIdx)
            }
            return work
        }

        fun fromJson(o: JSONObject): ChargeSession {
            val samples = mutableListOf<Sample>()
            val a = o.optJSONArray("s") ?: JSONArray()
            for (i in 0 until a.length()) {
                val x = a.optJSONArray(i) ?: continue
                samples.add(Sample.fromJson(x))
            }
            return ChargeSession(
                start = o.optLong("start"),
                end = o.optLong("end"),
                startLevel = o.optInt("sl"),
                endLevel = o.optInt("el"),
                startMah = o.optInt("sm"),
                endMah = o.optInt("em"),
                peakW = o.optDouble("pw", 0.0),
                sumW = o.optDouble("sw", 0.0),
                nW = o.optInt("nw"),
                maxTemp = o.optDouble("mt", 0.0),
                plug = o.optInt("pt", 0),
                samples = samples,
                firstBoundary = o.optInt("fb", -1),
                firstBoundaryUah = o.optLong("fbu", 0L),
                lastBoundary = o.optInt("lb", -1),
                lastBoundaryUah = o.optLong("lbu", 0L),
                chargingMs = o.optLong("cm", 0L),
                tag = o.optString("tag", "").trim()
            )
        }
        fun encode(list: List<ChargeSession>): String {
            val a = JSONArray()
            list.forEach { a.put(it.toJson()) }
            return a.toString()
        }
        fun decode(s: String?): List<ChargeSession> = try {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).mapNotNull { runCatching { fromJson(a.getJSONObject(it)) }.getOrNull() }
        } catch (_: Throwable) { emptyList() }
    }
}

data class AppUse(val pkg: String, val label: String, val mah: Double, val screenMs: Long = 0) {
    fun toJson(): JSONObject = JSONObject().put("p", pkg).put("l", label).put("m", mah).put("t", screenMs)
    companion object {
        fun fromJson(o: JSONObject) = AppUse(o.optString("p"), o.optString("l"), o.optDouble("m", 0.0), o.optLong("t", 0))
        fun encodeList(list: List<AppUse>): JSONArray {
            val a = JSONArray()
            list.forEach { a.put(it.toJson()) }
            return a
        }
        fun decodeList(a: JSONArray?): List<AppUse> {
            val out = mutableListOf<AppUse>()
            if (a == null) return out
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                out.add(fromJson(o))
            }
            return out
        }
    }
}

data class TimelinePoint(
    val ts: Long,
    val level: Int,
    val charging: Boolean,
    val screenOn: Boolean,
    val watts: Double = 0.0,
    val tempC: Double = 0.0
) {
    fun toJson(): JSONArray = JSONArray()
        .put(ts)
        .put(level)
        .put(if (charging) 1 else 0)
        .put(if (screenOn) 1 else 0)
        .put(watts)
        .put(tempC)

    companion object {
        fun fromJson(a: JSONArray): TimelinePoint? {
            val ts = a.optLong(0, 0L)
            if (ts <= 0L) return null
            return TimelinePoint(
                ts = ts,
                level = a.optInt(1, 0).coerceIn(0, 100),
                charging = a.optInt(2, 0) == 1,
                screenOn = a.optInt(3, 0) == 1,
                watts = a.optDouble(4, 0.0).takeIf { !it.isNaN() } ?: 0.0,
                tempC = a.optDouble(5, 0.0).takeIf { !it.isNaN() } ?: 0.0
            )
        }

        fun encode(list: List<TimelinePoint>): String {
            val a = JSONArray()
            list.forEach { a.put(it.toJson()) }
            return a.toString()
        }

        fun decode(s: String?): List<TimelinePoint> = try {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).mapNotNull { a.optJSONArray(it)?.let(::fromJson) }.sortedBy { it.ts }
        } catch (_: Throwable) { emptyList() }
    }
}

data class DischargeRecord(
    val start: Long,
    val end: Long,
    val startLevel: Int,
    val endLevel: Int,
    val screenOnMs: Long,
    val screenOffMs: Long,
    val deepSleepMs: Long,
    val totalMs: Long,
    val fullUnplug: Boolean,
    val apps: List<AppUse> = emptyList(),
    val screenApps: List<AppUse> = emptyList(),
    val screenOnNow: Boolean = false,
    val lastScreenChangeTs: Long = 0L,
    val startElapsed: Long = 0L,
    val startUptime: Long = 0L,
    val endElapsed: Long = 0L,
    val endUptime: Long = 0L,
    val startMah: Int = 0,
    val usedMah: Int = 0,
    val screenOnDropPct: Double = 0.0,
    val screenOffDropPct: Double = 0.0,
    val lastTrackLevel: Int = -1,
    val screenOnTrackedMs: Long = 0L,
    val screenOffTrackedMs: Long = 0L
) {
    val levelDrop: Int get() = (startLevel - endLevel).coerceAtLeast(0)
    val complete: Boolean get() = end > 0

    fun liveTotalMs(now: Long): Long =
        if (end > 0L) totalMs.takeIf { it > 0L } ?: (end - start).coerceAtLeast(0L)
        else (now - start).coerceAtLeast(totalMs).coerceAtLeast(0L)

    fun liveScreenOnMs(now: Long): Long =
        if (end > 0L || !screenOnNow || lastScreenChangeTs <= 0L) screenOnMs
        else screenOnMs + (now - lastScreenChangeTs).coerceAtLeast(0L)

    fun liveScreenOffMs(now: Long): Long =
        if (end > 0L || screenOnNow || lastScreenChangeTs <= 0L) screenOffMs
        else screenOffMs + (now - lastScreenChangeTs).coerceAtLeast(0L)

    fun liveDeepSleepMs(nowElapsed: Long, nowUptime: Long): Long {
        if (startElapsed <= 0L) return deepSleepMs
        val ee = if (endElapsed > 0L) endElapsed else nowElapsed
        val eu = if (endUptime > 0L) endUptime else nowUptime
        if (ee < startElapsed || eu < startUptime) return deepSleepMs
        val raw = (ee - startElapsed) - (eu - startUptime)
        return raw.coerceAtLeast(0L)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("s", start).put("e", end).put("sl", startLevel).put("el", endLevel)
        .put("on", screenOnMs).put("of", screenOffMs).put("dp", deepSleepMs).put("tm", totalMs)
        .put("fu", fullUnplug).put("ap", AppUse.encodeList(apps)).put("as", AppUse.encodeList(screenApps))
        .put("son", screenOnNow).put("lsc", lastScreenChangeTs)
        .put("se", startElapsed).put("su", startUptime).put("ee", endElapsed).put("eu", endUptime)
        .put("sm", startMah).put("um", usedMah)
        .put("sond", screenOnDropPct).put("sofd", screenOffDropPct).put("ltl", lastTrackLevel)
        .put("sontm", screenOnTrackedMs).put("softm", screenOffTrackedMs)

    companion object {
        fun fromJson(o: JSONObject) = DischargeRecord(
            o.optLong("s"), o.optLong("e"), o.optInt("sl"), o.optInt("el"),
            o.optLong("on"), o.optLong("of"), o.optLong("dp"), o.optLong("tm"),
            o.optBoolean("fu"), AppUse.decodeList(o.optJSONArray("ap")), AppUse.decodeList(o.optJSONArray("as")),
            o.optBoolean("son", false), o.optLong("lsc", 0L),
            o.optLong("se", 0L), o.optLong("su", 0L), o.optLong("ee", 0L), o.optLong("eu", 0L),
            o.optInt("sm", 0), o.optInt("um", 0),
            o.optDouble("sond", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            o.optDouble("sofd", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            o.optInt("ltl", -1),
            o.optLong("sontm", 0L),
            o.optLong("softm", 0L)
        )
        fun encode(list: List<DischargeRecord>): String {
            val a = JSONArray()
            list.forEach { a.put(it.toJson()) }
            return a.toString()
        }
        fun decode(s: String?): List<DischargeRecord> = try {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).mapNotNull { runCatching { fromJson(a.getJSONObject(it)) }.getOrNull() }
        } catch (_: Throwable) { emptyList() }
    }
}

data class CapResult(
    val t: Long, val startLevel: Int, val endLevel: Int,
    val usedMah: Int, val capacityMah: Int, val hours: Double, val measuredMah: Int
) {
    val drop: Int get() = (startLevel - endLevel).coerceAtLeast(0)
    fun toJson(): JSONObject = JSONObject().put("t", t).put("sl", startLevel).put("el", endLevel)
        .put("u", usedMah).put("c", capacityMah).put("h", hours).put("m", measuredMah)
    companion object {
        fun fromJson(o: JSONObject) = CapResult(o.optLong("t"), o.optInt("sl"), o.optInt("el"), o.optInt("u"), o.optInt("c"), o.optDouble("h", 0.0), o.optInt("m", 0))
        fun encode(list: List<CapResult>): String {
            val a = JSONArray(); list.forEach { a.put(it.toJson()) }; return a.toString()
        }
        fun decode(s: String?): List<CapResult> = try {
            val a = JSONArray(s ?: "[]"); (0 until a.length()).mapNotNull { runCatching { fromJson(a.getJSONObject(it)) }.getOrNull() }
        } catch (_: Throwable) { emptyList() }
    }
}

data class CapRun(
    val start: Long, val startLevel: Int, val startMah: Int,
    val lastTs: Long, val lastLevel: Int, val lastMah: Int, val latestLevel: Int,
    val usedMah: Int, val measuredMah: Int, val elapsedMs: Long
) {
    fun toJson(): JSONObject = JSONObject().put("s", start).put("sl", startLevel).put("sm", startMah)
        .put("lt", lastTs).put("la", lastLevel).put("lm", lastMah).put("ll", latestLevel)
        .put("u", usedMah).put("mm", measuredMah).put("ms", elapsedMs)
    companion object {
        fun fromJson(o: JSONObject) = CapRun(
            o.optLong("s"), o.optInt("sl"), o.optInt("sm"), o.optLong("lt"), o.optInt("la"),
            o.optInt("lm"), o.optInt("ll"), o.optInt("u"), o.optInt("mm"), o.optLong("ms")
        )
    }
}

data class NightRecord(
    val start: Long, val end: Long, val startLevel: Int, val endLevel: Int,
    val usedMah: Int, val rate: Double, val wakeChecks: Int, val deepSleepPct: Double, val createdAt: Long
) {
    val hours: Double get() = ((end - start).coerceAtLeast(0)) / 3_600_000.0
    fun toJson(): JSONObject = JSONObject().put("s", start).put("e", end).put("sl", startLevel).put("el", endLevel)
        .put("u", usedMah).put("r", rate).put("w", wakeChecks).put("d", deepSleepPct).put("c", createdAt)
    companion object {
        fun fromJson(o: JSONObject) = NightRecord(o.optLong("s"), o.optLong("e"), o.optInt("sl"), o.optInt("el"), o.optInt("u"), o.optDouble("r", 0.0), o.optInt("w"), o.optDouble("d", 0.0), o.optLong("c"))
        fun encode(list: List<NightRecord>): String { val a = JSONArray(); list.forEach { a.put(it.toJson()) }; return a.toString() }
        fun decode(s: String?): List<NightRecord> = try {
            val a = JSONArray(s ?: "[]"); (0 until a.length()).mapNotNull { runCatching { fromJson(a.getJSONObject(it)) }.getOrNull() }
        } catch (_: Throwable) { emptyList() }
    }
}

data class LifeResult(
    val t: Long, val device: String, val minutes: Double, val usedPct: Int,
    val ratePerHour: Double, val projectedMs: Long, val brightness: Int
) {
    fun toJson(): JSONObject = JSONObject().put("t", t).put("d", device).put("m", minutes).put("u", usedPct)
        .put("r", ratePerHour).put("p", projectedMs).put("b", brightness)
    companion object {
        fun fromJson(o: JSONObject) = LifeResult(o.optLong("t"), o.optString("d"), o.optDouble("m", 0.0), o.optInt("u"), o.optDouble("r", 0.0), o.optLong("p"), o.optInt("b"))
        fun encode(list: List<LifeResult>): String { val a = JSONArray(); list.forEach { a.put(it.toJson()) }; return a.toString() }
        fun decode(s: String?): List<LifeResult> = try {
            val a = JSONArray(s ?: "[]"); (0 until a.length()).mapNotNull { runCatching { fromJson(a.getJSONObject(it)) }.getOrNull() }
        } catch (_: Throwable) { emptyList() }
    }
}

data class WakelockInfo(val name: String, val label: String, val ms: Long, val count: Int, val uid: Int) {
    fun toJson(): JSONObject = JSONObject().put("n", name).put("l", label).put("m", ms).put("c", count).put("u", uid)
    companion object {
        fun fromJson(o: JSONObject) = WakelockInfo(o.optString("n"), o.optString("l"), o.optLong("m"), o.optInt("c"), o.optInt("u"))
    }
}

data class AdvancedStats(
    val apps: List<AppUse>, val wakelocks: List<WakelockInfo>, val totalMah: Double,
    val screenMah: Double, val timestamp: Long, val source: String
) {
    fun toJson(): JSONObject {
        val w = JSONArray(); wakelocks.forEach { w.put(it.toJson()) }
        return JSONObject().put("time", timestamp).put("src", source).put("total", totalMah)
            .put("scrn", screenMah).put("apps", AppUse.encodeList(apps)).put("wl", w)
    }
    companion object {
        fun fromJson(o: JSONObject): AdvancedStats {
            val wl = mutableListOf<WakelockInfo>()
            val w = o.optJSONArray("wl") ?: JSONArray()
            for (i in 0 until w.length()) w.optJSONObject(i)?.let { wl.add(WakelockInfo.fromJson(it)) }
            return AdvancedStats(AppUse.decodeList(o.optJSONArray("apps")), wl, o.optDouble("total", 0.0), o.optDouble("scrn", 0.0), o.optLong("time"), o.optString("src"))
        }
    }
}

data class HealthMethod(val name: String, val weight: Double, val capacityMah: Double, val note: String, val included: Boolean, val offPercent: Double = 0.0)
data class HealthResult(
    val healthPct: Double?, val capacityMah: Double?, val originalMah: Double?,
    val title: String, val confidence: String, val methods: List<HealthMethod>,
    val direct: Boolean = false, val estimate: Boolean = false, val tooLow: Boolean = false,
    val excludedCount: Int = 0
) {
    val capacityInt: Int? get() = capacityMah?.roundToInt()
    val healthInt: Int? get() = healthPct?.roundToInt()
}

data class Habit(val name: String, val earned: Double, val max: Double, val detail: String)
data class CareScore(val score: Int?, val label: String, val sessionsCount: Int, val habits: List<Habit>, val windowDays: Int = 14) {
    val message: String get() = if (score == null) "Needs at least 3 logged charges (you have $sessionsCount). Keep the Battery Monitor on." else ""
}

data class MonthSummary(
    val monthStartMs: Long,
    val charges: Int,
    val addedMah: Int,
    val chargingMs: Long,
    val avgTempC: Double?,
    val maxTempC: Double?,
    val highMs: Long,
    val targetLevel: Int
)

/** Unified chronological activity item for AccuBattery-style Usage stream. */
sealed class ActivityEntry(val sortTs: Long) {
    data class Charge(val session: ChargeSession, val live: Boolean) : ActivityEntry(session.end.coerceAtLeast(session.start))
    data class Drain(val record: DischargeRecord, val live: Boolean) : ActivityEntry(if (record.end > 0L) record.end else System.currentTimeMillis())
}
