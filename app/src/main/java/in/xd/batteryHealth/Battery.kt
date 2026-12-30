package `in`.xd.batteryHealth

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt

object BatteryReader {
    private const val TAG = "BatteryReader"

    private fun readLong(path: String): Long? = try {
        val f = File(path)
        if (f.canRead()) f.readText().trim().toLongOrNull() else null
    } catch (_: Throwable) { null }

    private fun firstLong(vararg paths: String): Long? {
        for (p in paths) readLong(p)?.let { return it }
        return null
    }

    private fun scaleMah(v: Long?): Int? {
        if (v == null) return null
        val scaled = if (v > 100_000) v / 1000.0 else v.toDouble()
        return if (scaled in 500.0..30_000.0) scaled.roundToInt() else null
    }

    /**
     * Normalizes driver voltage to millivolts across OEM conventions (µV, mV, cV, dV),
     * rejecting corrupt/truncated values (e.g. raw integer Volts like `3`, `4`, `8`).
     */
    internal fun normalizeVoltageMv(raw: Long?): Int? {
        if (raw == null || raw <= 0L) return null
        val mv = when {
            raw > 100_000L -> raw / 1000L
            raw in 1_500L..15_000L -> raw
            raw in 280L..480L || raw in 600L..960L -> raw * 10L
            raw in 28L..48L || raw in 60L..96L -> raw * 100L
            else -> return null
        }
        return if (mv in 1_500L..15_000L) mv.toInt() else null
    }

    /**
     * Estimates per-cell voltage in mV ONLY when a driver reports truncated integer
     * Volts (`3`..`5` single-cell, `6`..`9` dual-cell, e.g. Realme RMX3867 on Android 16)
     * and sysfs is blocked. Kept separate from [Snapshot.voltageMv] so real chips stay honest.
     */
    internal fun estimateVoltageMv(
        rawVoltage: Int?,
        level: Int?,
        charging: Boolean
    ): Int? {
        if (rawVoltage == null || rawVoltage !in 3..9) return null
        if (normalizeVoltageMv(rawVoltage.toLong()) != null) return null
        val pct = (level ?: 50).coerceIn(0, 100)
        val curveMv = if (charging) {
            (3_750 + pct * 6.0).roundToInt()
        } else {
            (3_650 + pct * 5.5).roundToInt()
        }
        return when (rawVoltage) {
            3 -> curveMv.coerceIn(3_500, 3_999)
            4 -> curveMv.coerceIn(4_000, 4_450)
            5 -> if (charging) 4_350 else 4_200
            6, 7 -> curveMv.coerceIn(3_500, 3_999)
            else -> curveMv.coerceIn(4_000, 4_450)
        }
    }

    /** Normalizes driver temperature to °C, supporting tenths (standard) and millidegrees. */
    internal fun normalizeTempC(raw: Long?): Double? {
        if (raw == null || raw == Int.MIN_VALUE.toLong() || raw == Int.MAX_VALUE.toLong()) return null
        val c = if (abs(raw) > 1_000L) raw / 1000.0 else raw / 10.0
        return if (c in -20.0..95.0) c else null
    }

    /** Normalizes thermal_zone SoC temperature (handles °C, 0.1 °C, and 0.001 °C scales). */
    internal fun normalizeCpuTempC(raw: Double?): Double? {
        if (raw == null || !raw.isFinite()) return null
        val c = when {
            abs(raw) > 2_000.0 -> raw / 1000.0
            abs(raw) > 200.0 -> raw / 10.0
            else -> raw
        }
        return if (c in 10.0..130.0) c else null
    }

    private fun firstValidVoltageMv(vararg paths: String): Int? {
        for (p in paths) normalizeVoltageMv(readLong(p))?.let { return it }
        return null
    }

    fun readChip(intent: Intent? = null): ChipInfo {
        val full = scaleMah(firstLong(
            "/sys/class/power_supply/battery/charge_full",
            "/sys/class/power_supply/battery/battery_fcc",
            "/sys/class/power_supply/bms/charge_full",
            "/sys/class/power_supply/bms/battery_fcc"
        ))
        val design = scaleMah(firstLong(
            "/sys/class/power_supply/battery/charge_full_design",
            "/sys/class/power_supply/battery/design_capacity",
            "/sys/class/power_supply/bms/charge_full_design",
            "/sys/class/power_supply/bms/design_capacity"
        ))
        val sysfsCycles = firstLong(
            "/sys/class/power_supply/battery/cycle_count",
            "/sys/class/power_supply/battery/battery_cc",
            "/sys/class/power_supply/bms/cycle_count"
        )?.takeIf { it in 1..20_000 }?.toInt()
        val androidCycles = if (Build.VERSION.SDK_INT >= 34 && intent != null) {
            intent.getIntExtra("android.os.extra.CYCLE_COUNT", -1).takeIf { it in 1..20_000 }
        } else null
        val cycles = sysfsCycles ?: androidCycles
        val cyclesSource = when {
            sysfsCycles != null -> "Battery chip"
            androidCycles != null -> "Android"
            else -> null
        }
        val sohRaw = firstLong(
            "/sys/class/power_supply/battery/batt_soh",
            "/sys/class/power_supply/battery/battery_soh"
        )
        var soh: Double? = sohRaw?.toDouble()?.takeIf { it in 1.0..120.0 }
        if (soh != null && soh > 0 && soh < 1.0) soh *= 100.0
        return ChipInfo(full, design, cycles, soh, cyclesSource)
    }

    fun readPhoneCapacity(context: Context): Int? {
        // 1) PowerProfile reflection (typical capacity reported by the phone)
        val pp = try {
            val c = Class.forName("com.android.internal.os.PowerProfile")
            val inst = c.getConstructor(Context::class.java).newInstance(context)
            val m = c.getMethod("getBatteryCapacity")
            (m.invoke(inst) as? Number)?.toDouble()
        } catch (_: Throwable) { null }
        if (pp != null && pp in 200.0..30_000.0) {
            val corrected = if (Build.MANUFACTURER.contains("samsung", ignoreCase = true)) {
                // Samsung's minimum/rated value: approximate typical capacity.
                round(pp / 0.971 / 50.0) * 50.0
            } else pp
            return corrected.roundToInt()
        }
        // 2) sysfs design capacity fallback
        return scaleMah(firstLong(
            "/sys/class/power_supply/battery/charge_full_design",
            "/sys/class/power_supply/battery/design_capacity"
        ))
    }

    fun readCpuTemp(): Double? {
        return try {
            val dir = File("/sys/class/thermal")
            val zones = dir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: emptyArray()
            for (z in zones) {
                val type = File(z, "type").takeIf { it.canRead() }?.readText()?.trim()?.lowercase() ?: continue
                if (!type.contains("cpu") && !type.contains("soc") && !type.contains("gpu") && !type.contains("ap")) continue
                val raw = File(z, "temp").takeIf { it.canRead() }?.readText()?.trim()?.toDoubleOrNull() ?: continue
                normalizeCpuTempC(raw)?.let { return it }
            }
            null
        } catch (_: Throwable) { null }
    }

    internal fun resolveCurrentMa(
        raw: Int,
        voltageMv: Int?,
        cells: Int,
        forceMicro: Boolean,
        autoMicro: Boolean,
        inverted: Boolean,
        charging: Boolean = true
    ): Double {
        val rawAbs = abs(raw.toLong())
        val wattsAsMa = if (voltageMv != null && voltageMv > 0) {
            rawAbs.toDouble() * voltageMv * cells.coerceAtLeast(1) / 1_000_000.0
        } else 0.0
        val implausibleWatts = if (charging) 150.0 else 35.0
        val implausibleAsMa = wattsAsMa > implausibleWatts
        val useMicro = forceMicro || autoMicro || rawAbs > 40_000L || implausibleAsMa
        var ma = raw / if (useMicro) 1000.0 else 1.0
        if (inverted) ma = -ma
        return ma
    }

    fun readAverageCurrent(context: Context, prefs: Prefs): Double? {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
            if (raw == Int.MIN_VALUE || raw == Int.MAX_VALUE || abs(raw.toLong()) > 100_000_000L) return null
            if (abs(raw.toLong()) > 40_000L && !prefs.autoCurrentMicro) prefs.autoCurrentMicro = true
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val plug = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            val charging = plug != 0 && (status == 2 || status == 5)
            val rawVolt = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
            val volt = normalizeVoltageMv(rawVolt?.toLong())
                ?: estimateVoltageMv(rawVolt, bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }, charging)
            val cells = prefs.cells.takeIf { it in 1..2 } ?: if ((volt ?: 0) > 5000 || rawVolt in 6..9) 2 else 1
            resolveCurrentMa(raw, volt, cells, prefs.currentMicro, prefs.autoCurrentMicro, prefs.currentInverted, charging)
        } catch (_: Throwable) { null }
    }

    /** Best-effort read of ColorOS / realme UI charge protection limit (non-root safe, read-only). */
    fun readSystemChargeLimit(context: Context): Int? = runCatching {
        val cr = context.contentResolver
        if (Settings.System.getInt(cr, "regular_charge_protection_switch_state", 0) != 1) return@runCatching null
        val limit = Settings.System.getInt(cr, "regular_charge_protection_open_power_level", 0)
        limit.takeIf { it in 50..99 }
    }.getOrNull()

    fun readRawChargeCounter(context: Context): Long? = runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val raw = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        if (raw == Long.MIN_VALUE || raw == Long.MAX_VALUE) null else raw
    }.getOrNull()

    fun probeSensorNodes(): Pair<Int, List<Pair<String, String>>> {
        val paths = listOf(
            "/sys/class/power_supply/battery/voltage_now",
            "/sys/class/oplus_chg/battery/battery_vol",
            "/sys/class/oplus_chg/battery/battery_voltage",
            "/sys/class/power_supply/bms/voltage_now",
            "/sys/class/power_supply/battery/current_now",
            "/sys/class/power_supply/battery/charge_full",
            "/sys/class/power_supply/battery/charge_full_design",
            "/sys/class/power_supply/battery/cycle_count",
            "/sys/class/power_supply/battery/batt_soh"
        )
        val readable = mutableListOf<Pair<String, String>>()
        for (p in paths) {
            val value = runCatching {
                val f = File(p)
                if (f.canRead()) f.readText().trim().take(32) else null
            }.getOrNull()
            if (!value.isNullOrEmpty()) {
                readable.add(p.removePrefix("/sys/class/") to value)
            }
        }
        return paths.size to readable
    }

    internal fun normalizeChargeCounterUah(raw: Long?, level: Int?): Long? {
        if (raw == null || raw == Long.MIN_VALUE || raw == Long.MAX_VALUE || raw <= 0L) return null
        // Some OEM drivers report mAh instead of µAh (< level * 1000).
        val uah = if (level != null && level > 0 && raw < level.toLong() * 1000L) raw * 1000L else raw
        // Reject absurd values (>50,000 mAh) that would corrupt capacity history.
        return uah.takeIf { it in 100_000L..50_000_000L }
    }

    fun readChargeCounterUah(context: Context, level: Int?): Long? = runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        normalizeChargeCounterUah(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER), level)
    }.getOrNull()

    fun read(context: Context, prefs: Prefs): Snapshot {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val levelIntent = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scaleIntent = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val level: Int? = when {
            levelIntent >= 0 && scaleIntent > 0 -> (levelIntent * 100f / scaleIntent).roundToInt().coerceIn(0, 100)
            else -> bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)?.takeIf { it >= 0 }
            ?: bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        val plug = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plug != 0 && (status == 2 || status == 5)
        val rawVolt = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
        val voltage = normalizeVoltageMv(rawVolt?.toLong())
            ?: firstValidVoltageMv(
                "/sys/class/power_supply/battery/voltage_now",
                "/sys/class/oplus_chg/battery/battery_vol",
                "/sys/class/power_supply/bms/voltage_now",
                "/sys/class/power_supply/battery/batt_vol",
                "/sys/class/oplus_chg/battery/battery_voltage"
            )
        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val temp: Double? = if (tempRaw != Int.MIN_VALUE) {
            normalizeTempC(tempRaw.toLong())
        } else {
            normalizeTempC(readLong("/sys/class/power_supply/battery/temp"))
        }
        val counterUah = readChargeCounterUah(context, level)
        val counter = counterUah?.let { (it / 1000L).toInt() }?.takeIf { it in 100..30_000 }
        val estimatedVoltage = if (voltage == null) {
            estimateVoltageMv(rawVolt, level, charging)
        } else null
        val effectiveVoltage = voltage ?: estimatedVoltage
        val detectedCells = prefs.cells.takeIf { it in 1..2 }
            ?: if ((voltage ?: 0) > 5000 || rawVolt in 6..9) 2 else 1
        val rawCurrent = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            .takeIf { it != Int.MIN_VALUE && it != Int.MAX_VALUE && abs(it.toLong()) <= 100_000_000L }
        val currentMa: Double? = rawCurrent?.let { raw ->
            if (abs(raw.toLong()) > 40_000L && !prefs.autoCurrentMicro) prefs.autoCurrentMicro = true
            resolveCurrentMa(raw, effectiveVoltage, detectedCells, prefs.currentMicro, prefs.autoCurrentMicro, prefs.currentInverted, charging)
        }
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() }
        val healthFlag = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, 1) ?: 1
        val chip = readChip(intent)
        val phoneCapacity = readPhoneCapacity(context)
        val original = if (prefs.designMah > 0) prefs.designMah else phoneCapacity
        val eta = bm.computeChargeTimeRemaining().takeIf { it in 1_000L..86_400_000L }
        return Snapshot(
            level = level, status = status, plug = plug, voltageMv = voltage, tempC = temp,
            counterMah = counter, currentMa = currentMa, rawCurrentUa = rawCurrent?.toLong(),
            technology = tech, healthFlag = healthFlag, capacityMah = original, chip = chip,
            cells = detectedCells, ts = System.currentTimeMillis(), etaPhoneMs = eta,
            rawVoltage = rawVolt, estimatedVoltageMv = estimatedVoltage
        )
    }
}

object Calc {
    fun fmtDuration(ms: Long): String {
        if (ms <= 0) return "0 m"
        val totalMin = ms / 60000
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 && m > 0 -> "$h h $m m"
            h > 0 -> "$h h"
            else -> "$m m"
        }
    }

    fun fmtDurationCompact(ms: Long): String {
        if (ms <= 0L) return "0h 0m"
        val totalMin = ms / 60000
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            totalMin < 1 -> "0h 0m"
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun fmtTime24(ts: Long): String = if (ts <= 0) "—" else SimpleDateFormat("HH:mm", Locale.US).format(Date(ts))

    fun chargingSpeedLabel(watts: Double): String = when {
        watts < 3.0 -> "Very Slow"
        watts < 7.5 -> "Slow"
        watts < 15.0 -> "Standard"
        watts < 30.0 -> "Fast"
        watts < 60.0 -> "Very Fast"
        else -> "Super Fast"
    }

    fun fmtHoursMinutes(ms: Long): String {
        val totalMin = (ms / 60000).coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", totalMin / 60, totalMin % 60)
    }

    fun fmtTime(ts: Long): String = if (ts <= 0) "—" else SimpleDateFormat("h:mm a", Locale.US).format(Date(ts))
    fun fmtDateTime(ts: Long): String = if (ts <= 0) "—" else SimpleDateFormat("d MMM · h:mm a", Locale.US).format(Date(ts))
    fun fmtShortDate(ts: Long): String = if (ts <= 0) "—" else SimpleDateFormat("d MMM", Locale.US).format(Date(ts))
    fun fmtMonthYear(ts: Long): String = if (ts <= 0) "—" else SimpleDateFormat("MMMM yyyy", Locale.US).format(Date(ts))
    fun fmtRelativeDayTime(ts: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (ts <= 0L) return "—"
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date(ts)).lowercase(Locale.US)
        val now = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val target = Calendar.getInstance().apply {
            timeInMillis = ts
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayDiff = round((now.timeInMillis - target.timeInMillis) / 86_400_000.0).toInt()
        return when (dayDiff) {
            0 -> "Today, $time"
            1 -> "Yesterday, $time"
            else -> "${SimpleDateFormat("d MMM", Locale.US).format(Date(ts))}, $time"
        }
    }
    @Volatile var useFahrenheit: Boolean = false

    fun toDisplayTemp(tempC: Double, fahrenheit: Boolean = useFahrenheit): Double =
        if (fahrenheit) tempC * 9.0 / 5.0 + 32.0 else tempC

    fun tempUnit(fahrenheit: Boolean = useFahrenheit): String = if (fahrenheit) "°F" else "°C"

    fun fmtNumber(v: Double, digits: Int = 1): String = String.format(Locale.US, "%.${digits}f", v)
    fun fmtInt(v: Int): String = String.format(Locale.US, "%,d", v)
    fun fmtMah(v: Double?): String = if (v == null) "Not available" else "${fmtInt(v.roundToInt())} mAh"
    fun fmtMah(v: Int?): String = if (v == null) "Not available" else "${fmtInt(v)} mAh"
    fun fmtW(v: Double?): String = if (v == null) "Not available" else "${fmtNumber(v)} W"
    fun fmtTemp(v: Double?, digits: Int = 1): String =
        if (v == null) "Not available" else "${fmtNumber(toDisplayTemp(v), digits)}${tempUnit()}"
    fun fmtTempShort(v: Double?, digits: Int = 1): String =
        if (v == null) "—" else "${fmtNumber(toDisplayTemp(v), digits)}${tempUnit()}"
    fun fmtTempValue(v: Double?, digits: Int = 1): String =
        if (v == null) "—" else fmtNumber(toDisplayTemp(v), digits)
    fun fmtTempThreshold(tempC: Int): String =
        if (useFahrenheit) "${(tempC * 9.0 / 5.0 + 32.0).roundToInt()}°F" else "${tempC}°C"
    fun fmtPct(v: Double?): String = if (v == null) "Not available" else "${fmtNumber(v)}%"
    fun plural(count: Int, singular: String, pluralForm: String = "${singular}s"): String =
        "$count ${if (count == 1) singular else pluralForm}"

    fun median(values: List<Double>): Double {
        val s = values.sorted()
        if (s.isEmpty()) return 0.0
        val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    /** Span-weighted median with ±6% outlier rejection (ColorOS Enhancer ChargeSummary method). */
    fun weightedMedianCapacity(sessions: List<ChargeSession>): Pair<Double, Int>? {
        val entries = sessions.sortedByDescending { it.end }
            .mapNotNull { s ->
                val cap = s.capacityMah ?: return@mapNotNull null
                if (cap !in 500..30_000) return@mapNotNull null
                cap.toDouble() to s.capacitySpan.coerceAtLeast(15)
            }
            .take(10)
        if (entries.isEmpty()) return null
        val sorted = entries.sortedBy { it.first }
        val totalSpan = sorted.sumOf { it.second }.toLong()
        var acc = 0L
        var med = sorted.last().first
        for ((cap, span) in sorted) {
            acc += span
            if (acc * 2L >= totalSpan) {
                med = cap
                break
            }
        }
        var sumWeighted = 0.0
        var sumSpan = 0L
        var usedCount = 0
        for ((cap, span) in sorted) {
            if (abs(cap - med) <= med * 0.06) {
                sumWeighted += cap * span
                sumSpan += span
                usedCount++
            }
        }
        if (sumSpan <= 0L) return null
        return (sumWeighted / sumSpan) to usedCount
    }

    fun computeHealth(
        s: Snapshot, readings: List<Reading>, sessions: List<ChargeSession>,
        capResults: List<CapResult>, originalOverride: Int? = null
    ): HealthResult {
        val original = (if ((originalOverride ?: 0) > 0) originalOverride else s.capacityMah)?.toDouble()?.takeIf { it > 0 }
        val rawMethods = mutableListOf<Pair<String, Pair<Double, Double>>>() // name to (weight, capacity)
        s.chip.fullMah?.let { full ->
            rawMethods.add("Battery Chip" to (4.0 to full.toDouble()))
        }
        if (s.chip.fullMah == null && s.chip.soh != null && original != null) {
            rawMethods.add("Battery Chip" to (4.0 to original * s.chip.soh / 100.0))
        }
        val recentReadings = readings.sortedBy { it.ts }.takeLast(7).map { it.mah.toDouble() }.filter { it in 500.0..30000.0 }
        if (recentReadings.isNotEmpty()) {
            rawMethods.add("Full-Charge Readings" to (3.0 to median(recentReadings)))
        }
        val chargeWeighted = weightedMedianCapacity(sessions)
        if (chargeWeighted != null) {
            rawMethods.add("Charging Estimates" to (2.0 to chargeWeighted.first))
        }
        val dischargeEst = capResults.sortedByDescending { it.t }.firstOrNull { it.capacityMah in 500..30000 }?.capacityMah
        if (dischargeEst != null) {
            rawMethods.add("Discharge Test" to (2.0 to dischargeEst.toDouble()))
        }

        val sessionCountUsed = chargeWeighted?.second ?: 0
        val notes = mapOf(
            "Battery Chip" to "charge_full · direct reading",
            "Full-Charge Readings" to "Median of ${plural(recentReadings.size, "saved reading")}",
            "Charging Estimates" to "Span-weighted median (${plural(sessionCountUsed, "session")}, ±6% filter)",
            "Discharge Test" to "Saved full-discharge result"
        )

        if (rawMethods.isNotEmpty() && original != null) {
            val top = rawMethods.maxByOrNull { it.second.first }!!
            val directBest = top.first == "Battery Chip" || top.first == "Full-Charge Readings"
            val topCap = top.second.second
            var excludedCount = 0
            val methods = rawMethods.map { (name, wp) ->
                val (weight, cap) = wp
                val off = abs(cap - topCap) / topCap * 100.0
                val excluded = directBest && name != top.first && off > 6.0
                if (excluded) excludedCount++
                HealthMethod(
                    name = name, weight = weight, capacityMah = cap,
                    note = if (excluded) "Not counted: ${fmtNumber(off)}% off the direct measurement" else notes[name].orEmpty(),
                    included = !excluded, offPercent = off
                )
            }
            val included = methods.filter { it.included }
            val weightedCap = included.sumOf { it.weight * it.capacityMah } / included.sumOf { it.weight }
            val health = weightedCap * 100.0 / original
            val healthValues = included.map { it.capacityMah * 100.0 / original }
            val rounded = health.roundToInt()
            val agree = healthValues.count { abs(it - rounded) <= 3.0 }
            val spread = (healthValues.maxOrNull() ?: 0.0) - (healthValues.minOrNull() ?: 0.0)
            val confidence = when {
                included.size == 1 -> "Low Confidence · 1 Method"
                spread > 6.0 -> "Methods Disagree · Check Again After More Charges"
                agree >= 3 -> "High Confidence"
                agree == 2 -> "Good Confidence · 2 Methods Agree"
                else -> "Medium Confidence"
            }
            return HealthResult(
                healthPct = health, capacityMah = weightedCap, originalMah = original,
                title = "Real Health · Combined Result", confidence = confidence,
                methods = methods, direct = false, estimate = false, tooLow = false,
                excludedCount = excludedCount
            )
        }

        // No combined methods: fall back to direct/estimate from counter.
        val counter = s.counterMah
        val level = s.level
        if (original == null || counter == null || level == null) {
            return HealthResult(
                null, null, original, title = if (level != null && level < 50) "Charge to 100% to measure" else "Real Health",
                confidence = "", methods = emptyList(), tooLow = level != null && level < 50
            )
        }
        return when {
            level >= 100 -> {
                val health = counter * 100.0 / original
                HealthResult(
                    health, counter.toDouble(), original, "Latest Full Charge",
                    "Measured at 100%", emptyList(), direct = true
                )
            }
            level >= 50 -> {
                val est = round(counter * 100.0 / level)
                val health = est * 100.0 / original
                HealthResult(
                    health, est, original, "Estimate from $level%",
                    "Estimated below 100%", emptyList(), estimate = true
                )
            }
            else -> HealthResult(
                null, null, original, "Charge to 100% to measure", "", emptyList(), tooLow = true
            )
        }
    }

    fun hasDirectHealthMethod(h: HealthResult): Boolean =
        h.direct || h.methods.any { it.included && (it.name == "Battery Chip" || it.name == "Full-Charge Readings") }

    /** Flags readings in the latest 7 valid full-charge entries that deviate >6% from their median. */
    fun outlierReadingTimestamps(readings: List<Reading>): Set<Long> {
        val recent = readings.sortedBy { it.ts }.filter { it.mah in 500..30_000 }.takeLast(7)
        if (recent.size < 3) return emptySet()
        val med = median(recent.map { it.mah.toDouble() })
        if (med <= 0.0) return emptySet()
        return recent.filter { abs(it.mah - med) > med * 0.06 }.map { it.ts }.toSet()
    }

    fun healthBadge(h: HealthResult): String {
        val pct = h.healthPct ?: return if (h.tooLow) "Below 50%" else "Calibrating"
        if (h.methods.isNotEmpty() && h.confidence.startsWith("Methods Disagree")) return "Mixed"
        if (!hasDirectHealthMethod(h) && (h.estimate || h.confidence.startsWith("Low Confidence") || pct > 100.0)) {
            return "Preliminary"
        }
        return when {
            pct >= 90.0 -> "Like New"
            pct >= 80.0 -> "Healthy"
            else -> "Degraded"
        }
    }

    data class CareInsights(val cleanest: Habit?, val biggestDrag: Habit?)

    fun careInsights(care: CareScore): CareInsights {
        val valid = care.habits.filter { it.max > 0.0 }
        if (valid.isEmpty()) return CareInsights(null, null)
        val cleanest = valid.maxByOrNull { it.earned / it.max }?.takeIf { it.earned / it.max >= 0.85 }
        val drag = valid.minByOrNull { it.earned / it.max }?.takeIf { it.earned / it.max < 0.85 }
        return CareInsights(cleanest, drag)
    }

    data class ThrottlePoint(val level: Int, val tempC: Double, val fromW: Double, val toW: Double)

    /** Detects sustained post-peak charging power drop (<=65% of >=10 W peak). */
    fun detectChargingThrottle(samples: List<Sample>): ThrottlePoint? {
        val charging = samples.filter { it.watts >= 0.5 }
        if (charging.size < 4) return null
        var peakIdx = 0
        for (i in 1 until charging.size) {
            if (charging[i].watts > charging[peakIdx].watts) peakIdx = i
        }
        val peakW = charging[peakIdx].watts
        if (peakW < 10.0 || peakIdx >= charging.lastIndex) return null
        val threshold = peakW * 0.65
        for (i in peakIdx + 1 until charging.size) {
            val cur = charging[i]
            val sustained = i == charging.lastIndex || charging[i + 1].watts <= threshold
            if (cur.watts <= threshold && sustained) {
                return ThrottlePoint(level = cur.level, tempC = cur.tempC, fromW = peakW, toW = cur.watts)
            }
        }
        return null
    }

    /** Returns an actionable hint when battery driver voltage/capacity strongly indicates a dual-cell mismatch. */
    fun dualCellHint(s: Snapshot, manualCells: Int): String? = when {
        manualCells == 1 && (s.voltageMv ?: 0) > 5_000 ->
            "Phone reports >5 V (dual-cell pack) — switch cell type to Auto or Dual on the Charge tab."
        manualCells == 0 && s.cells == 1 && s.plug == 1 && s.charging &&
            s.chip.designMah != null && s.capacityMah != null && s.capacityMah > 0 &&
            s.chip.designMah in 1_800..(s.capacityMah * 0.6).toInt() ->
            "Driver reports half-pack capacity (${fmtInt(s.chip.designMah)} mAh) — check cell override on the Charge tab if watts look halved."
        manualCells == 0 && s.cells == 1 && (s.level ?: 0) >= 90 &&
            s.counterMah != null && s.capacityMah != null && s.capacityMah >= 3_800 &&
            s.counterMah in 1_500..(s.capacityMah * 0.58).toInt() ->
            "Charge counter (${fmtInt(s.counterMah)} mAh at ${s.level}%) looks like one cell of a dual-cell pack — check cell override on the Charge tab."
        else -> null
    }

    fun careScore(sessions: List<ChargeSession>, prefs: Prefs, now: Long = System.currentTimeMillis()): CareScore {
        // Plugged at 100% over last 7 days, accumulated by the monitor.
        var fullMs = 0L
        val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        for (i in 0 until 7) {
            val c = Calendar.getInstance().apply { timeInMillis = now - i * 86_400_000L }
            fullMs += prefs.getLong("full_ms_${dayFmt.format(c.time)}", 0L)
        }
        return careScoreCore(sessions, fullMs, now)
    }

    internal fun careScoreCore(
        sessions: List<ChargeSession>,
        fullMsLast7Days: Long,
        now: Long = System.currentTimeMillis()
    ): CareScore {
        val windowStart = now - 14L * 86_400_000L
        val recent = sessions.filter { it.end in windowStart..now }
        if (recent.size < 3) {
            return CareScore(null, "Not enough data", recent.size, emptyList())
        }
        val n = recent.size.toDouble()
        val to100 = recent.count { it.endLevel > 95 } / n * 25.0
        val heat = recent.count { it.maxTemp >= 40.0 } / n * 20.0
        val lowStart = recent.count { it.startLevel <= 10 } / n * 15.0
        val overnight = recent.count { s ->
            val cal = Calendar.getInstance().apply { timeInMillis = s.start }
            val startMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val totalMin = (s.durationMs / 60000).toInt()
            val endMin = startMin + totalMin
            // Covers 01:00–04:59 either on the start day (60..299) or after midnight (1500..1739).
            val coversSameDay = startMin <= 299 && endMin >= 60 && (startMin <= 60 || endMin >= 299)
            val coversNextDay = startMin <= 1739 && endMin >= 1500 && (startMin <= 1500 || endMin >= 1739)
            s.durationMs >= 3 * 3_600_000L && (coversSameDay || coversNextDay)
        } / n * 15.0
        val safeFullMs = fullMsLast7Days.coerceAtLeast(0L)
        val timeAt100 = (safeFullMs / 3_600_000.0 / 7.0 * 6.0).coerceIn(0.0, 25.0)
        val totalDeduction = to100 + timeAt100 + heat + lowStart + overnight
        val score = (100.0 - totalDeduction).coerceIn(0.0, 100.0).roundToInt()
        val label = when {
            score >= 85 -> "Great Habits"
            score >= 70 -> "Good Habits"
            score >= 50 -> "Could Be Better"
            else -> "Hard On The Battery"
        }
        val habits = listOf(
            Habit("Charging To 100%", 25.0 - to100, 25.0, "${recent.count { it.endLevel > 95 }} of ${plural(recent.size, "charge")} ended above 95%"),
            Habit("Time At 100%", 25.0 - timeAt100, 25.0, "Average ${fmtNumber(safeFullMs / 3_600_000.0 / 7.0)} h/day plugged at 100%"),
            Habit("Heat While Charging", 20.0 - heat, 20.0, "${recent.count { it.maxTemp >= 40.0 }} of ${plural(recent.size, "charge")} reached ${fmtTempThreshold(40)} or more"),
            Habit("Starting At 10% Or Less", 15.0 - lowStart, 15.0, "${recent.count { it.startLevel <= 10 }} of ${plural(recent.size, "charge")} started at 10% or less"),
            Habit("Long Overnight Charging", 15.0 - overnight, 15.0, "${recent.count { s -> s.durationMs >= 3 * 3_600_000L }} of ${plural(recent.size, "charge")} lasted 3 h or more")
        )
        return CareScore(score, label, recent.size, habits)
    }

    data class WearEstimate(
        val available: Boolean, val cycleBased: Boolean = false,
        val lostPer100: Double? = null, val cyclesTo80: Double? = null,
        val lostPerMonth: Double? = null, val monthsTo80: Double? = null,
        val message: String = ""
    )

    fun wearEstimate(healthPct: Double?, cycles: Int?, readings: List<Reading>): WearEstimate {
        if (healthPct == null) return WearEstimate(false, message = "Needs a health reading first.")
        if (cycles != null && cycles >= 20 && healthPct < 100) {
            val lostPer100 = (100.0 - healthPct) / cycles * 100.0
            val cyclesTo80 = if (healthPct > 80 && lostPer100 > 0) (healthPct - 80.0) / (lostPer100 / 100.0) else null
            return WearEstimate(true, true, lostPer100 = lostPer100, cyclesTo80 = cyclesTo80)
        }
        if (readings.size >= 3) {
            val sorted = readings.sortedBy { it.ts }
            val first = sorted.first()
            val last = sorted.last()
            val spanMs = last.ts - first.ts
            if (spanMs > 14L * 86_400_000L) {
                // Linear regression of reading mAh over time (days) to see capacity drop.
                val x0 = first.ts
                val xs = sorted.map { (it.ts - x0) / 86_400_000.0 }
                val ys = sorted.map { it.mah.toDouble() }
                val n = xs.size.toDouble()
                val mx = xs.sum() / n; val my = ys.sum() / n
                val denom = xs.sumOf { (it - mx) * (it - mx) }
                val slopePerDay = if (denom > 0) xs.zip(ys).sumOf { (x, y) -> (x - mx) * (y - my) } / denom else 0.0
                if (slopePerDay < 0) {
                    val firstCap = xs.first() * slopePerDay + (my - slopePerDay * mx)
                    val lostPerMonth = -slopePerDay * 30.0 / (firstCap.coerceAtLeast(1.0)) * 100.0
                    val monthsTo80 = if (healthPct > 80 && lostPerMonth > 0) (healthPct - 80.0) / lostPerMonth else null
                    return WearEstimate(true, false, lostPerMonth = lostPerMonth, monthsTo80 = monthsTo80)
                }
            }
        }
        return WearEstimate(false, message = "Needs at least 20 charge cycles, or full-charge readings over two weeks.")
    }

    /** Minutes-from-now estimate using τ=20s EMA smoothing, recent pace blend & taper curve. */
    fun chargeEtaMs(
        s: Snapshot,
        session: ChargeSession?,
        target: Int = 100,
        capacityMah: Int? = s.capacityMah,
        recentSessions: List<ChargeSession> = emptyList()
    ): Long? {
        val level = s.level ?: return null
        if (level >= target) return 0L
        var ratePctPerMin: Double? = null
        if (session != null && session.samples.size >= 2) {
            val cutoff = s.ts - 3 * 60_000L
            val recent = session.samples.filter { it.t >= cutoff }
            if (recent.size >= 2) {
                val first = recent.first(); val last = recent.last()
                val dtMin = (last.t - first.t) / 60_000.0
                if (dtMin >= 0.5 && last.level > first.level) {
                    ratePctPerMin = (last.level - first.level) / dtMin
                }
            }
        }
        // Smooth live current with τ = 20s exponential filter if available, else fall back to snapshot current.
        val liveCurMa = s.currentMa?.let { abs(it) }
        val smoothedMa = if (liveCurMa != null && liveCurMa > 50.0 && session != null && session.samples.size >= 2) {
            val v = (s.voltageMv ?: s.estimatedVoltageMv ?: 4000).coerceAtLeast(3000)
            var ema = liveCurMa
            val tail = session.samples.takeLast(6)
            var prevT = tail.first().t
            for (i in 1 until tail.size) {
                val sampleMa = (tail[i].watts * 1_000_000.0 / (v * s.cells.coerceAtLeast(1))).coerceAtLeast(0.0)
                val dt = (tail[i].t - prevT).coerceIn(0L, 60_000L).toDouble()
                prevT = tail[i].t
                if (sampleMa > 50.0 && dt > 0.0) {
                    val alpha = 1.0 - exp(-dt / 20_000.0)
                    ema += (sampleMa - ema) * alpha
                }
            }
            val dtNow = (s.ts - prevT).coerceIn(0L, 60_000L).toDouble()
            if (dtNow > 0.0) ema += (liveCurMa - ema) * (1.0 - exp(-dtNow / 20_000.0))
            ema
        } else liveCurMa

        if (ratePctPerMin == null) {
            val cap = capacityMah
            if (cap != null && cap > 0 && smoothedMa != null && smoothedMa > 50.0) {
                // Blend live smoothed pace with median recent session pace when session is still warming up.
                val usualRates = recentSessions
                    .filter { it.effectiveChargingMs >= 300_000L && it.addedMah > 50 }
                    .take(10)
                    .map { it.addedMah * 3_600_000.0 / it.effectiveChargingMs }
                val blendedMa = if (usualRates.isNotEmpty() && (session?.effectiveChargingMs ?: 0L) < 120_000L) {
                    val usual = median(usualRates)
                    val sessMs = (session?.effectiveChargingMs ?: 0L).toDouble()
                    (smoothedMa * (sessMs + 60_000.0) + usual * 60_000.0) / (sessMs + 120_000.0)
                } else smoothedMa
                ratePctPerMin = blendedMa / cap * 100.0 / 60.0
            }
        }
        val rate = ratePctPerMin?.takeIf { it > 0.001 } ?: return null
        var minutes = 0.0
        for (pct in level until target) {
            val weight = if (pct == level) 0.5 else 1.0
            val taper = (1.0 - max(0, pct - 80) * 0.027).coerceAtLeast(0.2)
            minutes += weight / (rate * taper)
        }
        val ms = (minutes * 60_000.0).toLong()
        return ms.takeIf { it in 1L..86_400_000L }
    }

    /** Monthly charging rollups grouped by local calendar month (newest first). */
    fun monthlySummaries(sessions: List<ChargeSession>, targetLevel: Int = 80): List<MonthSummary> {
        if (sessions.isEmpty()) return emptyList()
        val highThreshold = targetLevel.coerceIn(50, 100)
        val cal = Calendar.getInstance()
        val grouped = sessions.groupBy { s ->
            cal.timeInMillis = s.start
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        }
        return grouped.entries.sortedByDescending { it.key }.map { (monthStart, list) ->
            var added = 0
            var chargeMs = 0L
            var tempSum = 0.0
            var tempSec = 0L
            var maxTemp = Double.NaN
            var highSec = 0L
            list.forEach { s ->
                added += s.addedMah
                chargeMs += s.effectiveChargingMs
                if (s.maxTemp > 0.0) {
                    maxTemp = if (maxTemp.isNaN()) s.maxTemp else max(maxTemp, s.maxTemp)
                }
                if (s.samples.size >= 2) {
                    for (i in 1 until s.samples.size) {
                        val prev = s.samples[i - 1]
                        val cur = s.samples[i]
                        val dtSec = ((cur.t - prev.t) / 1000L).coerceIn(0L, 600L)
                        if (cur.tempC > 0.0) {
                            tempSum += cur.tempC * dtSec
                            tempSec += dtSec
                        }
                        if (if (highThreshold < 100) cur.level > highThreshold else cur.level >= 100) {
                            highSec += dtSec
                        }
                    }
                }
            }
            MonthSummary(
                monthStartMs = monthStart,
                charges = list.size,
                addedMah = added,
                chargingMs = chargeMs,
                avgTempC = if (tempSec > 0L) tempSum / tempSec else null,
                maxTempC = maxTemp.takeIf { !it.isNaN() },
                highMs = highSec * 1000L,
                targetLevel = highThreshold
            )
        }
    }

    /** Typical 0→100% full-charge duration learned from up to 20 sessions (requires ≥60% coverage reaching ≥95%). */
    fun typicalFullChargeMs(sessions: List<ChargeSession>): Long? {
        val secPerPct = DoubleArray(100)
        val counts = IntArray(100)
        val recent = sessions.sortedByDescending { it.end }.take(20)
        for (s in recent) {
            if (s.samples.size < 2) continue
            var prevLevel = s.samples.first().level.coerceIn(0, 100)
            var accumSec = 0.0
            var charging = false
            for (i in 1 until s.samples.size) {
                val cur = s.samples[i]
                val prev = s.samples[i - 1]
                val dtSec = if (cur.isCharging) ((cur.t - prev.t) / 1000.0).coerceIn(0.0, 600.0) else 0.0
                accumSec += dtSec
                if (cur.level != prevLevel) {
                    if (charging && cur.level > prevLevel) {
                        val span = cur.level - prevLevel
                        for (pct in prevLevel until min(100, cur.level)) {
                            secPerPct[pct] += accumSec / span
                            counts[pct]++
                        }
                    }
                    charging = cur.level > prevLevel
                    prevLevel = cur.level.coerceIn(0, 100)
                    accumSec = 0.0
                }
            }
        }
        var seen = 0
        var highest = -1
        for (i in 0 until 100) {
            if (counts[i] > 0) {
                seen++
                highest = i
            }
        }
        if (seen < 60 || highest < 95) return null
        var totalSec = 0.0
        for (i in 0 until 100) {
            var idx = i
            var step = 1
            while (counts[idx] == 0 && step < 100) {
                val up = i + step
                idx = if (up < 100 && counts[up] > 0) up else (i - step).coerceAtLeast(0)
                step++
            }
            if (counts[idx] > 0) totalSec += secPerPct[idx] / counts[idx]
        }
        return (totalSec * 1000.0).toLong().takeIf { it > 0L }
    }

    /** Average extrapolated full battery life (hours) across up to 10 inter-charge gaps. */
    fun avgBatteryLifeHours(sessions: List<ChargeSession>): Double? {
        val sorted = sessions.sortedByDescending { it.start }
        var totalMs = 0L
        var totalDrop = 0
        var used = 0
        for (i in 1 until sorted.size) {
            if (used >= 10) break
            val prev = sorted[i]
            val next = sorted[i - 1]
            val gapMs = next.start - prev.end
            val drop = prev.endLevel - next.startLevel
            if (drop >= 5 && gapMs in 1_800_000L..604_800_000L) {
                totalMs += gapMs
                totalDrop += drop
                used++
            }
        }
        if (totalDrop <= 0) return null
        return ((totalMs / 3_600_000.0) * 100.0 / totalDrop).takeIf { it in 1.0..500.0 }
    }

    fun heatInfo(tempC: Double?, thermalStatus: Int): Pair<String, String> {
        val t = tempC
        val (label, detail) = when {
            thermalStatus >= 4 || (t != null && t >= 45.0) -> "Too Hot" to "Phone is very hot. Let it cool down."
            thermalStatus == 3 || (t != null && t >= 42.0) -> "Hot" to "Phone heat level: slowing down."
            thermalStatus == 2 || (t != null && t >= 40.0) -> "Warm" to "Phone is warm. Avoid heavy use while charging."
            thermalStatus == 1 || (t != null && t >= 38.0) -> "Slightly Warm" to "Battery is a little warm."
            else -> "Normal" to "Temperature is in the normal range."
        }
        return label to detail
    }

    fun thermalStatus(context: Context): Int = try {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
    } catch (_: Throwable) { 0 }
}
