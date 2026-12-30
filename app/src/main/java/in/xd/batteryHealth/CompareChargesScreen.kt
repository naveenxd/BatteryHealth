package `in`.xd.batteryHealth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Interpolates charging samples onto integer % points for side-by-side overlay comparisons. */
internal fun interpolateCurveByPct(samples: List<Sample>, tempMode: Boolean): List<Pair<Int, Double>> {
    val valid = samples
        .filter { if (tempMode) it.tempC > 0.1 else it.watts >= 0.5 }
        .groupBy { it.level }
        .mapNotNull { (lvl, list) ->
            if (lvl !in 0..100) null
            else lvl to list.map { if (tempMode) it.tempC else it.watts }.average()
        }
        .sortedBy { it.first }
    return valid
}

@Composable
fun CompareChargesScreen(repo: AppRepo, onBack: () -> Unit) {
    val eligible = remember(repo.sessions) {
        repo.sessions.filter { it.samples.size >= 2 }.sortedByDescending { it.end }
    }
    SubScreen(title = "Compare Charges", subtitle = "Overlay two sessions by battery %", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (eligible.size < 2) {
            AppCard {
                Text("Need at least 2 graphed charges", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Log two charging sessions with Monitor on to compare their power and temperature curves side-by-side.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@SubScreen
        }

        // Default selection prefers two differently-tagged sessions when available.
        val defaultBIdx = remember(eligible) {
            val firstTag = eligible.first().tag
            eligible.indexOfFirst { it.start != eligible.first().start && it.tag.isNotBlank() && !it.tag.equals(firstTag, ignoreCase = true) }
                .takeIf { it >= 0 } ?: 1
        }
        var idxA by remember { mutableIntStateOf(0) }
        var idxB by remember { mutableIntStateOf(defaultBIdx) }
        var pickTarget by remember { mutableStateOf<Int?>(null) } // 0 = A, 1 = B
        var mode by remember { mutableIntStateOf(0) } // 0 = Power, 1 = Temp
        val sem = batteryColors
        val colorA = sem.charging
        val colorB = MaterialTheme.colorScheme.tertiary

        val safeA = eligible[idxA.coerceIn(0, eligible.lastIndex)]
        val safeB = eligible[idxB.coerceIn(0, eligible.lastIndex)]
        val labels = remember(eligible) {
            eligible.map { s ->
                val tag = if (s.tag.isNotBlank()) " · ${s.tag}" else ""
                "${Calc.fmtShortDate(s.start)} · ${s.startLevel}%→${s.endLevel}%$tag"
            }
        }

        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ComparePickerChip("Session A", labels[idxA.coerceIn(0, labels.lastIndex)], colorA, Modifier.weight(1f).fillMaxHeight()) { pickTarget = 0 }
            ComparePickerChip("Session B", labels[idxB.coerceIn(0, labels.lastIndex)], colorB, Modifier.weight(1f).fillMaxHeight()) { pickTarget = 1 }
        }

        Spacer(Modifier.height(10.dp))
        ExpressiveSegmentedTabs(
            options = listOf("Power (W)", "Temp (${Calc.tempUnit()})"),
            selectedIndex = mode,
            onSelect = { mode = it }
        )

        val curveA = remember(safeA, mode) { interpolateCurveByPct(safeA.samples, tempMode = mode == 1) }
        val curveB = remember(safeB, mode) { interpolateCurveByPct(safeB.samples, tempMode = mode == 1) }

        Spacer(Modifier.height(10.dp))
        AppCard(padding = PaddingValues(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot("A · ${safeA.tag.ifBlank { Calc.fmtShortDate(safeA.start) }}", colorA, Modifier.weight(1f))
                LegendDot("B · ${safeB.tag.ifBlank { Calc.fmtShortDate(safeB.start) }}", colorB, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            if (curveA.size < 2 && curveB.size < 2) {
                Text("Not enough readings to overlay for this metric.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                OverlayCurveChart(curveA, curveB, colorA, colorB, tempMode = mode == 1)
            }
        }

        SectionLabel("Comparison")
        val peakDiff = safeA.peakW - safeB.peakW
        val avgDiff = safeA.avgW - safeB.avgW
        val tempDiff = if (safeA.maxTemp > 0.0 && safeB.maxTemp > 0.0) safeA.maxTemp - safeB.maxTemp else null
        val durDiffMin = (safeA.durationMs - safeB.durationMs) / 60_000.0
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard(
                label = "Peak power",
                iconVec = Icons.Rounded.Bolt,
                value = "${Calc.fmtNumber(safeA.peakW, 0)} vs ${Calc.fmtNumber(safeB.peakW, 0)}",
                unit = "W",
                sub = "A ${if (peakDiff >= 0) "+" else "−"}${Calc.fmtNumber(abs(peakDiff), 1)} W",
                accentColor = colorA,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            MetricCard(
                label = "Max temp",
                iconVec = Icons.Rounded.Thermostat,
                value = "${if (safeA.maxTemp > 0) Calc.fmtTempValue(safeA.maxTemp, 0) else "—"} vs ${if (safeB.maxTemp > 0) Calc.fmtTempValue(safeB.maxTemp, 0) else "—"}",
                unit = Calc.tempUnit(),
                sub = tempDiff?.let { "A ${if (it >= 0) "+" else "−"}${Calc.fmtNumber(abs(if (Calc.useFahrenheit) it * 9.0 / 5.0 else it), 1)}${Calc.tempUnit()}" } ?: "—",
                accentColor = sem.tempCurve,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        Spacer(Modifier.height(8.dp))
        GroupedContainer(2) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    title = "Average power",
                    value = "${Calc.fmtNumber(safeA.avgW, 1)} vs ${Calc.fmtNumber(safeB.avgW, 1)} W",
                    subtitle = "Difference: ${if (avgDiff >= 0) "+" else "−"}${Calc.fmtNumber(abs(avgDiff), 1)} W",
                    icon = Icons.AutoMirrored.Rounded.CompareArrows,
                    shape = shape,
                    showChevron = false
                )
                else -> GroupedActionTile(
                    title = "Duration",
                    value = "${Calc.fmtDurationCompact(safeA.durationMs)} vs ${Calc.fmtDurationCompact(safeB.durationMs)}",
                    subtitle = "Difference: ${if (durDiffMin >= 0) "+" else "−"}${Calc.fmtNumber(abs(durDiffMin), 0)}m",
                    icon = Icons.AutoMirrored.Rounded.CompareArrows,
                    shape = shape,
                    showChevron = false
                )
            }
        }

        if (pickTarget != null) {
            val target = pickTarget!!
            ChoiceDialog(
                title = if (target == 0) "Select Session A" else "Select Session B",
                options = labels,
                selectedIndex = if (target == 0) idxA else idxB,
                onSelect = { chosen ->
                    if (target == 0) idxA = chosen else idxB = chosen
                },
                onDismiss = { pickTarget = null }
            )
        }
    }
}

@Composable
private fun ComparePickerChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    AppCard(modifier = modifier, onClick = onClick, padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.labelLarge.tabular(), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LegendDot(text: String, color: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun OverlayCurveChart(
    curveA: List<Pair<Int, Double>>,
    curveB: List<Pair<Int, Double>>,
    colorA: Color,
    colorB: Color,
    tempMode: Boolean
) {
    val allPts = curveA + curveB
    val minPct = allPts.minOf { it.first }.toFloat()
    val maxPct = allPts.maxOf { it.first }.toFloat().coerceAtLeast(minPct + 1f)
    val rawVals = allPts.map { if (tempMode) Calc.toDisplayTemp(it.second) else it.second }
    val minVal = rawVals.minOrNull() ?: 0.0
    val maxVal = (rawVals.maxOrNull() ?: 1.0).coerceAtLeast(minVal + 1.0)
    val pad = (maxVal - minVal) * 0.12
    val lo = (minVal - pad).coerceAtLeast(0.0)
    val hi = maxVal + pad
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    Column {
        Canvas(Modifier.fillMaxWidth().height(180.dp)) {
            val w = size.width
            val h = size.height
            listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                val y = h * frac
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
            }
            fun drawCurve(pts: List<Pair<Int, Double>>, color: Color) {
                if (pts.size < 2) return
                val path = Path()
                pts.forEachIndexed { idx, (pct, v) ->
                    val dv = if (tempMode) Calc.toDisplayTemp(v) else v
                    val x = ((pct - minPct) / (maxPct - minPct)) * w
                    val y = h - (((dv - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)) * h
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawCurve(curveB, colorB)
            drawCurve(curveA, colorA)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${minPct.toInt()}%", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${Calc.fmtNumber(lo, 0)}–${Calc.fmtNumber(hi, 0)} ${if (tempMode) Calc.tempUnit() else "W"}",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("${maxPct.toInt()}%", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
