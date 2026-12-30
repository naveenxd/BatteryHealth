package `in`.xd.batteryHealth

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

const val EXTRA_OPEN_ROUTE = "open_route"
const val ACTION_REFRESH_WIDGETS = "in.xd.batteryHealth.ACTION_REFRESH_WIDGETS"

private fun themedWidgetContext(context: Context, widgetTheme: Int): Context {
    if (widgetTheme == 0) return context
    val nightBits = if (widgetTheme == 2) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    val cfg = Configuration(context.resources.configuration)
    cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightBits
    return context.createConfigurationContext(cfg)
}

private fun tintBg(views: RemoteViews, id: Int, color: Int, overrideTheme: Boolean) {
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        views.setColorStateList(
            id,
            "setBackgroundTintList",
            if (overrideTheme) ColorStateList.valueOf(color) else null
        )
    }
}

private fun refreshPendingIntent(context: Context): PendingIntent {
    val intent = Intent(context, BatteryDashboardWidget::class.java).setAction(ACTION_REFRESH_WIDGETS)
    return PendingIntent.getBroadcast(
        context,
        9001,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

private fun routePendingIntent(context: Context, route: String): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(EXTRA_OPEN_ROUTE, route)
    val reqCode = (route.hashCode() and 0x7FFFFFFF)
    return PendingIntent.getActivity(
        context,
        reqCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

private fun dp(context: Context, valueDp: Float, capDensity: Float = 2.5f): Float =
    valueDp * context.resources.displayMetrics.density.coerceIn(1.5f, capDensity)

private fun renderPillRing(
    context: Context,
    levelPct: Int?,
    charging: Boolean
): Bitmap {
    val size = dp(context, 50f, 2.5f).roundToInt().coerceAtLeast(64)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val trackColor = if (charging) {
        ColorUtils.setAlphaComponent(context.getColor(R.color.w_charging_muted), 72)
    } else {
        context.getColor(R.color.w_track)
    }
    val arcColor = context.getColor(if (charging) R.color.w_charging_text else R.color.w_accent)
    val textColor = context.getColor(if (charging) R.color.w_charging_text else R.color.w_text)

    val stroke = size * 0.105f
    val inset = stroke * 0.65f
    val rect = RectF(inset, inset, size - inset, size - inset)

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = trackColor
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawArc(rect, 0f, 360f, false, trackPaint)

    val lvl = (levelPct ?: 0).coerceIn(0, 100)
    if (lvl > 0) {
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = arcColor
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(rect, -90f, 360f * (lvl / 100f), false, arcPaint)
    }

    val label = levelPct?.let { "$it%" } ?: "—"
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textAlign = Paint.Align.CENTER
        textSize = size * if (label.length >= 4) 0.23f else 0.27f
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
    val fm = textPaint.fontMetrics
    val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
    canvas.drawText(label, size / 2f, baseline, textPaint)
    return bmp
}

private fun renderHealthCell(
    context: Context,
    healthPct: Double?,
    fallbackLevelPct: Int?,
    charging: Boolean
): Bitmap {
    val w = dp(context, 60f, 2.5f).roundToInt().coerceAtLeast(72)
    val h = dp(context, 96f, 2.5f).roundToInt().coerceAtLeast(116)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val accent = context.getColor(R.color.w_accent)
    val accentSoft = context.getColor(R.color.w_accent_soft)
    val track = context.getColor(R.color.w_track)
    val tile = context.getColor(R.color.w_tile)
    val strokeColor = context.getColor(R.color.w_stroke)
    val onAccent = context.getColor(if (charging) R.color.w_charging_text else R.color.w_text)

    val capW = w * 0.38f
    val capH = h * 0.068f
    val capR = capH * 0.6f
    val capLeft = (w - capW) / 2f
    val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = track
    }
    canvas.drawRoundRect(RectF(capLeft, h * 0.02f, capLeft + capW, h * 0.02f + capH), capR, capR, capPaint)

    val padX = w * 0.12f
    val bodyTop = h * 0.105f
    val bodyBottom = h * 0.96f
    val bodyRect = RectF(padX, bodyTop, w - padX, bodyBottom)
    val corner = w * 0.18f

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tile
    }
    canvas.drawRoundRect(bodyRect, corner, corner, bgPaint)

    val inset = w * 0.055f
    val innerRect = RectF(
        bodyRect.left + inset,
        bodyRect.top + inset,
        bodyRect.right - inset,
        bodyRect.bottom - inset
    )
    val innerCorner = (corner - inset).coerceAtLeast(4f)
    val clipPath = Path().apply { addRoundRect(innerRect, innerCorner, innerCorner, Path.Direction.CW) }

    val frac = when {
        healthPct != null -> (healthPct / 100.0).toFloat().coerceIn(0.06f, 1f)
        fallbackLevelPct != null -> (fallbackLevelPct / 100f).coerceIn(0.06f, 1f)
        else -> 0f
    }
    if (frac > 0f) {
        val fillTop = innerRect.bottom - innerRect.height() * frac
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (healthPct != null) accent else accentSoft
        }
        canvas.save()
        canvas.clipPath(clipPath)
        if (charging) {
            val wavePath = Path().apply {
                moveTo(innerRect.left, innerRect.bottom)
                val amp = innerRect.height() * 0.022f
                val steps = 24
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = innerRect.left + t * innerRect.width()
                    val y = fillTop + sin(t * 2.0 * PI).toFloat() * amp
                    lineTo(x, y)
                }
                lineTo(innerRect.right, innerRect.bottom)
                close()
            }
            canvas.drawPath(wavePath, fillPaint)
            val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = ColorUtils.setAlphaComponent(accentSoft, 110)
            }
            val crestPath = Path().apply {
                moveTo(innerRect.left, innerRect.bottom)
                val amp = innerRect.height() * 0.02f
                val steps = 24
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = innerRect.left + t * innerRect.width()
                    val y = fillTop + 2f + sin(t * 2.0 * PI + 1.4).toFloat() * amp
                    lineTo(x, y)
                }
                lineTo(innerRect.right, innerRect.bottom)
                close()
            }
            canvas.drawPath(crestPath, crestPaint)
        } else {
            canvas.drawRect(innerRect.left, fillTop, innerRect.right, innerRect.bottom, fillPaint)
        }
        canvas.restore()
    }

    // Fixed 80% benchmark dashed line matching Home's BatteryHealthCell
    val benchY = innerRect.bottom - innerRect.height() * 0.80f
    val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(context, 1.5f, 2f)
        color = ColorUtils.setAlphaComponent(onAccent, if (frac >= 0.82f) 155 else 115)
        pathEffect = DashPathEffect(floatArrayOf(w * 0.08f, w * 0.06f), 0f)
    }
    canvas.drawLine(innerRect.left + w * 0.02f, benchY, innerRect.right - w * 0.02f, benchY, dashPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(context, 1.6f, 2.2f)
        color = if (healthPct != null) ColorUtils.setAlphaComponent(accent, 140) else strokeColor
    }
    canvas.drawRoundRect(bodyRect, corner, corner, borderPaint)

    if (charging) {
        val cx = bodyRect.centerX()
        val cy = bodyRect.centerY()
        val bh = bodyRect.height() * 0.28f
        val bw = bh * 0.56f
        val bolt = Path().apply {
            moveTo(cx + bw * 0.14f, cy - bh * 0.50f)
            lineTo(cx - bw * 0.46f, cy + bh * 0.06f)
            lineTo(cx - bw * 0.02f, cy + bh * 0.06f)
            lineTo(cx - bw * 0.18f, cy + bh * 0.50f)
            lineTo(cx + bw * 0.46f, cy - bh * 0.08f)
            lineTo(cx + bw * 0.02f, cy - bh * 0.08f)
            close()
        }
        val boltFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = context.getColor(R.color.w_surface)
        }
        canvas.drawPath(bolt, boltFill)
    }

    return bmp
}

private fun renderDashBar(context: Context, levelPct: Int, charging: Boolean): Bitmap {
    val w = dp(context, 280f, 2f).roundToInt().coerceAtLeast(280)
    val h = dp(context, 14f, 2f).roundToInt().coerceAtLeast(18)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val cy = h / 2f
    val pad = h * 0.25f
    val usableW = (w - pad * 2f).coerceAtLeast(1f)
    val frac = (levelPct.coerceIn(0, 100) / 100f)
    val activeEnd = pad + usableW * frac

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = h * if (charging) 0.30f else 0.62f
        strokeCap = Paint.Cap.ROUND
        color = context.getColor(R.color.w_track)
    }
    val accentColor = context.getColor(R.color.w_accent)

    if (charging) {
        if (frac < 0.99f) {
            val tailStart = (activeEnd + h * 0.35f).coerceAtMost(w - pad)
            if (tailStart < w - pad) {
                canvas.drawLine(tailStart, cy, w - pad, cy, trackPaint)
            }
        }
        if (frac > 0.01f) {
            val amp = h * 0.26f
            val waveLen = h * 2.15f
            val wavePath = Path()
            val span = (activeEnd - pad).coerceAtLeast(1f)
            val steps = (span / 3f).roundToInt().coerceIn(8, 240)
            for (i in 0..steps) {
                val x = pad + span * (i.toFloat() / steps)
                val y = cy + sin((x - pad) / waveLen * 2.0 * PI).toFloat() * amp
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = h * 0.32f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = accentColor
            }
            canvas.drawPath(wavePath, wavePaint)
        }
    } else {
        canvas.drawLine(pad + h * 0.1f, cy, w - pad - h * 0.1f, cy, trackPaint)
        if (frac > 0f) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = h * 0.62f
                strokeCap = Paint.Cap.ROUND
                color = accentColor
            }
            val end = activeEnd.coerceAtLeast(pad + h * 0.1f)
            canvas.drawLine(pad + h * 0.1f, cy, end, cy, fillPaint)
        }
    }

    return bmp
}

private fun renderShareBar(context: Context, frac: Float): Bitmap {
    val w = dp(context, 140f, 2f).roundToInt().coerceAtLeast(140)
    val h = dp(context, 8f, 2f).roundToInt().coerceAtLeast(10)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val r = h / 2f

    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.w_track)
    }
    canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, trackPaint)

    val clamped = frac.coerceIn(0f, 1f)
    if (clamped > 0f) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = context.getColor(R.color.w_accent)
        }
        val fillW = (w * clamped).coerceAtLeast(h.toFloat())
        canvas.drawRoundRect(RectF(0f, 0f, fillW, h.toFloat()), r, r, fillPaint)
    }
    return bmp
}

abstract class BaseBatteryWidget : AppWidgetProvider() {
    abstract val layoutRes: Int
    abstract fun render(context: Context, views: RemoteViews, repo: AppRepo)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH_WIDGETS) {
            runCatching {
                AppRepo.get(context).tick()
                WidgetUpdater.updateAll(context)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val repo = AppRepo.get(context)
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, repo))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        appWidgetManager.updateAppWidget(appWidgetId, buildViews(context, AppRepo.get(context)))
    }

    fun buildViews(context: Context, repo: AppRepo): RemoteViews {
        val tc = themedWidgetContext(context, repo.prefs.widgetTheme)
        val views = RemoteViews(context.packageName, layoutRes)
        render(tc, views, repo)
        return views
    }
}

class BatteryPillWidget : BaseBatteryWidget() {
    override val layoutRes: Int = R.layout.w_pill

    override fun render(context: Context, views: RemoteViews, repo: AppRepo) {
        val s = repo.snapshot
        val charging = s.charging && !s.full
        val titleColor = context.getColor(if (charging) R.color.w_charging_text else R.color.w_text)
        val subColor = context.getColor(if (charging) R.color.w_charging_muted else R.color.w_text_muted)

        views.setInt(
            R.id.w_root,
            "setBackgroundResource",
            if (charging) R.drawable.w_surface_charging else R.drawable.w_surface_card
        )
        tintBg(
            views,
            R.id.w_root,
            context.getColor(if (charging) R.color.w_charging_bg else R.color.w_surface),
            repo.prefs.widgetTheme != 0
        )
        views.setTextColor(R.id.w_pill_title, titleColor)
        views.setTextColor(R.id.w_pill_sub, subColor)
        views.setImageViewBitmap(R.id.w_pill_ring, renderPillRing(context, s.level, charging))

        val title = when {
            s.full -> "Full"
            charging -> "Charging"
            else -> "On battery"
        }
        val tempBit = s.tempC?.let { Calc.fmtTempShort(it, 0) }
        val sub = when {
            charging -> {
                val eta = Calc.chargeEtaMs(s, repo.activeSession, 100, recentSessions = repo.sessions)
                val lead = when {
                    eta != null && eta > 0L -> "Full in ${Calc.fmtDurationCompact(eta)}"
                    s.powerW != null -> "${if (s.powerIsEstimated) "~" else ""}${Calc.fmtNumber(s.powerW!!, if (s.powerW!! >= 10.0) 0 else 1)} W"
                    else -> s.plugLabel
                }
                listOfNotNull(lead, tempBit).joinToString(" · ")
            }
            s.full -> listOfNotNull("Unplug when ready", tempBit).joinToString(" · ")
            else -> {
                val left = repo.liveTimeLeft(repo.activeDischarge)
                val lead = left?.let { "${Calc.fmtDurationCompact(it.ms)} left" }
                    ?: s.voltageMv?.let { "${Calc.fmtNumber(it / 1000.0, 2)} V" }
                listOfNotNull(lead, tempBit).joinToString(" · ").ifEmpty { s.statusLabel }
            }
        }
        views.setTextViewText(R.id.w_pill_title, title)
        views.setTextViewText(R.id.w_pill_sub, sub)

        val route = if (s.plugged) "tab_charging" else "tab_discharging"
        views.setOnClickPendingIntent(R.id.w_root, routePendingIntent(context, route))
    }
}

class HealthCellWidget : BaseBatteryWidget() {
    override val layoutRes: Int = R.layout.w_health_cell

    override fun render(context: Context, views: RemoteViews, repo: AppRepo) {
        val h = repo.health
        val s = repo.snapshot
        val charging = s.charging && !s.full

        val overrideTheme = repo.prefs.widgetTheme != 0
        tintBg(views, R.id.w_root, context.getColor(R.color.w_surface), overrideTheme)
        tintBg(views, R.id.w_cell_badge, context.getColor(R.color.w_badge_bg), overrideTheme)
        views.setTextColor(R.id.w_cell_kicker, context.getColor(R.color.w_accent))
        views.setTextColor(R.id.w_cell_pct, context.getColor(R.color.w_text))
        views.setTextColor(R.id.w_cell_cap, context.getColor(R.color.w_text))
        views.setTextColor(R.id.w_cell_orig, context.getColor(R.color.w_text_muted))
        views.setTextColor(R.id.w_cell_badge, context.getColor(R.color.w_text))

        views.setImageViewBitmap(
            R.id.w_cell_art,
            renderHealthCell(context, h.healthPct, s.level, charging)
        )
        views.setTextViewText(R.id.w_cell_pct, h.healthPct?.let { "${it.roundToInt()}%" } ?: "—")
        views.setTextViewText(
            R.id.w_cell_cap,
            h.capacityInt?.let { "${Calc.fmtInt(it)} mAh" } ?: "Calibrating"
        )
        views.setTextViewText(
            R.id.w_cell_orig,
            h.originalMah?.let { "of ${Calc.fmtInt(it.roundToInt())} rated" } ?: "Charge to 100%"
        )
        val badge = h.healthPct?.let {
            when {
                it >= 90.0 -> "Excellent"
                it >= 80.0 -> "Healthy"
                it >= 70.0 -> "Fair"
                else -> "Worn"
            }
        } ?: "Measuring"
        views.setTextViewText(R.id.w_cell_badge, badge)
        views.setOnClickPendingIntent(R.id.w_root, routePendingIntent(context, "tab_health"))
    }
}

class TelemetryStripWidget : BaseBatteryWidget() {
    override val layoutRes: Int = R.layout.w_strip

    override fun render(context: Context, views: RemoteViews, repo: AppRepo) {
        val s = repo.snapshot
        val charging = s.charging && !s.full
        val tileBg = context.getColor(R.color.w_tile)
        val textCol = context.getColor(R.color.w_text)
        val mutedCol = context.getColor(R.color.w_text_muted)
        val accentCol = context.getColor(R.color.w_accent)

        val overrideTheme = repo.prefs.widgetTheme != 0

        // Pill 1: Level -> Health tab
        tintBg(views, R.id.w_strip_level, tileBg, overrideTheme)
        views.setTextColor(R.id.w_strip_level_k, accentCol)
        views.setTextColor(R.id.w_strip_level_v, textCol)
        views.setTextViewText(R.id.w_strip_level_v, s.level?.let { "$it%" } ?: "—")
        views.setOnClickPendingIntent(R.id.w_strip_level, routePendingIntent(context, "tab_health"))

        // Pill 2: Power -> Charge tab
        tintBg(views, R.id.w_strip_power, tileBg, overrideTheme)
        views.setTextColor(R.id.w_strip_power_k, mutedCol)
        views.setTextColor(R.id.w_strip_power_v, textCol)
        val powerText = when {
            s.full -> "Full"
            s.powerW != null -> {
                val p = s.powerW!!
                val prefix = if (s.powerIsEstimated) "~" else ""
                if (p >= 10.0) "$prefix${p.roundToInt()}W" else "$prefix${Calc.fmtNumber(p, 1)}W"
            }
            else -> "—"
        }
        views.setTextViewText(R.id.w_strip_power_v, powerText)
        views.setOnClickPendingIntent(R.id.w_strip_power, routePendingIntent(context, "tab_charging"))

        // Pill 3: Temperature -> Temperature screen (amber/red thermal tint)
        val temp = s.tempC
        val isCrit = repo.thermalStatus >= 3 || (temp != null && temp >= 43.0)
        val isHot = !isCrit && (repo.thermalStatus == 2 || (temp != null && temp >= 40.0))
        views.setInt(
            R.id.w_strip_temp,
            "setBackgroundResource",
            when {
                isCrit -> R.drawable.w_tile_crit
                isHot -> R.drawable.w_tile_heat
                else -> R.drawable.w_tile_inner
            }
        )
        tintBg(
            views,
            R.id.w_strip_temp,
            context.getColor(
                when {
                    isCrit -> R.color.w_crit_bg
                    isHot -> R.color.w_caution_bg
                    else -> R.color.w_tile
                }
            ),
            overrideTheme
        )
        val tempKeyColor = context.getColor(
            when {
                isCrit -> R.color.w_crit_text
                isHot -> R.color.w_caution_text
                else -> R.color.w_text_muted
            }
        )
        val tempValColor = context.getColor(
            when {
                isCrit -> R.color.w_crit_text
                isHot -> R.color.w_caution_text
                else -> R.color.w_text
            }
        )
        views.setTextColor(R.id.w_strip_temp_k, tempKeyColor)
        views.setTextColor(R.id.w_strip_temp_v, tempValColor)
        views.setTextViewText(R.id.w_strip_temp_v, temp?.let { "${Calc.fmtTempValue(it, if (Calc.useFahrenheit) 0 else 1)}°" } ?: "—")
        views.setOnClickPendingIntent(R.id.w_strip_temp, routePendingIntent(context, "temperature"))

        // Pill 4: Time (FULL IN when charging, LEFT when on battery)
        tintBg(views, R.id.w_strip_time, tileBg, overrideTheme)
        views.setTextColor(R.id.w_strip_time_k, mutedCol)
        views.setTextColor(R.id.w_strip_time_v, textCol)
        val timeKey: String
        val timeVal: String
        val timeRoute: String
        when {
            s.full -> {
                timeKey = "STATE"
                timeVal = "Full"
                timeRoute = "tab_charging"
            }
            charging -> {
                timeKey = "FULL IN"
                val eta = Calc.chargeEtaMs(s, repo.activeSession, 100, recentSessions = repo.sessions)
                timeVal = if (eta != null && eta > 0L) Calc.fmtDurationCompact(eta) else "—"
                timeRoute = "tab_charging"
            }
            else -> {
                timeKey = "LEFT"
                timeVal = repo.liveTimeLeft(repo.activeDischarge)?.let { Calc.fmtDurationCompact(it.ms) } ?: "—"
                timeRoute = "tab_discharging"
            }
        }
        views.setTextViewText(R.id.w_strip_time_k, timeKey)
        views.setTextViewText(R.id.w_strip_time_v, timeVal)
        views.setOnClickPendingIntent(R.id.w_strip_time, routePendingIntent(context, timeRoute))
    }
}

class BatteryDashboardWidget : BaseBatteryWidget() {
    override val layoutRes: Int = R.layout.w_dashboard

    override fun render(context: Context, views: RemoteViews, repo: AppRepo) {
        val s = repo.snapshot
        val h = repo.health
        val charging = s.charging && !s.full
        val now = System.currentTimeMillis()
        val tileBg = context.getColor(R.color.w_tile)
        val textCol = context.getColor(R.color.w_text)
        val mutedCol = context.getColor(R.color.w_text_muted)
        val accentCol = context.getColor(R.color.w_accent)

        val overrideTheme = repo.prefs.widgetTheme != 0
        tintBg(views, R.id.w_root, context.getColor(R.color.w_surface), overrideTheme)
        tintBg(views, R.id.w_dash_tile_health, tileBg, overrideTheme)
        tintBg(views, R.id.w_dash_tile_drain, tileBg, overrideTheme)
        tintBg(views, R.id.w_dash_tile_smart, tileBg, overrideTheme)
        views.setTextColor(R.id.w_dash_pct, textCol)
        views.setTextColor(R.id.w_dash_status, textCol)
        views.setTextColor(R.id.w_dash_meta, mutedCol)
        views.setTextColor(R.id.w_dash_time, mutedCol)
        views.setTextColor(R.id.w_dash_health_k, accentCol)
        views.setTextColor(R.id.w_dash_health_v, textCol)
        views.setTextColor(R.id.w_dash_health_s, mutedCol)
        views.setTextColor(R.id.w_dash_drain_k, mutedCol)
        views.setTextColor(R.id.w_dash_drain_v, textCol)
        views.setTextColor(R.id.w_dash_drain_s, mutedCol)
        views.setTextColor(R.id.w_dash_smart_k, mutedCol)
        views.setTextColor(R.id.w_dash_smart_v, textCol)
        views.setTextColor(R.id.w_dash_smart_s, mutedCol)

        views.setTextViewText(R.id.w_dash_pct, s.level?.let { "$it%" } ?: "—")
        val statusText = when {
            s.full -> "Fully charged"
            charging -> {
                val p = s.powerW
                if (p != null) "Charging · ${if (s.powerIsEstimated) "~" else ""}${Calc.fmtNumber(p, if (p >= 10.0) 0 else 1)} W" else "Charging"
            }
            else -> "On battery"
        }
        views.setTextViewText(R.id.w_dash_status, statusText)
        val meta = listOfNotNull(
            s.tempC?.let { Calc.fmtTempShort(it) },
            s.voltageMv?.let { "${Calc.fmtNumber(it / 1000.0, 2)} V" }
        ).joinToString(" · ").ifEmpty { s.plugLabel }
        views.setTextViewText(R.id.w_dash_meta, meta)
        views.setTextViewText(R.id.w_dash_time, Calc.fmtTime(s.ts))
        views.setOnClickPendingIntent(R.id.w_dash_time, refreshPendingIntent(context))
        views.setImageViewBitmap(R.id.w_dash_bar, renderDashBar(context, s.level ?: 0, charging))

        views.setOnClickPendingIntent(
            R.id.w_root,
            routePendingIntent(context, if (s.plugged) "tab_charging" else "tab_health")
        )

        // Tile 1: Health -> Health tab
        views.setTextViewText(R.id.w_dash_health_v, h.healthPct?.let { "${it.roundToInt()}%" } ?: "—")
        views.setTextViewText(
            R.id.w_dash_health_s,
            h.capacityInt?.let { "${Calc.fmtInt(it)} mAh" } ?: "Calibrating"
        )
        views.setOnClickPendingIntent(R.id.w_dash_tile_health, routePendingIntent(context, "tab_health"))

        // Tile 2: Screen on -> Drain tab
        val rec = repo.activeDischarge ?: repo.discharges.firstOrNull()
        val sotText = rec?.let { Calc.fmtDurationCompact(repo.accurateScreenOnMs(it, now)) } ?: "—"
        val drainSub = repo.liveTimeLeft(repo.activeDischarge)?.let { "${Calc.fmtDurationCompact(it.ms)} left" }
            ?: rec?.let { "${Calc.fmtDurationCompact(it.liveTotalMs(now))} off plug" }
            ?: "No cycle yet"
        views.setTextViewText(R.id.w_dash_drain_v, sotText)
        views.setTextViewText(R.id.w_dash_drain_s, drainSub)
        views.setOnClickPendingIntent(R.id.w_dash_tile_drain, routePendingIntent(context, "tab_discharging"))

        // Tile 3: Smart slot (FULL IN while charging, CARE SCORE on battery)
        if (charging) {
            val eta = Calc.chargeEtaMs(s, repo.activeSession, 100, recentSessions = repo.sessions)
            views.setTextViewText(R.id.w_dash_smart_k, "FULL IN")
            views.setTextViewText(
                R.id.w_dash_smart_v,
                if (eta != null && eta > 0L) Calc.fmtDurationCompact(eta) else "—"
            )
            views.setTextViewText(R.id.w_dash_smart_s, s.plugLabel)
            views.setOnClickPendingIntent(R.id.w_dash_tile_smart, routePendingIntent(context, "tab_charging"))
        } else {
            val care = repo.care
            views.setTextViewText(R.id.w_dash_smart_k, "CARE SCORE")
            views.setTextViewText(R.id.w_dash_smart_v, care.score?.let { "$it/100" } ?: "—")
            views.setTextViewText(
                R.id.w_dash_smart_s,
                care.score?.let { care.label } ?: "${care.sessionsCount}/3 charges"
            )
            views.setOnClickPendingIntent(R.id.w_dash_tile_smart, routePendingIntent(context, "care"))
        }
    }
}

class TopAppsWidget : BaseBatteryWidget() {
    override val layoutRes: Int = R.layout.w_top_apps

    override fun render(context: Context, views: RemoteViews, repo: AppRepo) {
        val stats = repo.advancedStats
        val apps = stats?.apps?.take(3).orEmpty()
        val total = stats?.totalMah ?: 0.0

        val rowIds = intArrayOf(R.id.w_app_row_1, R.id.w_app_row_2, R.id.w_app_row_3)
        val nameIds = intArrayOf(R.id.w_app_name_1, R.id.w_app_name_2, R.id.w_app_name_3)
        val barIds = intArrayOf(R.id.w_app_bar_1, R.id.w_app_bar_2, R.id.w_app_bar_3)
        val valIds = intArrayOf(R.id.w_app_val_1, R.id.w_app_val_2, R.id.w_app_val_3)

        val textCol = context.getColor(R.color.w_text)
        val mutedCol = context.getColor(R.color.w_text_muted)
        val accentCol = context.getColor(R.color.w_accent)
        val overrideTheme = repo.prefs.widgetTheme != 0
        tintBg(views, R.id.w_root, context.getColor(R.color.w_surface), overrideTheme)
        tintBg(views, R.id.w_apps_meta, context.getColor(R.color.w_badge_bg), overrideTheme)
        views.setTextColor(R.id.w_apps_kicker, accentCol)
        views.setTextColor(R.id.w_apps_meta, textCol)
        views.setTextColor(R.id.w_apps_empty, mutedCol)
        views.setTextColor(R.id.w_apps_footer, mutedCol)
        views.setTextColor(R.id.w_apps_cta, accentCol)
        for (i in 0..2) {
            views.setTextColor(nameIds[i], textCol)
            views.setTextColor(valIds[i], mutedCol)
        }

        if (apps.isEmpty()) {
            views.setTextViewText(R.id.w_apps_meta, "Off")
            views.setViewVisibility(R.id.w_apps_list, View.GONE)
            views.setViewVisibility(R.id.w_apps_empty, View.VISIBLE)
            views.setTextViewText(R.id.w_apps_footer, "One-time ADB or file import")
            views.setTextViewText(R.id.w_apps_cta, "Set up")
            views.setOnClickPendingIntent(R.id.w_root, routePendingIntent(context, "advanced"))
            return
        }

        val maxMah = apps.maxOf { it.mah }.takeIf { it > 0.0 } ?: 1.0
        views.setTextViewText(R.id.w_apps_meta, stats?.source?.ifBlank { "Advanced" } ?: "Advanced")
        views.setViewVisibility(R.id.w_apps_list, View.VISIBLE)
        views.setViewVisibility(R.id.w_apps_empty, View.GONE)

        for (i in 0..2) {
            val app = apps.getOrNull(i)
            if (app == null) {
                views.setViewVisibility(rowIds[i], View.GONE)
            } else {
                views.setViewVisibility(rowIds[i], View.VISIBLE)
                views.setTextViewText(nameIds[i], app.label)
                views.setImageViewBitmap(barIds[i], renderShareBar(context, (app.mah / maxMah).toFloat()))
                val valText = if (total > 0.0) {
                    "${Calc.fmtNumber(app.mah * 100.0 / total, 0)}% · ${Calc.fmtNumber(app.mah, 0)} mAh"
                } else {
                    "${Calc.fmtNumber(app.mah, 0)} mAh"
                }
                views.setTextViewText(valIds[i], valText)
            }
        }

        val updated = stats?.timestamp?.let { Calc.fmtTime(it) } ?: "—"
        views.setTextViewText(
            R.id.w_apps_footer,
            if (total > 0.0) "${Calc.fmtNumber(total, 0)} mAh · $updated" else "Updated $updated"
        )
        views.setTextViewText(R.id.w_apps_cta, "Tap for all")
        views.setOnClickPendingIntent(R.id.w_root, routePendingIntent(context, "battery_use"))
    }
}

object WidgetUpdater {
    private val providers = listOf(
        BatteryPillWidget::class.java,
        HealthCellWidget::class.java,
        TelemetryStripWidget::class.java,
        BatteryDashboardWidget::class.java,
        TopAppsWidget::class.java
    )

    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val repo = AppRepo.get(context)
        for (cls in providers) {
            val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
            if (ids.isEmpty()) continue
            val widget = cls.getDeclaredConstructor().newInstance()
            val views = widget.buildViews(context, repo)
            for (id in ids) {
                mgr.updateAppWidget(id, views)
            }
        }
    }
}
