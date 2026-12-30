package `in`.xd.batteryHealth

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Sharing {
    fun copy(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun openUrl(context: Context, url: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Throwable) { false }

    fun shareText(context: Context, text: String, title: String = "Share") {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(i, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareFile(context: Context, file: File, mime: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(i, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun createHealthCard(context: Context, repo: AppRepo): File? {
        val h = repo.health
        val s = repo.snapshot
        val p = repo.prefs
        val care = repo.care
        val wear = repo.wear
        if (h.healthPct == null) return null

        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val isDark = when (p.themeMode) {
            1 -> false
            2 -> true
            else -> systemDark
        }
        val amoled = isDark && p.amoledDark
        val preset = AccentPreset.fromId(p.accentPreset)
        val accent = if (p.dynamicColor && Build.VERSION.SDK_INT >= 31) {
            runCatching {
                context.getColor(if (isDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
            }.getOrElse { preset.swatch.toArgb() }
        } else {
            when (preset) {
                AccentPreset.Sapphire -> if (isDark) Color.rgb(175, 198, 255) else Color.rgb(35, 91, 199)
                AccentPreset.Mono -> if (isDark) Color.rgb(229, 231, 235) else Color.rgb(29, 31, 35)
                AccentPreset.Crimson -> if (isDark) Color.rgb(255, 177, 197) else Color.rgb(184, 23, 71)
                AccentPreset.Lime -> if (isDark) Color.rgb(174, 231, 79) else Color.rgb(72, 121, 14)
                AccentPreset.Iris -> if (isDark) Color.rgb(210, 188, 255) else Color.rgb(109, 40, 217)
                AccentPreset.Copper -> if (isDark) Color.rgb(255, 182, 147) else Color.rgb(180, 62, 14)
                AccentPreset.Lagoon -> if (isDark) Color.rgb(112, 215, 238) else Color.rgb(14, 116, 144)
            }
        }

        val bgTop = when {
            amoled -> Color.BLACK
            isDark -> Color.rgb(13, 17, 26)
            else -> Color.rgb(245, 247, 252)
        }
        val bgBottom = when {
            amoled -> Color.rgb(8, 10, 14)
            isDark -> Color.rgb(20, 25, 35)
            else -> Color.rgb(232, 237, 246)
        }
        val cardFill = when {
            amoled -> Color.rgb(14, 16, 21)
            isDark -> Color.rgb(26, 31, 43)
            else -> Color.WHITE
        }
        val ink = if (isDark) Color.rgb(228, 233, 242) else Color.rgb(20, 24, 33)
        val muted = if (isDark) Color.rgb(165, 174, 192) else Color.rgb(82, 91, 108)
        val trackColor = if (isDark) Color.argb(46, 255, 255, 255) else Color.argb(28, 20, 24, 33)

        val w = 1080
        val height = 1420
        val bmp = Bitmap.createBitmap(w, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        c.drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), height.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
        })

        // Outer tonal rounded frame
        c.drawRoundRect(
            RectF(56f, 56f, w - 56f, height - 56f),
            76f, 76f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardFill }
        )

        fun paint(size: Float, color: Int, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        c.drawText("BATTERY HEALTH", 120f, 166f, paint(30f, accent, true))
        c.drawText("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}", 120f, 222f, paint(36f, muted))

        // Expressive arc gauge
        val cx = w / 2f
        val cy = 490f
        val r = 196f
        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(arcRect, 135f, 270f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = trackColor
            style = Paint.Style.STROKE
            strokeWidth = 34f
            strokeCap = Paint.Cap.ROUND
        })
        val sweep = (h.healthPct / 100.0).toFloat().coerceIn(0f, 1.02f) * 270f
        c.drawArc(arcRect, 135f, sweep, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 34f
            strokeCap = Paint.Cap.ROUND
        })
        val pctText = "${h.healthPct.roundToInt()}%"
        val pctPaint = paint(124f, ink, true).apply { textAlign = Paint.Align.CENTER }
        c.drawText(pctText, cx, cy + 36f, pctPaint)
        val subPaint = paint(34f, muted).apply { textAlign = Paint.Align.CENTER }
        val cardSubtitle = when {
            h.direct -> "Direct · 100%"
            h.estimate -> "Estimated"
            !Calc.hasDirectHealthMethod(h) && h.methods.count { it.included } == 1 -> "Preliminary · 1 method"
            else -> "Combined"
        }
        c.drawText(cardSubtitle, cx, cy + 92f, subPaint)

        val capStr = "${Calc.fmtInt(h.capacityInt ?: 0)} of ${Calc.fmtInt(h.originalMah?.roundToInt() ?: 0)} mAh"
        c.drawText(capStr, cx, 780f, paint(50f, ink, true).apply { textAlign = Paint.Align.CENTER })

        val rows = buildList {
            add("Confidence" to h.confidence.ifBlank { if (h.direct) "Measured at 100%" else "Estimated" })
            add("Cycles reported" to (s.chip.cycles?.toString() ?: "Not reported"))
            care.score?.let { add("Care score" to "$it/100 · ${care.label}") }
            if (wear.available) {
                val wearVal = when {
                    wear.cycleBased && wear.cyclesTo80 != null -> "~${wear.cyclesTo80.roundToInt()} cycles to 80%"
                    !wear.cycleBased && wear.monthsTo80 != null -> "~${Calc.fmtNumber(wear.monthsTo80, 0)} mo to 80%"
                    wear.cycleBased && wear.lostPer100 != null -> "${Calc.fmtNumber(wear.lostPer100)}%/100 cyc"
                    wear.lostPerMonth != null -> "${Calc.fmtNumber(wear.lostPerMonth)}%/month"
                    else -> null
                }
                wearVal?.let { add("Wear estimate" to it) }
            }
            add("Temperature" to Calc.fmtTemp(s.tempC))
            add("Methods" to if (h.methods.isNotEmpty()) "${h.methods.count { it.included }} weighted" else "Charge counter")
        }.take(6)

        var y = 890f
        rows.forEach { (label, value) ->
            c.drawText(label, 120f, y, paint(33f, muted))
            val pVal = paint(35f, ink, true)
            c.drawText(value, w - 120f - pVal.measureText(value), y, pVal)
            y += 70f
        }

        c.drawText("Measured on-device · ${SimpleDateFormat("d MMM yyyy", Locale.US).format(Date())}", 120f, height - 112f, paint(28f, muted))
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "battery-health-card.png")
        return try {
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            f
        } catch (_: Throwable) { null }
    }

    fun feedbackText(context: Context, repo: AppRepo, topic: String, message: String, includeDetails: Boolean): String {
        val ver = AppUpdater.currentVersion(context)
        val code = AppUpdater.currentVersionCode(context)
        if (!includeDetails) return "Battery Health – Feedback\n\nTopic: $topic\n\n${message.ifBlank { "(no message)" }}"
        val s = repo.snapshot
        val h = repo.health
        return buildString {
            appendLine("Battery Health – Feedback")
            appendLine()
            appendLine("Topic: $topic")
            appendLine(message.ifBlank { "(no message)" })
            appendLine()
            appendLine("— Phone —")
            appendLine("Model: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("Android ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
            appendLine("App $ver ($code)")
            appendLine()
            appendLine("— Battery —")
            appendLine("Level ${s.level ?: "n/a"}% · ${s.statusLabel} · ${s.plugLabel}")
            appendLine("Counter: ${Calc.fmtMah(s.counterMah)} / Rated: ${Calc.fmtMah(s.capacityMah)}")
            appendLine("Health: ${h.healthPct?.let { "${Calc.fmtNumber(it)}%" } ?: "n/a"} · Temp: ${Calc.fmtTemp(s.tempC)}")
        }
    }

    fun feedbackUrl(context: Context, repo: AppRepo, topic: String, message: String, includeDetails: Boolean): String {
        val title = "[$topic] ${message.lineSequence().firstOrNull()?.take(60)?.ifBlank { "Feedback" } ?: "Feedback"}"
        val body = feedbackText(context, repo, topic, message, includeDetails).take(3500)
        return Uri.parse("https://github.com/naveenxd/BatteryHealth/issues/new")
            .buildUpon()
            .appendQueryParameter("title", title)
            .appendQueryParameter("body", body)
            .build()
            .toString()
    }
}
