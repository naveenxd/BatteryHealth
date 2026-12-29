package `in`.xd.batteryHealth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Collapses redundant flat integer-% plateaus to smooth trend midpoints and applies
 * gentle clamped smoothing so curves glide cleanly without staircase steps or overshoot.
 */
internal fun smoothCurvePoints(
    pts: List<Offset>,
    collapseFlatY: Boolean,
    minY: Float,
    maxY: Float,
    minDxPx: Float = 8f
): List<Offset> {
    if (pts.size <= 2) return pts
    val reduced = if (collapseFlatY) {
        val out = mutableListOf<Offset>()
        out.add(pts.first())
        var i = 1
        while (i < pts.lastIndex) {
            val baseY = pts[i].y
            var j = i
            while (j + 1 < pts.lastIndex && abs(pts[j + 1].y - baseY) <= 0.75f) j++
            if (j > i) {
                // Keep one smooth midpoint anchor for flat integer-% shelves
                out.add(Offset((pts[i].x + pts[j].x) * 0.5f, baseY))
            } else {
                out.add(pts[i])
            }
            i = j + 1
        }
        out.add(pts.last())
        out
    } else {
        val out = mutableListOf<Offset>()
        out.add(pts.first())
        var i = 1
        while (i < pts.lastIndex) {
            var sumX = pts[i].x
            var sumY = pts[i].y
            var count = 1
            var j = i + 1
            while (j < pts.lastIndex && pts[j].x - pts[i].x < minDxPx) {
                sumX += pts[j].x
                sumY += pts[j].y
                count++
                j++
            }
            out.add(Offset(sumX / count, sumY / count))
            i = j
        }
        out.add(pts.last())
        out
    }
    if (reduced.size <= 2) return reduced
    val pass = if (collapseFlatY) 2 else 1
    var cur: List<Offset> = reduced
    repeat(pass) {
        cur = List(cur.size) { idx ->
            if (idx == 0 || idx == cur.lastIndex) cur[idx]
            else {
                val sy = (cur[idx - 1].y * 0.22f + cur[idx].y * 0.56f + cur[idx + 1].y * 0.22f).coerceIn(minY, maxY)
                Offset(cur[idx].x, sy)
            }
        }
    }
    return cur
}

/** In-place gentle smoothing preserving exact 1:1 pairing between base and high series. */
internal fun smoothOffsetsInPlace(pts: List<Offset>, minY: Float, maxY: Float, passes: Int = 1): List<Offset> {
    if (pts.size <= 2 || passes <= 0) return pts
    var cur = pts
    repeat(passes) {
        cur = List(cur.size) { idx ->
            if (idx == 0 || idx == cur.lastIndex) cur[idx]
            else {
                val sy = (cur[idx - 1].y * 0.22f + cur[idx].y * 0.56f + cur[idx + 1].y * 0.22f).coerceIn(minY, maxY)
                Offset(cur[idx].x, sy)
            }
        }
    }
    return cur
}

/**
 * Fritsch–Carlson monotone cubic Hermite spline builder.
 * Passes smoothly through every sample with zero overshoot (no fake peaks below 0 or above 100%).
 */
internal fun appendMonotoneCubic(
    path: Path,
    pts: List<Offset>,
    moveToFirst: Boolean
) {
    val n = pts.size
    if (n == 0) return
    if (moveToFirst) path.moveTo(pts[0].x, pts[0].y)
    if (n == 1) return
    if (n == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return
    }
    val dx = FloatArray(n - 1) { (pts[it + 1].x - pts[it].x).coerceAtLeast(0.001f) }
    val m = FloatArray(n - 1) { (pts[it + 1].y - pts[it].y) / dx[it] }
    val t = FloatArray(n)
    t[0] = m[0]
    t[n - 1] = m[n - 2]
    for (i in 1 until n - 1) {
        t[i] = if (m[i - 1] * m[i] <= 0f) 0f else (m[i - 1] + m[i]) * 0.5f
    }
    for (i in 0 until n - 1) {
        if (abs(m[i]) < 1e-6f) {
            t[i] = 0f
            t[i + 1] = 0f
        } else {
            val a = t[i] / m[i]
            val b = t[i + 1] / m[i]
            val sumSq = a * a + b * b
            if (sumSq > 9f) {
                val tau = 3f / kotlin.math.sqrt(sumSq)
                t[i] = tau * a * m[i]
                t[i + 1] = tau * b * m[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        val h = dx[i]
        val c1x = pts[i].x + h / 3f
        val c1y = pts[i].y + (t[i] * h) / 3f
        val c2x = pts[i + 1].x - h / 3f
        val c2y = pts[i + 1].y - (t[i + 1] * h) / 3f
        path.cubicTo(c1x, c1y, c2x, c2y, pts[i + 1].x, pts[i + 1].y)
    }
}


@Composable
internal fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

