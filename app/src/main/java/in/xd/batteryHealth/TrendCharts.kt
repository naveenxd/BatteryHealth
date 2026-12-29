package `in`.xd.batteryHealth

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Smooth monotone cubic animated sparkline used on Health History, Session Detail, Discharge Detail. */
@Composable
fun LineChart(
    points: List<Pair<Float, Float>>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    fill: Boolean = true,
    height: Dp = 144.dp
) {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(points.size) {
        reveal.snapTo(0.2f)
        reveal.animateTo(1f, ExpressiveMotion.spatialDefault())
    }
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (points.size < 2) return@Canvas
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val xRange = (maxX - minX).takeIf { it > 0.0001f } ?: 0f
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        val range = (maxY - minY).takeIf { it > 0.0001f } ?: 1f
        val w = size.width
        val h = size.height
        val padY = 12.dp.toPx()

        val rawCoords = points.mapIndexed { i, (x, y) ->
            val px = if (xRange > 0f) ((x - minX) / xRange).coerceIn(0f, 1f) * w
            else (i.toFloat() / (points.size - 1).coerceAtLeast(1)) * w
            val py = h - padY - ((y - minY) / range) * (h - padY * 2f)
            Offset(px, py)
        }.sortedBy { it.x }

        val smoothed = smoothCurvePoints(
            pts = rawCoords,
            collapseFlatY = false,
            minY = padY,
            maxY = h - padY,
            minDxPx = 7.dp.toPx()
        )
        val path = Path()
        val fillPath = Path()
        appendMonotoneCubic(path, smoothed, moveToFirst = true)
        fillPath.moveTo(smoothed.first().x, h)
        fillPath.lineTo(smoothed.first().x, smoothed.first().y)
        appendMonotoneCubic(fillPath, smoothed, moveToFirst = false)
        fillPath.lineTo(smoothed.last().x, h)
        fillPath.close()

        val maxRevealX = w * reveal.value
        clipRect(left = 0f, top = 0f, right = maxRevealX, bottom = h) {
            if (fill) {
                drawPath(
                    fillPath,
                    brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f)))
                )
            }
            drawPath(path, color = color, style = Stroke(width = 3.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val last = smoothed.last()
        drawCircle(color.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = Offset(last.x - 2.dp.toPx(), last.y))
        drawCircle(color, radius = 4.6.dp.toPx(), center = Offset(last.x - 2.dp.toPx(), last.y))
        drawCircle(surfaceColor, radius = 1.9.dp.toPx(), center = Offset(last.x - 2.dp.toPx(), last.y))
    }
}

/**
 * Interactive multi-session trend chart comparing Peak W, Avg W, and Max Temp
 * across up to 16 recent charges, with optional charger/cable tag filtering.
 */
@Composable
fun ChargingTrendCard(
    sessions: List<ChargeSession>,
    modifier: Modifier = Modifier
) {
    val sem = batteryColors
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var mode by remember { mutableStateOf(0) } // 0 Peak W, 1 Avg W, 2 Max Temp
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var selectedIdx by remember { mutableStateOf<Int?>(null) }

    val availableTags = remember(sessions) {
        sessions.mapNotNull { it.tag.trim().takeIf(String::isNotBlank) }.distinct().sorted()
    }
    if (selectedTag != null && availableTags.none { it.equals(selectedTag, ignoreCase = true) }) {
        selectedTag = null
    }

    val filtered = remember(sessions, selectedTag, mode) {
        sessions
            .filter { selectedTag == null || it.tag.equals(selectedTag, ignoreCase = true) }
            .sortedBy { it.start }
            .filter { s ->
                when (mode) {
                    0 -> s.peakW > 0.2
                    1 -> s.avgW > 0.2
                    else -> s.maxTemp > 1.0
                }
            }
            .takeLast(16)
    }

    val accent = if (mode == 2) sem.tempCurve else sem.charging
    fun metricOf(s: ChargeSession): Double = when (mode) {
        0 -> s.peakW
        1 -> s.avgW
        else -> s.maxTemp
    }
    fun formatVal(v: Double): String = when (mode) {
        2 -> Calc.fmtTempShort(v, 1)
        else -> "${Calc.fmtNumber(v, if (v >= 10.0) 1 else 1)} W"
    }

    val activeIdx = selectedIdx?.coerceIn(0, (filtered.size - 1).coerceAtLeast(0))
    val activeSession = if (filtered.isNotEmpty() && activeIdx != null) filtered[activeIdx] else null
    val avgVal = if (filtered.isNotEmpty()) filtered.map(::metricOf).average() else null
    val bestVal = filtered.maxOfOrNull(::metricOf)

    AppCard(modifier = modifier, padding = PaddingValues(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Charging Trend",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
                Text(
                    when {
                        activeSession != null -> buildString {
                            append(Calc.fmtShortDate(activeSession.start))
                            append(" · ${activeSession.startLevel}→${activeSession.endLevel}%")
                            if (activeSession.tag.isNotBlank()) append(" · ${activeSession.tag}")
                            append(" · ${formatVal(metricOf(activeSession))}")
                        }
                        else -> "Tap any bar · ${filtered.size} recent charge${if (filtered.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (activeSession != null) accent else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MetricMiniPills(
                options = listOf("Peak", "Avg", Calc.tempUnit()),
                selected = mode,
                onSelect = {
                    mode = it
                    selectedIdx = null
                }
            )
        }

        if (availableTags.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf<String?>(null).plus(availableTags).forEach { tag ->
                    val isSel = selectedTag == tag
                    Box(
                        Modifier
                            .clip(PillShape)
                            .background(if (isSel) scheme.secondaryContainer else scheme.surfaceContainerHigh)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedTag = tag
                                selectedIdx = null
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            tag ?: "All",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (filtered.size < 2) {
            Text(
                "Need at least 2 matching charges to chart a trend.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            val vals = filtered.map(::metricOf)
            val maxV = (vals.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
            val minBase = if (mode == 2) ((vals.minOrNull() ?: 25.0) - 4.0).coerceAtLeast(0.0) else 0.0
            val span = (maxV - minBase).coerceAtLeast(1.0)
            val trackColor = scheme.surfaceContainerHighest
            val selIdx = activeIdx

            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .pointerInput(filtered.size, mode, selectedTag) {
                        detectTapGestures { offset ->
                            val step = size.width.toFloat() / filtered.size
                            val idx = (offset.x / step).toInt().coerceIn(0, filtered.lastIndex)
                            selectedIdx = if (selectedIdx == idx) null else idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
            ) {
                val n = filtered.size
                val slotW = size.width / n
                val barW = (slotW * 0.62f).coerceIn(6.dp.toPx(), 24.dp.toPx())
                val chartH = size.height - 6.dp.toPx()

                for (i in 0 until n) {
                    val x = slotW * i + (slotW - barW) / 2f
                    val frac = ((vals[i] - minBase) / span).toFloat().coerceIn(0.08f, 1f)
                    val bh = chartH * frac
                    val y = size.height - bh
                    val isSelected = selIdx == null || selIdx == i
                    drawRoundRect(
                        color = trackColor.copy(alpha = 0.45f),
                        topLeft = Offset(x, 6.dp.toPx()),
                        size = Size(barW, chartH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                    drawRoundRect(
                        color = if (isSelected) accent else accent.copy(alpha = 0.30f),
                        topLeft = Offset(x, y),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                SessionMiniStatCell(
                    value = bestVal?.let(::formatVal) ?: "—",
                    label = if (mode == 2) "Hottest" else "Highest",
                    shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                    modifier = Modifier.weight(1f),
                    accent = accent
                )
                SessionMiniStatCell(
                    value = avgVal?.let(::formatVal) ?: "—",
                    label = "Average",
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.weight(1f),
                    accent = scheme.onSurface
                )
                SessionMiniStatCell(
                    value = filtered.size.toString(),
                    label = "Charges",
                    shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 14.dp, bottomEnd = 14.dp),
                    modifier = Modifier.weight(1f),
                    accent = scheme.primary
                )
            }
        }
    }
}
