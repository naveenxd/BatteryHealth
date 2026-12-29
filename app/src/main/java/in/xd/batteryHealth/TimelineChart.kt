package `in`.xd.batteryHealth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

enum class TimelineMetric(val label: String) {
    Level("Level %"),
    Power("Power W"),
    Temp("Temp")
}

/**
 * AccuBattery-style unified timeline chart combining BOTH charging (ascending emerald curve)
 * AND discharging (descending blue/tertiary curve) + screen-on baseline bands + interactive scrub tooltip.
 */
@Composable
fun UnifiedTimelineChart(
    points: List<TimelinePoint>,
    metric: TimelineMetric,
    modifier: Modifier = Modifier,
    height: Dp = 196.dp
) {
    val sem = batteryColors
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var scrubIdx by remember { mutableStateOf<Int?>(null) }
    val reveal = remember { Animatable(0f) }

    LaunchedEffect(points.size, metric) {
        reveal.snapTo(0.25f)
        reveal.animateTo(1f, ExpressiveMotion.spatialDefault())
    }

    val validPoints = remember(points, metric) {
        when (metric) {
            TimelineMetric.Level -> points
            TimelineMetric.Power -> points.filter { it.watts > 0.01 }
            TimelineMetric.Temp -> points.filter { it.tempC > 0.1 }
        }
    }

    Column(modifier.fillMaxWidth()) {
        // Floating tooltip area (fixed height to prevent layout jump during scrubbing!)
        Box(Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.CenterStart) {
            val active = scrubIdx?.let { validPoints.getOrNull(it) }
            androidx.compose.animation.AnimatedVisibility(
                visible = active != null,
                enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.94f),
                exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.94f)
            ) {
                if (active != null) {
                    val dotColor = if (active.charging) sem.charging else sem.discharging
                    Surface(
                        shape = PillShape,
                        color = scheme.inverseSurface,
                        contentColor = scheme.inverseOnSurface,
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                            Spacer(Modifier.width(7.dp))
                            val modeLabel = when {
                                active.charging -> "Charging"
                                active.screenOn -> "Screen on"
                                else -> "Screen off"
                            }
                            val metricText = when (metric) {
                                TimelineMetric.Level -> "${active.level}%"
                                TimelineMetric.Power -> "${Calc.fmtNumber(active.watts)} W"
                                TimelineMetric.Temp -> Calc.fmtTempShort(active.tempC)
                            }
                            Text(
                                "${Calc.fmtTime(active.ts)} · $metricText · $modeLabel",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (active == null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChartLegendDot("Charging", sem.charging)
                    ChartLegendDot("On battery", sem.discharging)
                    if (metric == TimelineMetric.Level) {
                        ChartLegendDot("Screen on", sem.caution.copy(alpha = 0.85f))
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        if (validPoints.size < 2) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                val sample = validPoints.firstOrNull()
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    PulseDot(color = if (sample?.charging == true) sem.charging else sem.discharging, active = true, size = 10.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (metric) {
                            TimelineMetric.Level -> sample?.let { "Tracking live at ${it.level}%" } ?: "Waiting for readings"
                            TimelineMetric.Power -> "Waiting for power samples"
                            TimelineMetric.Temp -> "Waiting for temperature samples"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Curve fills automatically as your battery charges & drains",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            return@Column
        }

        val values = validPoints.map {
            when (metric) {
                TimelineMetric.Level -> it.level.toFloat()
                TimelineMetric.Power -> it.watts.toFloat()
                TimelineMetric.Temp -> it.tempC.toFloat()
            }
        }
        val minT = validPoints.first().ts.toFloat()
        val maxT = validPoints.last().ts.toFloat().let { if (it <= minT) minT + 1f else it }
        val minY = when (metric) {
            TimelineMetric.Level -> 0f
            TimelineMetric.Power -> 0f
            TimelineMetric.Temp -> (values.minOrNull() ?: 20f).let { (it - 3f).coerceAtLeast(0f) }
        }
        val maxY = when (metric) {
            TimelineMetric.Level -> 100f
            TimelineMetric.Power -> ((values.maxOrNull() ?: 10f) * 1.18f).coerceAtLeast(5f)
            TimelineMetric.Temp -> ((values.maxOrNull() ?: 40f) + 3f).coerceAtLeast(minY + 8f)
        }
        val yRange = (maxY - minY).coerceAtLeast(1f)

        val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f) }
        val gapEffect = remember { PathEffect.dashPathEffect(floatArrayOf(3f, 8f), 0f) }
        val gridColor = scheme.outlineVariant.copy(alpha = 0.34f)
        val screenBandColor = sem.caution.copy(alpha = 0.72f)
        val screenTrackColor = scheme.onSurface.copy(alpha = 0.06f)

        val maxAxisLabel = when (metric) {
            TimelineMetric.Level -> "100%"
            TimelineMetric.Power -> "${Calc.fmtNumber(maxY.toDouble(), 0)}W"
            TimelineMetric.Temp -> "${Calc.fmtNumber(maxY.toDouble(), 0)}°"
        }
        val midAxisLabel = when (metric) {
            TimelineMetric.Level -> "50%"
            TimelineMetric.Power -> "${Calc.fmtNumber(((minY + maxY) / 2f).toDouble(), 0)}W"
            TimelineMetric.Temp -> "${Calc.fmtNumber(((minY + maxY) / 2f).toDouble(), 0)}°"
        }
        val minAxisLabel = when (metric) {
            TimelineMetric.Level -> "0%"
            TimelineMetric.Power -> "0W"
            TimelineMetric.Temp -> "${Calc.fmtNumber(minY.toDouble(), 0)}°"
        }

        Row(Modifier.fillMaxWidth().height(height)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .pointerInput(validPoints, minT, maxT) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val targetT = minT + frac * (maxT - minT)
                            val idx = validPoints.indices.minByOrNull { abs(validPoints[it].ts.toFloat() - targetT) } ?: 0
                            scrubIdx = if (scrubIdx == idx) null else idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    .pointerInput(validPoints, minT, maxT) {
                        var lastIdx = -1
                        detectHorizontalDragGestures(
                            onDragEnd = { scrubIdx = null; lastIdx = -1 },
                            onDragCancel = { scrubIdx = null; lastIdx = -1 }
                        ) { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val targetT = minT + frac * (maxT - minT)
                            val idx = validPoints.indices.minByOrNull { abs(validPoints[it].ts.toFloat() - targetT) } ?: 0
                            if (idx != lastIdx) {
                                lastIdx = idx
                                scrubIdx = idx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val topPad = 10.dp.toPx()
                    val stripAreaH = if (metric == TimelineMetric.Level) 18.dp.toPx() else 8.dp.toPx()
                    val plotH = size.height - topPad - stripAreaH
                    val baselineY = topPad + plotH
                    val w = size.width

                    // Crisp hairline dashed grid lines (100%, 50%, 0%)
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val y = topPad + plotH * frac
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 0.85.dp.toPx(),
                            pathEffect = if (frac == 1f) null else dashEffect
                        )
                    }

                    // Screen coordinates
                    val coords = validPoints.mapIndexed { i, p ->
                        val tx = if (maxT > minT) (p.ts.toFloat() - minT) / (maxT - minT) else i.toFloat() / (validPoints.size - 1)
                        val x = tx.coerceIn(0f, 1f) * w
                        val v = values[i]
                        val y = topPad + (1f - ((v - minY) / yRange).coerceIn(0f, 1f)) * plotH
                        Offset(x, y)
                    }

                    val revealX = w * reveal.value
                    fun segMaxGapMs(isCharge: Boolean) = if (isCharge) 15 * 60_000L else 60 * 60_000L

                    clipRect(left = 0f, top = 0f, right = revealX, bottom = size.height) {
                        // Subtle structured Screen-On strip track tucked directly under 0%
                        if (metric == TimelineMetric.Level) {
                            val stripH = 4.dp.toPx()
                            val stripTop = baselineY + 8.dp.toPx()
                            drawRoundRect(
                                color = screenTrackColor,
                                topLeft = Offset(0f, stripTop),
                                size = Size(w, stripH),
                                cornerRadius = CornerRadius(stripH / 2f, stripH / 2f)
                            )
                            for (i in 0 until validPoints.lastIndex) {
                                val p = validPoints[i]
                                val dt = validPoints[i + 1].ts - p.ts
                                if (p.screenOn && !p.charging && dt in 1..30 * 60_000L) {
                                    val segW = (coords[i + 1].x - coords[i].x).coerceAtLeast(3.dp.toPx())
                                    drawRoundRect(
                                        color = screenBandColor,
                                        topLeft = Offset(coords[i].x, stripTop),
                                        size = Size(segW, stripH),
                                        cornerRadius = CornerRadius(stripH / 2f, stripH / 2f)
                                    )
                                }
                            }
                        }

                        // Segment-by-segment smooth curve; breaks cleanly across unlogged time gaps!
                        var i = 0
                        while (i < validPoints.lastIndex) {
                            val isCharge = validPoints[i + 1].charging
                            val gapMs = validPoints[i + 1].ts - validPoints[i].ts
                            val segColor = when (metric) {
                                TimelineMetric.Temp -> sem.tempCurve
                                else -> if (isCharge) sem.charging else sem.discharging
                            }

                            // If there is a large unlogged gap between consecutive points, draw an honest faint dotted connector (no fake dome/fill!)
                            if (gapMs > segMaxGapMs(isCharge)) {
                                drawLine(
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.28f),
                                    start = coords[i],
                                    end = coords[i + 1],
                                    strokeWidth = 1.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = gapEffect
                                )
                                i++
                                continue
                            }

                            val segPts = mutableListOf(coords[i])
                            var j = i + 1
                            while (j <= validPoints.lastIndex) {
                                val dt = validPoints[j].ts - validPoints[j - 1].ts
                                if (validPoints[j].charging != isCharge || dt > segMaxGapMs(isCharge)) break
                                segPts.add(coords[j])
                                j++
                            }
                            val endIdx = (j - 1).coerceAtLeast(i + 1).coerceAtMost(coords.lastIndex)
                            if (segPts.size >= 2) {
                                val smoothed = smoothCurvePoints(
                                    pts = segPts,
                                    collapseFlatY = metric == TimelineMetric.Level,
                                    minY = topPad,
                                    maxY = baselineY,
                                    minDxPx = 10.dp.toPx()
                                )
                                val linePath = Path()
                                val fillPath = Path()
                                appendMonotoneCubic(linePath, smoothed, moveToFirst = true)
                                fillPath.moveTo(smoothed.first().x, baselineY)
                                fillPath.lineTo(smoothed.first().x, smoothed.first().y)
                                appendMonotoneCubic(fillPath, smoothed, moveToFirst = false)
                                fillPath.lineTo(smoothed.last().x, baselineY)
                                fillPath.close()

                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(segColor.copy(alpha = 0.20f), segColor.copy(alpha = 0.01f)),
                                        startY = topPad,
                                        endY = baselineY
                                    )
                                )
                                drawPath(
                                    path = linePath,
                                    color = segColor,
                                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                            i = endIdx
                        }
                    }

                    // Live endpoint ring dot
                    val lastCoord = coords.last()
                    val lastColor = when (metric) {
                        TimelineMetric.Temp -> sem.tempCurve
                        else -> if (validPoints.last().charging) sem.charging else sem.discharging
                    }
                    drawCircle(lastColor.copy(alpha = 0.22f), radius = 9.dp.toPx(), center = lastCoord)
                    drawCircle(lastColor, radius = 4.2.dp.toPx(), center = lastCoord)
                    drawCircle(scheme.surfaceContainerLow, radius = 1.8.dp.toPx(), center = lastCoord)

                    // Interactive scrub crosshair & node
                    scrubIdx?.let { si ->
                        val sc = coords.getOrNull(si) ?: return@let
                        val sp = validPoints[si]
                        val sColor = when (metric) {
                            TimelineMetric.Temp -> sem.tempCurve
                            else -> if (sp.charging) sem.charging else sem.discharging
                        }
                        drawLine(
                            color = sColor.copy(alpha = 0.55f),
                            start = Offset(sc.x, topPad),
                            end = Offset(sc.x, baselineY),
                            strokeWidth = 1.4.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        drawCircle(sColor.copy(alpha = 0.28f), radius = 11.dp.toPx(), center = sc)
                        drawCircle(sColor, radius = 5.4.dp.toPx(), center = sc)
                        drawCircle(Color.White, radius = 2.1.dp.toPx(), center = sc)
                    }
                }
            }

            // Right-aligned tabular axis labels (never collide with curve!)
            Column(
                Modifier
                    .padding(start = 8.dp, top = 4.dp, bottom = if (metric == TimelineMetric.Level) 16.dp else 4.dp)
                    .width(36.dp)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(maxAxisLabel, style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant.copy(alpha = 0.78f))
                Text(midAxisLabel, style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant.copy(alpha = 0.62f))
                Text(minAxisLabel, style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant.copy(alpha = 0.78f))
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(end = 44.dp, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(Calc.fmtTime(validPoints.first().ts), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
            if (validPoints.size > 2) {
                val midTs = (validPoints.first().ts + validPoints.last().ts) / 2L
                Text(Calc.fmtTime(midTs), style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
            }
            Text("Now · ${Calc.fmtTime(validPoints.last().ts)}", style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
        }
    }
}

