package `in`.xd.batteryHealth

data class AppEfficiency(
    val pkg: String,
    val label: String,
    val mah: Double,
    val sharePct: Double,
    val screenMs: Long,
    val activePctPerHr: Double?
)

/** Combines batterystats mAh with UsageReader screen time and aggregates SQLite history trends. */
object AppDrainAnalyzer {
    fun mergeAppEfficiency(
        stats: AdvancedStats,
        screenTimesMs: Map<String, Long>,
        ratedMah: Int?
    ): List<AppEfficiency> {
        val validRated = ratedMah?.takeIf { it in 500..30_000 }?.toDouble()
        return stats.apps.map { app ->
            val scrMs = if (app.pkg.isNotBlank()) screenTimesMs[app.pkg] ?: 0L else 0L
            val pctHr = if (validRated != null && scrMs >= 120_000L && app.mah > 0.0) {
                ((app.mah / validRated) * 100.0 / (scrMs / 3_600_000.0)).takeIf { it in 0.1..100.0 }
            } else null
            val share = if (stats.totalMah > 0.0) (app.mah * 100.0 / stats.totalMah) else 0.0
            AppEfficiency(
                pkg = app.pkg,
                label = app.label,
                mah = app.mah,
                sharePct = share,
                screenMs = scrMs,
                activePctPerHr = pctHr
            )
        }
    }

    /** Aggregates average/max mAh drain per app across saved snapshots inside [windowMs]. */
    fun aggregateSnapshots(
        snapshots: List<AppDrainSnapshot>,
        windowMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): List<AppUse> {
        val cutoff = nowMs - windowMs
        val inWindow = snapshots.filter { it.ts in cutoff..nowMs }
        if (inWindow.isEmpty()) return emptyList()
        // Keep the latest snapshot per local calendar day (24h bucket) to avoid double-counting frequent refreshes.
        val dailyLatest = inWindow
            .groupBy { it.ts / 86_400_000L }
            .values
            .map { dayList -> dayList.maxByOrNull { it.ts }!! }
        val totals = LinkedHashMap<String, Triple<String, Double, Int>>() // pkg/label -> (label, sumMah, count)
        dailyLatest.forEach { snap ->
            snap.apps.forEach { app ->
                val key = app.pkg.ifBlank { app.label }
                val prev = totals[key]
                totals[key] = if (prev == null) Triple(app.label, app.mah, 1)
                else Triple(prev.first, prev.second + app.mah, prev.third + 1)
            }
        }
        return totals.entries
            .map { (key, info) -> AppUse(pkg = if (key.contains(".")) key else "", label = info.first, mah = info.second) }
            .filter { it.mah >= 0.01 }
            .sortedByDescending { it.mah }
            .take(30)
    }
}
