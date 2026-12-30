package `in`.xd.batteryHealth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * ColorOS Enhancer-inspired 3-mode Charge Session Chart (Power · Level · Temp)
 * with Avg/Peak shaded power band toggle, dotted compressed idle gaps, right-aligned tnum axis,
 * smooth 400ms ScreenEasing morphs, interactive scrub tooltip, and 2×2 stat grid.
 */
@Composable
fun SessionDetailChart(
    session: ChargeSession,
    live: Boolean = false,
    modifier: Modifier = Modifier
) {
    val sem = batteryColors
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val samples = session.samples
    if (samples.size < 2) {
        Text(
            "More readings needed to draw the session curve.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 8.dp)
        )
        return
    }

    val hasPower = remember(samples, session.peakW) {
        session.peakW > 0.05 || samples.any { maxOf(it.watts, it.highW) > 0.05 }
    }
    var mode by remember(session.start, hasPower) { mutableStateOf(if (hasPower) 0 else 1) } // 0 Power, 1 Level, 2 Temp
    var showPeak by remember { mutableStateOf(false) }
    var scrubIdx by remember { mutableStateOf<Int?>(null) }

    val hasTwoPowers = remember(samples) { samples.any { it.highW > it.watts + 0.15 } }
    val hasTemp = remember(samples) { samples.any { it.tempC > 0.1 } }
    val activeMode = if (mode == 2 && !hasTemp) 1 else mode
    val estAvgFromMah = remember(session.addedMah, session.durationMs) {
        if (session.addedMah > 0 && session.durationMs >= 60_000L) {
            (session.addedMah * 4.05) / (session.durationMs / 3_600_000.0)
        } else null
    }

    val avgW = session.avgW
    val maxTemp = if (session.maxTemp > 0.0) session.maxTemp else samples.maxOfOrNull { it.tempC }?.takeIf { it > 0.1 }
    val minTemp = samples.filter { it.tempC > 0.1 }.minOfOrNull { it.tempC }
    val gainedPct = (session.endLevel - session.startLevel).coerceAtLeast(0)
    val chargingMs = session.effectiveChargingMs
    val pluggedMs = if (live) maxOf(session.durationMs, System.currentTimeMillis() - session.start) else session.durationMs

    // Compress idle gaps (>0.5 W threshold) so pauses appear as short dotted segments.
    val chartData = remember(samples, activeMode) {
        val n = samples.size
        val cut = BooleanArray(n)
        val rawSec = FloatArray(n) { ((samples[it].t - samples[0].t) / 1000f).coerceAtLeast(0f) }
        val xPos = rawSec.copyOf()
        val idleSpans = mutableListOf<IntRange>()
        var idleStart = -1
        for (i in 0..n) {
            val isChg = i == n || samples[i].isCharging
            if (isChg && idleStart >= 0) {
                idleSpans.add(idleStart until i)
                idleStart = -1
            } else if (!isChg && idleStart < 0) {
                idleStart = i
            }
        }
        val totalSpan = (rawSec.lastOrNull() ?: 1f)
        val activeSpan = (totalSpan - idleSpans.sumOf { (rawSec[it.last] - rawSec[it.first]).toDouble() }.toFloat()).coerceAtLeast(1f)
        val maxSingleIdle = activeSpan * 0.12f
        for (span in idleSpans) {
            val d = rawSec[span.last] - rawSec[span.first]
            val shouldCut = d > maxSingleIdle || (span.last - span.first >= 1 && activeMode == 0)
            if (shouldCut && span.last > span.first) {
                val compress = d > maxSingleIdle
                val shift = if (compress) d * (1f - maxSingleIdle / d) else 0f
                for (k in span.first until n) {
                    val inside = k <= span.last
                    if (compress && k > span.first) {
                        xPos[k] -= if (inside) (rawSec[k] - rawSec[span.first]) * (1f - maxSingleIdle / d) else shift
                    }
                    if (inside && k > 0 && k < n - 1) cut[k] = true
                }
            }
        }
        val baseY = FloatArray(n) { i ->
            when (activeMode) {
                0 -> samples[i].watts.coerceAtLeast(0.0).toFloat()
                1 -> samples[i].level.coerceIn(0, 100).toFloat()
                else -> samples[i].tempC.toFloat()
            }
        }
        val highY = FloatArray(n) { i ->
            if (activeMode == 0) maxOf(samples[i].watts, samples[i].highW).coerceAtLeast(0.0).toFloat() else baseY[i]
        }
        val validVals = baseY.filter { if (activeMode == 2) it > 0.1f else true }
        val minRaw = validVals.minOrNull() ?: 0f
        val maxRaw = maxOf(validVals.maxOrNull() ?: 1f, if (activeMode == 0) (highY.maxOrNull() ?: 1f) else 0f)
        val step = when {
            activeMode == 1 -> 20f
            activeMode == 0 && (maxRaw - minRaw) > 20f -> 20f
            activeMode == 0 -> 10f
            else -> 4f
        }
        val yMin = if (activeMode == 0) 0f else (kotlin.math.floor(minRaw / step) * step).coerceAtLeast(0f)
        val yMax = (kotlin.math.ceil(maxRaw / step) * step).let {
            val m = maxOf(yMin + step, it)
            if (activeMode == 1) minOf(100f, m) else m
        }
        Triple(Triple(xPos, baseY, highY), Triple(cut, yMin, yMax), idleSpans)
    }

    val xPos = chartData.first.first
    val baseY = chartData.first.second
    val highY = chartData.first.third
    val cut = chartData.second.first
    val yMin = chartData.second.second
    val yMax = chartData.second.third
    val yRange = (yMax - yMin).coerceAtLeast(1f)

    val reveal = remember { Animatable(0f) }
    LaunchedEffect(session.start, activeMode) {
        scrubIdx = null
        reveal.snapTo(0f)
        reveal.animateTo(1f, ExpressiveMotion.screenTween(420))
    }
    val peakBlend by animateFloatAsState(
        targetValue = if (activeMode == 0 && showPeak && hasTwoPowers) 1f else 0f,
        animationSpec = ExpressiveMotion.screenTween(380),
        label = "peak-blend"
    )

    val lineColor = when (activeMode) {
        0 -> sem.charging
        1 -> scheme.primary
        else -> sem.tempCurve
    }
    val gridColor = scheme.onSurfaceVariant.copy(alpha = 0.16f)
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(2f, 12f), 0f) }

    fun fmtAxis(v: Float): String = when (activeMode) {
        0 -> "${v.roundToInt()} W"
        1 -> "${v.roundToInt()}%"
        else -> "${Calc.toDisplayTemp(v.toDouble()).roundToInt()}${Calc.tempUnit()}"
    }

    fun fmtReadout(s: Sample): String {
        val elapsedMin = ((s.t - session.start) / 60_000L).coerceAtLeast(0L)
        val timeText = Calc.fmtTime(s.t)
        val inText = if (elapsedMin > 0) "${Calc.fmtDurationCompact(elapsedMin * 60_000L)} in" else "start"
        val valText = when (activeMode) {
            0 -> "${Calc.fmtNumber(if (showPeak) s.highW else s.watts)} W"
            1 -> "${s.level}%"
            else -> if (s.tempC > 0.1) Calc.fmtTempShort(s.tempC) else "—"
        }
        val atPct = if (activeMode == 1) "" else " at ${s.level}%"
        return "$timeText, $inText · $valText$atPct"
    }

    Column(modifier.fillMaxWidth()) {
        // 2×2 tonal stat cells (ColorOS Enhancer ChargeChart layout)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val (s1v, s1l) = when (activeMode) {
                0 -> when {
                    avgW > 0.05 -> "${Calc.fmtNumber(avgW)} W" to "Average power"
                    estAvgFromMah != null -> "~${Calc.fmtNumber(estAvgFromMah)} W" to "Est. avg power"
                    else -> "—" to "Average power"
                }
                1 -> "+$gainedPct%" to "Battery gained"
                else -> (minTemp?.let { Calc.fmtTempShort(it, 0) } ?: "—") to "Coolest"
            }
            val (s2v, s2l) = when (activeMode) {
                0 -> (if (session.peakW > 0.05) "${Calc.fmtNumber(session.peakW)} W" else "—") to "Peak power"
                1 -> (if (session.addedMah > 0) "+${Calc.fmtInt(session.addedMah)} mAh" else "—") to "Charge added"
                else -> (maxTemp?.let { Calc.fmtTempShort(it, 0) } ?: "—") to "Hottest"
            }
            SessionMiniStatCell(s1v, s1l, RoundedCornerShape(topStart = 16.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp), Modifier.weight(1f), lineColor)
            SessionMiniStatCell(s2v, s2l, RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomStart = 6.dp, bottomEnd = 6.dp), Modifier.weight(1f), lineColor)
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            SessionMiniStatCell(Calc.fmtDurationCompact(chargingMs.coerceAtLeast(60_000L)), "Time charging", RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 16.dp, bottomEnd = 6.dp), Modifier.weight(1f), scheme.primary)
            SessionMiniStatCell(Calc.fmtDurationCompact(pluggedMs.coerceAtLeast(60_000L)), "Time plugged in", RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 16.dp), Modifier.weight(1f), scheme.primary)
        }

        Spacer(Modifier.height(12.dp))

        // Caption + Avg/Peak mini toggle
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val activeSample = scrubIdx?.let { samples.getOrNull(it) }
            val captionText = activeSample?.let(::fmtReadout) ?: when (activeMode) {
                0 -> if (showPeak && hasTwoPowers) "Peak power band" else "Power into the battery"
                1 -> "Battery level"
                else -> "Battery temperature"
            }
            Text(
                captionText,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = if (activeSample != null) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            if (activeMode == 0 && hasTwoPowers) {
                Row(
                    Modifier.clip(PillShape).background(scheme.surfaceContainerHighest).padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("Avg", "Peak").forEachIndexed { idx, lbl ->
                        val active = (idx == 1) == showPeak
                        Box(
                            Modifier
                                .clip(PillShape)
                                .background(if (active) scheme.primary else Color.Transparent)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showPeak = idx == 1
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                lbl,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (active) scheme.onPrimary else scheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Plot with right-aligned tnum labels, dotted idle gaps, shaded peak-power band & scrub crosshair
        if (activeMode == 0 && !hasPower) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(162.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "No live power readings saved",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (estAvgFromMah != null)
                            "Estimated ~${Calc.fmtNumber(estAvgFromMah)} W avg from charge counter. Future charges will plot estimated power automatically."
                        else
                            "Phone driver didn't report millivolts. Switch to Level or Temp to view this session.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else Row(Modifier.fillMaxWidth().height(162.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .pointerInput(samples, xPos) {
                        detectTapGestures { pos ->
                            val frac = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val maxX = xPos.lastOrNull()?.takeIf { it > 0f } ?: 1f
                            val targetX = frac * maxX
                            val nearest = xPos.indices.minByOrNull { abs(xPos[it] - targetX) } ?: 0
                            scrubIdx = if (scrubIdx == nearest) null else nearest
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    .pointerInput(samples, xPos) {
                        var lastNearest = -1
                        detectHorizontalDragGestures(
                            onDragEnd = { scrubIdx = null; lastNearest = -1 },
                            onDragCancel = { scrubIdx = null; lastNearest = -1 }
                        ) { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val maxX = xPos.lastOrNull()?.takeIf { it > 0f } ?: 1f
                            val targetX = frac * maxX
                            val nearest = xPos.indices.minByOrNull { abs(xPos[it] - targetX) } ?: 0
                            if (nearest != lastNearest) {
                                lastNearest = nearest
                                scrubIdx = nearest
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val topPad = 10.dp.toPx()
                    val botPad = 10.dp.toPx()
                    val plotH = size.height - topPad - botPad
                    val w = size.width
                    val maxX = (xPos.lastOrNull() ?: 1f).coerceAtLeast(1f)

                    // 3 clean horizontal grid lines
                    listOf(0f, 0.5f, 1f).forEach { f ->
                        val gy = topPad + plotH * f
                        drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1.dp.toPx())
                    }

                    fun px(i: Int) = (xPos[i] / maxX).coerceIn(0f, 1f) * w
                    fun py(v: Float) = topPad + (1f - ((v - yMin) / yRange).coerceIn(0f, 1f)) * plotH

                    val linePath = Path()
                    val dotsPath = Path()
                    val areaPath = Path()
                    val bandPath = Path()

                    val segLinePts = mutableListOf<Offset>()
                    val segBasePts = mutableListOf<Offset>()
                    val segHighPts = mutableListOf<Offset>()

                    fun flushSegment() {
                        if (segLinePts.isEmpty()) return
                        val sLine = if (activeMode == 1) {
                            smoothCurvePoints(segLinePts, collapseFlatY = true, minY = topPad, maxY = topPad + plotH)
                        } else {
                            smoothOffsetsInPlace(segLinePts, minY = topPad, maxY = topPad + plotH, passes = 1)
                        }
                        val sBase = if (activeMode == 1) sLine else smoothOffsetsInPlace(segBasePts, minY = topPad, maxY = topPad + plotH, passes = 1)
                        val sHigh = if (activeMode == 0 && hasTwoPowers) smoothOffsetsInPlace(segHighPts, minY = topPad, maxY = topPad + plotH, passes = 1) else emptyList()
                        val first = sLine.first()
                        val last = sLine.last()
                        appendMonotoneCubic(linePath, sLine, moveToFirst = true)
                        areaPath.moveTo(first.x, topPad + plotH)
                        areaPath.lineTo(sBase.first().x, sBase.first().y)
                        appendMonotoneCubic(areaPath, sBase, moveToFirst = false)
                        areaPath.lineTo(last.x, topPad + plotH)
                        areaPath.close()
                        if (activeMode == 0 && hasTwoPowers && sHigh.isNotEmpty()) {
                            appendMonotoneCubic(bandPath, sBase, moveToFirst = true)
                            val revHigh = sHigh.asReversed()
                            bandPath.lineTo(revHigh.first().x, revHigh.first().y)
                            appendMonotoneCubic(bandPath, revHigh, moveToFirst = false)
                            bandPath.close()
                        }
                        segLinePts.clear()
                        segBasePts.clear()
                        segHighPts.clear()
                    }

                    var i = 0
                    while (i <= samples.lastIndex + 1) {
                        val isCut = i <= samples.lastIndex && cut[i]
                        val isInvalid = i > samples.lastIndex || (activeMode == 2 && baseY[i] <= 0.1f)
                        if (isCut || isInvalid) {
                            flushSegment()
                        }
                        if (isCut) {
                            val gapFrom = (i - 1).coerceAtLeast(0)
                            var gapTo = i
                            while (gapTo + 1 <= samples.lastIndex && cut[gapTo + 1]) gapTo++
                            val endBridge = (gapTo + 1).coerceAtMost(samples.lastIndex)
                            val y0 = baseY[gapFrom] + (highY[gapFrom] - baseY[gapFrom]) * peakBlend
                            val y1 = baseY[endBridge] + (highY[endBridge] - baseY[endBridge]) * peakBlend
                            dotsPath.moveTo(px(gapFrom), py(yMin + (y0 - yMin) * reveal.value))
                            dotsPath.lineTo(px(endBridge), py(yMin + (y1 - yMin) * reveal.value))
                            i = gapTo + 1
                            continue
                        }
                        if (!isInvalid) {
                            val bx = px(i)
                            val bv = yMin + (baseY[i] - yMin) * reveal.value
                            val hv = yMin + (highY[i] - yMin) * reveal.value
                            val lv = bv + (hv - bv) * peakBlend
                            segLinePts.add(Offset(bx, py(lv)))
                            segBasePts.add(Offset(bx, py(bv)))
                            if (activeMode == 0 && hasTwoPowers) segHighPts.add(Offset(bx, py(hv)))
                        }
                        i++
                    }
                    flushSegment()

                    drawPath(areaPath, color = lineColor.copy(alpha = 0.13f))
                    if (activeMode == 0 && hasTwoPowers) {
                        drawPath(bandPath, color = lineColor.copy(alpha = 0.28f))
                    }
                    drawPath(linePath, color = lineColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(dotsPath, color = lineColor.copy(alpha = 0.72f), style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, pathEffect = dashEffect))

                    // Scrub marker
                    scrubIdx?.let { si ->
                        if (si in samples.indices) {
                            val sx = px(si)
                            val sv = baseY[si] + (highY[si] - baseY[si]) * peakBlend
                            val sy = py(sv)
                            drawLine(gridColor.copy(alpha = 0.6f), Offset(sx, topPad), Offset(sx, topPad + plotH), strokeWidth = 1.4.dp.toPx())
                            drawCircle(scheme.surfaceContainerLow, radius = 7.dp.toPx(), center = Offset(sx, sy))
                            drawCircle(lineColor, radius = 4.8.dp.toPx(), center = Offset(sx, sy))
                        }
                    }
                }
            }
            // Right-aligned tabular axis labels
            Column(
                Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp).width(44.dp).fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(fmtAxis(yMax), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
                Text(fmtAxis((yMin + yMax) / 2f), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
                Text(fmtAxis(yMin), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
            }
        }

        Row(Modifier.fillMaxWidth().padding(end = 52.dp, top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Calc.fmtTime(samples.first().t), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
            Text(Calc.fmtTime(samples.last().t), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(12.dp))

        // Connected 3-mode selector: Power · Level · Temp
        ExpressiveSegmentedTabs(
            options = if (hasTemp) listOf("Power", "Level", "Temp") else listOf("Power", "Level"),
            selectedIndex = if (hasTemp) activeMode else activeMode.coerceAtMost(1),
            onSelect = { mode = it }
        )
    }
}

@Composable
internal fun SessionMiniStatCell(
    value: String,
    label: String,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium.tabular(), fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

