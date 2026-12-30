package `in`.xd.batteryHealth

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

data class MonitorEvent(
    val ts: Long,
    val event: String,
    val detail: String = ""
)

data class AppDrainSnapshot(
    val ts: Long,
    val source: String,
    val totalMah: Double,
    val apps: List<AppUse>
)

/**
 * Zero-dependency WAL-mode SQLite store replacing capped SharedPreferences JSON blobs.
 * Stores indexed timestamps alongside existing JSON serialization for zero schema-drift risk.
 */
class BatteryDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS readings (ts INTEGER PRIMARY KEY, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS sessions (start_ts INTEGER PRIMARY KEY, end_ts INTEGER NOT NULL, json TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sessions_end ON sessions(end_ts)")
        db.execSQL("CREATE TABLE IF NOT EXISTS discharges (start_ts INTEGER PRIMARY KEY, end_ts INTEGER NOT NULL, json TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_discharges_end ON discharges(end_ts)")
        db.execSQL("CREATE TABLE IF NOT EXISTS nights (start_ts INTEGER PRIMARY KEY, created_at INTEGER NOT NULL, json TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_nights_created ON nights(created_at)")
        db.execSQL("CREATE TABLE IF NOT EXISTS cap_results (ts INTEGER PRIMARY KEY, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS life_results (ts INTEGER PRIMARY KEY, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS timeline_points (ts INTEGER PRIMARY KEY, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS app_drain_snapshots (ts INTEGER PRIMARY KEY, source TEXT NOT NULL, total_mah REAL NOT NULL, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS monitor_events (ts INTEGER PRIMARY KEY, event TEXT NOT NULL, detail TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    fun migrateFromPrefsIfNeeded(prefs: Prefs) {
        if (prefs.getBool(PREF_MIGRATED, false)) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            replaceAllReadingsTx(db, Reading.decode(prefs.readings))
            replaceAllSessionsTx(db, ChargeSession.decode(prefs.sessions))
            replaceAllDischargesTx(db, DischargeRecord.decode(prefs.discharges))
            replaceAllNightsTx(db, NightRecord.decode(prefs.nights))
            replaceAllCapResultsTx(db, CapResult.decode(prefs.capResults))
            replaceAllLifeResultsTx(db, LifeResult.decode(prefs.lifeResults))
            replaceAllTimelineTx(db, TimelinePoint.decode(prefs.timelinePoints))
            db.setTransactionSuccessful()
            prefs.putBool(PREF_MIGRATED, true)
        } finally {
            db.endTransaction()
        }
    }

    // ── Loaders ──────────────────────────────────────────────────────────────

    fun loadReadings(): List<Reading> = queryJsonList("SELECT json FROM readings ORDER BY ts ASC") {
        Reading.fromJson(JSONObject(it))
    }

    fun loadSessions(): List<ChargeSession> = queryJsonList("SELECT json FROM sessions ORDER BY end_ts ASC") {
        ChargeSession.fromJson(JSONObject(it))
    }

    fun loadDischarges(): List<DischargeRecord> = queryJsonList("SELECT json FROM discharges ORDER BY end_ts ASC") {
        DischargeRecord.fromJson(JSONObject(it))
    }

    fun loadNights(): List<NightRecord> = queryJsonList("SELECT json FROM nights ORDER BY created_at ASC") {
        NightRecord.fromJson(JSONObject(it))
    }

    fun loadCapResults(): List<CapResult> = queryJsonList("SELECT json FROM cap_results ORDER BY ts ASC") {
        CapResult.fromJson(JSONObject(it))
    }

    fun loadLifeResults(): List<LifeResult> = queryJsonList("SELECT json FROM life_results ORDER BY ts ASC") {
        LifeResult.fromJson(JSONObject(it))
    }

    fun loadTimelinePoints(maxPoints: Int = 10_000): List<TimelinePoint> {
        val out = ArrayList<TimelinePoint>()
        readableDatabase.rawQuery(
            "SELECT json FROM (SELECT ts, json FROM timeline_points ORDER BY ts DESC LIMIT ?) ORDER BY ts ASC",
            arrayOf(maxPoints.toString())
        ).use { c ->
            while (c.moveToNext()) {
                runCatching { TimelinePoint.fromJson(org.json.JSONArray(c.getString(0))) }
                    .getOrNull()?.let(out::add)
            }
        }
        return out
    }

    fun loadAppDrainSnapshots(sinceMs: Long): List<AppDrainSnapshot> {
        val out = ArrayList<AppDrainSnapshot>()
        readableDatabase.rawQuery(
            "SELECT ts, source, total_mah, json FROM app_drain_snapshots WHERE ts >= ? ORDER BY ts ASC",
            arrayOf(sinceMs.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val ts = c.getLong(0)
                val source = c.getString(1)
                val total = c.getDouble(2)
                val apps = runCatching { AppUse.decodeList(org.json.JSONArray(c.getString(3))) }.getOrDefault(emptyList())
                out.add(AppDrainSnapshot(ts, source, total, apps))
            }
        }
        return out
    }

    fun loadMonitorEvents(sinceMs: Long): List<MonitorEvent> {
        val out = ArrayList<MonitorEvent>()
        readableDatabase.rawQuery(
            "SELECT ts, event, detail FROM monitor_events WHERE ts >= ? ORDER BY ts ASC",
            arrayOf(sinceMs.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(MonitorEvent(c.getLong(0), c.getString(1), c.getString(2)))
            }
        }
        return out
    }

    // ── Bulk Replacers (used on migration, save, restore, delete) ────────────

    fun replaceReadings(list: List<Reading>) = inTx { replaceAllReadingsTx(it, list) }
    fun replaceSessions(list: List<ChargeSession>) = inTx { replaceAllSessionsTx(it, list) }
    fun replaceDischarges(list: List<DischargeRecord>) = inTx { replaceAllDischargesTx(it, list) }
    fun replaceNights(list: List<NightRecord>) = inTx { replaceAllNightsTx(it, list) }
    fun replaceCapResults(list: List<CapResult>) = inTx { replaceAllCapResultsTx(it, list) }
    fun replaceLifeResults(list: List<LifeResult>) = inTx { replaceAllLifeResultsTx(it, list) }
    fun replaceTimelinePoints(list: List<TimelinePoint>) = inTx { replaceAllTimelineTx(it, list) }

    fun upsertTimelinePoint(point: TimelinePoint) {
        val cv = ContentValues().apply {
            put("ts", point.ts)
            put("json", point.toJson().toString())
        }
        writableDatabase.insertWithOnConflict("timeline_points", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        // Keep ~10,000 newest points (~10–20 days) without unbounded growth.
        writableDatabase.execSQL(
            "DELETE FROM timeline_points WHERE ts NOT IN (SELECT ts FROM timeline_points ORDER BY ts DESC LIMIT 10000)"
        )
    }

    fun recordAppDrainSnapshot(stats: AdvancedStats) {
        if (stats.apps.isEmpty()) return
        val db = writableDatabase
        val lastTs = db.rawQuery("SELECT MAX(ts) FROM app_drain_snapshots", null).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        }
        // Throttle snapshots to 1 per 30 min so history tracks multi-day trends without bloat.
        if (lastTs > 0L && stats.timestamp - lastTs < 30 * 60_000L && stats.timestamp >= lastTs) return
        val cv = ContentValues().apply {
            put("ts", stats.timestamp)
            put("source", stats.source)
            put("total_mah", stats.totalMah)
            put("json", AppUse.encodeList(stats.apps.take(40)).toString())
        }
        db.insertWithOnConflict("app_drain_snapshots", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        val cutoff = stats.timestamp - 60L * 86_400_000L
        db.delete("app_drain_snapshots", "ts < ?", arrayOf(cutoff.toString()))
    }

    fun recordMonitorEvent(event: String, detail: String = "", ts: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("ts", ts)
            put("event", event)
            put("detail", detail.take(160))
        }
        db.insertWithOnConflict("monitor_events", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        val cutoff = ts - 30L * 86_400_000L
        db.delete("monitor_events", "ts < ?", arrayOf(cutoff.toString()))
    }

    fun clearAll() = inTx { db ->
        listOf(
            "readings", "sessions", "discharges", "nights",
            "cap_results", "life_results", "timeline_points",
            "app_drain_snapshots", "monitor_events"
        ).forEach { db.delete(it, null, null) }
    }

    fun tableSummary(): String = runCatching {
        val db = readableDatabase
        fun count(table: String): Long = db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
        "readings=${count("readings")} sessions=${count("sessions")} discharges=${count("discharges")} nights=${count("nights")} timeline=${count("timeline_points")} appSnaps=${count("app_drain_snapshots")} events=${count("monitor_events")}"
    }.getOrDefault("unavailable")

    // ── Private helpers ──────────────────────────────────────────────────────

    private fun <T> queryJsonList(sql: String, decode: (String) -> T): List<T> {
        val out = ArrayList<T>()
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                runCatching { decode(c.getString(0)) }.getOrNull()?.let(out::add)
            }
        }
        return out
    }

    private fun inTx(block: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun replaceAllReadingsTx(db: SQLiteDatabase, list: List<Reading>) {
        db.delete("readings", null, null)
        list.forEach { r ->
            db.insertWithOnConflict("readings", null, ContentValues().apply {
                put("ts", r.ts)
                put("json", r.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun replaceAllSessionsTx(db: SQLiteDatabase, list: List<ChargeSession>) {
        db.delete("sessions", null, null)
        list.forEach { s ->
            db.insertWithOnConflict("sessions", null, ContentValues().apply {
                put("start_ts", s.start)
                put("end_ts", s.end)
                put("json", s.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun replaceAllDischargesTx(db: SQLiteDatabase, list: List<DischargeRecord>) {
        db.delete("discharges", null, null)
        list.forEach { d ->
            db.insertWithOnConflict("discharges", null, ContentValues().apply {
                put("start_ts", d.start)
                put("end_ts", d.end)
                put("json", d.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun replaceAllNightsTx(db: SQLiteDatabase, list: List<NightRecord>) {
        db.delete("nights", null, null)
        list.forEach { n ->
            db.insertWithOnConflict("nights", null, ContentValues().apply {
                put("start_ts", n.start)
                put("created_at", n.createdAt)
                put("json", n.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun replaceAllCapResultsTx(db: SQLiteDatabase, list: List<CapResult>) {
        db.delete("cap_results", null, null)
        list.forEach { r ->
            db.insertWithOnConflict("cap_results", null, ContentValues().apply {
                put("ts", r.t)
                put("json", r.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun replaceAllLifeResultsTx(db: SQLiteDatabase, list: List<LifeResult>) {
        db.delete("life_results", null, null)
        list.forEach { r ->
            db.insertWithOnConflict("life_results", null, ContentValues().apply {
                put("ts", r.t)
                put("json", r.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun replaceAllTimelineTx(db: SQLiteDatabase, list: List<TimelinePoint>) {
        db.delete("timeline_points", null, null)
        list.forEach { p ->
            db.insertWithOnConflict("timeline_points", null, ContentValues().apply {
                put("ts", p.ts)
                put("json", p.toJson().toString())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    companion object {
        private const val DB_NAME = "battery_health.db"
        private const val DB_VERSION = 1
        private const val PREF_MIGRATED = "sqlite_migrated_v1"

        @Volatile private var instance: BatteryDb? = null

        fun get(context: Context): BatteryDb =
            instance ?: synchronized(this) {
                instance ?: BatteryDb(context.applicationContext).also { instance = it }
            }
    }
}
