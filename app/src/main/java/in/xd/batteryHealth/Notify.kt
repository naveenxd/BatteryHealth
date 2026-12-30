package `in`.xd.batteryHealth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import java.util.Locale
import kotlin.math.max

object Notifications {
    const val CH_MONITOR = "battery_monitor"
    const val CH_MONITOR_QUIET = "battery_monitor_quiet"
    const val CH_MONITOR_HIDDEN = "battery_monitor_hidden"
    const val CH_ALERTS = "battery_alerts"
    const val CH_MORNING = "morning_summary"
    const val CH_UPDATES = "app_updates"
    const val ID_MONITOR = 1
    const val ID_CHARGE = 2
    const val ID_TEMP = 3
    const val ID_MORNING = 4
    const val ID_UPDATE = 5
    const val EXTRA_OPEN_UPDATE = "open_update"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val normal = NotificationChannel(CH_MONITOR, "Battery Monitor", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows live battery info while the monitor runs."
            setShowBadge(false)
        }
        val quiet = NotificationChannel(CH_MONITOR_QUIET, "Battery Monitor (Quiet)", NotificationManager.IMPORTANCE_MIN).apply {
            description = "One quiet line with no live numbers. The monitor keeps running."
            setShowBadge(false)
        }
        val hidden = NotificationChannel(CH_MONITOR_HIDDEN, "Battery Monitor (Hidden)", NotificationManager.IMPORTANCE_NONE).apply {
            description = "Turn off to remove the monitor notification completely."
            setShowBadge(false)
        }
        val alerts = NotificationChannel(CH_ALERTS, "Battery Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Charge level and temperature alerts."
        }
        val morning = NotificationChannel(CH_MORNING, "Morning Summary", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Overnight drain summary in the morning."
        }
        val updates = NotificationChannel(CH_UPDATES, "App Updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Notifies when a new Battery Health update is available."
        }
        nm.createNotificationChannel(normal)
        nm.createNotificationChannel(quiet)
        nm.createNotificationChannel(hidden)
        nm.createNotificationChannel(alerts)
        nm.createNotificationChannel(morning)
        nm.createNotificationChannel(updates)
    }

    fun hasPermission(context: Context): Boolean {
        val runtimeOk = if (android.os.Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        return runtimeOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun openApp(context: Context): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Matches original REA'd app color thresholds: <20 red, <40 amber, <80 blue, >=80 green. */
    private fun levelAccentColor(level: Int?): Int = when {
        level == null -> 0xFF30A86C.toInt()
        level < 20 -> 0xFFE5484D.toInt()
        level < 40 -> 0xFFFF7E00.toInt()
        level < 80 -> 0xFF3B82F6.toInt()
        else -> 0xFF30A46C.toInt()
    }

    /** Renders a crisp monochrome numeric status bar icon showing the live battery %. */
    private fun levelStatusIcon(level: Int?): IconCompat? {
        if (level == null) return null
        return runCatching {
            val size = 96
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val text = level.coerceIn(0, 100).toString()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = when (text.length) {
                    3 -> 48f
                    2 -> 64f
                    else -> 72f
                }
            }
            val fm = paint.fontMetrics
            val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(text, size / 2f, baseline, paint)
            IconCompat.createWithBitmap(bmp)
        }.getOrNull()
    }

    data class MonitorCopy(val title: String, val text: String, val expanded: String, val showProgress: Boolean)

    fun buildMonitorCopy(context: Context, repo: AppRepo, snap: Snapshot, prefs: Prefs): MonitorCopy {
        val now = System.currentTimeMillis()
        val level = snap.level
        val tempText = snap.tempC?.let { "${Calc.fmtNumber(Calc.toDisplayTemp(it))} ${Calc.tempUnit()}" }

        if (prefs.hideNotif == 1) {
            return MonitorCopy(
                title = "Battery Monitor",
                text = "",
                expanded = "",
                showProgress = false
            )
        }

        if (snap.charging || snap.full) {
            val title = if (snap.full) "Full · ${snap.plugLabel}" else "Charging"
            val powerW = snap.powerW?.takeIf { !snap.full && it > 0.0 }
            val powerPart = when {
                snap.full -> "Full"
                powerW != null -> "${if (snap.powerIsEstimated) "~" else ""}${String.format(Locale.US, "%.1f W", powerW)}"
                else -> snap.statusLabel
            }
            val etaMs = if (!snap.full && snap.charging) Calc.chargeEtaMs(snap, repo.activeSession, 100, recentSessions = repo.sessions) else null
            val etaPart = etaMs?.takeIf { it > 0L }?.let { "Full In ${Calc.fmtDurationCompact(it)}" }
            val collapsed = listOfNotNull(
                level?.let { "$it%" },
                powerPart,
                etaPart,
                tempText
            ).joinToString(" · ")
            return MonitorCopy(title, collapsed, collapsed, showProgress = !snap.full && level != null)
        }

        // Discharging / On Battery — single concise line without expanded clutter.
        val rec = repo.activeDischarge?.takeIf { it.end == 0L }
        if (rec != null) {
            val totalMs = rec.liveTotalMs(now)
            val screenOnMs = repo.accurateScreenOnMs(rec, now)
            val used = if (level != null) max(0, rec.startLevel - level) else rec.levelDrop
            val title = "On Battery · ${Calc.fmtDurationCompact(totalMs)} Since ${Calc.fmtTime24(rec.start)}"
            val collapsed = "Screen On ${Calc.fmtDurationCompact(screenOnMs)} · ${used}% Used"
            return MonitorCopy(title, collapsed, collapsed, showProgress = false)
        }

        // Plugged not charging, or waiting for first discharge record
        val title = if (snap.plugged) "Connected · ${snap.statusLabel}" else "On Battery"
        val collapsed = listOfNotNull(level?.let { "$it%" }, tempText).joinToString(" · ")
        return MonitorCopy(title, collapsed, collapsed, showProgress = false)
    }

    fun monitorNotification(context: Context, repo: AppRepo, snap: Snapshot, prefs: Prefs): Notification {
        val channel = when (prefs.hideNotif) {
            1 -> CH_MONITOR_QUIET
            2 -> CH_MONITOR_HIDDEN
            else -> CH_MONITOR
        }
        val quiet = prefs.hideNotif == 1
        val copy = buildMonitorCopy(context, repo, snap, prefs)
        val builder = NotificationCompat.Builder(context, channel)
            .setContentTitle(copy.title)
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(!quiet)
            .setColor(levelAccentColor(snap.level))
            .setPriority(if (quiet) NotificationCompat.PRIORITY_MIN else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        val numIcon = if (!quiet) levelStatusIcon(snap.level) else null
        if (numIcon != null) builder.setSmallIcon(numIcon) else builder.setSmallIcon(R.drawable.ic_stat)

        if (!quiet && copy.text.isNotBlank()) {
            builder.setContentText(copy.text)
            if (copy.expanded.contains('\n')) {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(copy.expanded))
            }
        }
        // Keep progress bar off so collapsed text ("68% · 4.5 W · Full In 45m · 33.5 °C")
        // is always visible on Android 12–16 notification shades.
        return builder.build()
    }

    fun showMonitor(context: Context, repo: AppRepo, snap: Snapshot, prefs: Prefs) {
        if (!hasPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (prefs.hideNotif == 2) {
            nm.cancel(ID_MONITOR)
        } else {
            nm.notify(ID_MONITOR, monitorNotification(context, repo, snap, prefs))
        }
    }

    // Backwards-compatible overload for callers passing (context, snap, prefs)
    fun showMonitor(context: Context, snap: Snapshot, prefs: Prefs) {
        showMonitor(context, AppRepo.get(context), snap, prefs)
    }

    fun chargeAlert(context: Context, level: Int, target: Int) {
        if (!hasPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(levelAccentColor(level))
            .setContentTitle("Battery reached $level%")
            .setContentText("Your charge alert target of $target% was reached. Unplug when ready.")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        nm.notify(ID_CHARGE, n)
    }

    fun tempAlert(context: Context, temp: Double, threshold: Int) {
        if (!hasPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFFE5484D.toInt())
            .setContentTitle("Battery is hot · ${Calc.fmtTemp(temp)}")
            .setContentText("At or above your ${Calc.fmtTempThreshold(threshold)} alert. Let the phone cool down.")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        nm.notify(ID_TEMP, n)
    }

    fun morningSummary(context: Context, night: NightRecord) {
        if (!hasPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val used = if (night.usedMah > 0) " · ${night.usedMah} mAh" else ""
        val n = NotificationCompat.Builder(context, CH_MORNING)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF3B82F6.toInt())
            .setContentTitle("Last night: ${Calc.fmtNumber(night.rate)}%/h")
            .setContentText("${night.startLevel}% → ${night.endLevel}%$used · deep sleep ${Calc.fmtNumber(night.deepSleepPct, 0)}%")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(ID_MORNING, n)
    }

    fun updateAvailable(context: Context, info: ReleaseInfo) {
        if (!hasPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_UPDATE, true)
        val pending = PendingIntent.getActivity(
            context,
            ID_UPDATE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val preview = ChangelogParser.parseReleaseNotes(info.notes)
            .firstOrNull()?.items?.firstOrNull()
            ?.let { item -> item.lead ?: item.body }
            ?.takeIf { it.isNotBlank() }
            ?: "Tap to see what's new and update."
        val n = NotificationCompat.Builder(context, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF30A46C.toInt())
            .setContentTitle("Update available · ${info.tag}")
            .setContentText(preview)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(ID_UPDATE, n)
    }
}
