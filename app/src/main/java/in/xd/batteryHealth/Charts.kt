package `in`.xd.batteryHealth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Original 2-state Battery Health Meter:
 *  - Calm static precision bar with an 80% benchmark tick when unplugged (no perpetual shine!).
 *  - Alive charging state featuring a softly pulsing bolt badge + live wattage when plugged in.
 */
@Composable
fun BatteryHealthMeter(
    healthPct: Float?,
    liveLevelPct: Int?,
    charging: Boolean,
    watts: Double?,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    trackColor: Color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f),
    chargingAccent: Color = batteryColors.charging
) {
    val targetFrac = ((healthPct ?: (liveLevelPct?.toFloat() ?: 0f)) / 100f).coerceIn(0f, 1f)
    val animFrac by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = ExpressiveMotion.screenTween(620),
        label = "bh-meter-frac"
    )
    // Gentle breathing ONLY in the charging state — calm and still when unplugged.
    val pulseAlpha = if (charging) {
        val inf = rememberInfiniteTransition(label = "bh-chg-pulse")
        inf.animateFloat(
            initialValue = 0.68f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "alpha"
        ).value
    } else 1f

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Architectural precision meter bar with 80% reference notch
        Box(
            Modifier
                .weight(1f)
                .height(34.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(trackColor)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val fillW = size.width * animFrac
                if (fillW > 2f && healthPct != null) {
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset.Zero,
                        size = Size(fillW, size.height),
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    )
                }
                // Subtle 20% / 40% / 60% / 80% calibration hairlines
                listOf(0.2f, 0.4f, 0.6f, 0.8f).forEach { mark ->
                    val mx = size.width * mark
                    val isBench = mark == 0.8f
                    val markColor = if (mx < fillW && healthPct != null) {
                        Color.Black.copy(alpha = if (isBench) 0.28f else 0.14f)
                    } else {
                        accentColor.copy(alpha = if (isBench) 0.36f else 0.16f)
                    }
                    val tickH = if (isBench) size.height * 0.56f else size.height * 0.32f
                    val y0 = (size.height - tickH) / 2f
                    drawLine(markColor, Offset(mx, y0), Offset(mx, y0 + tickH), strokeWidth = (if (isBench) 2.dp else 1.2.dp).toPx(), cap = StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        // Distinct 2-state status glyph: calm battery icon OR live charging bolt + watts pill
        if (charging) {
            Row(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.18f * pulseAlpha + 0.06f))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Bolt,
                    contentDescription = "Charging",
                    tint = accentColor.copy(alpha = pulseAlpha),
                    modifier = Modifier.size(18.dp)
                )
                if (watts != null && watts > 0.05) {
                    Spacer(Modifier.width(3.dp))
                    Text(
                        "${Calc.fmtNumber(watts, if (watts >= 10) 0 else 1)}W",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1
                    )
                }
            }
        } else {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(trackColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.BatteryStd,
                    contentDescription = "On battery",
                    tint = accentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Style 4 Liquid Meniscus Battery Cell:
 *  - Calm static chamber showing Health % with an 80% dashed benchmark line when on battery (zero animation cost).
 *  - Fluid live charging state showing live charge level % with dual counter-scrolling sine waves,
 *    subtle gradient sheen, and rising translucent bubbles that wobble and fade at the meniscus.
 */
@Composable
fun BatteryHealthCell(
    healthPct: Float?,
    liveLevelPct: Int?,
    charging: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    waveHighlightColor: Color = accentColor
) {
    val targetFrac = (if (charging && liveLevelPct != null) liveLevelPct / 100f else (healthPct ?: (liveLevelPct?.toFloat() ?: 0f)) / 100f).coerceIn(0f, 1f)
    val animFrac by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = ExpressiveMotion.screenTween(640),
        label = "bh-cell-frac"
    )
    val inf = if (charging) rememberInfiniteTransition(label = "bh-liquid") else null
    val wavePhase = inf?.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "wave-phase"
    )?.value ?: 0f
    val bubbleTime = inf?.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "bubble-time"
    )?.value ?: 0f
    val pulseAlpha = inf?.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bolt-pulse"
    )?.value ?: 1f

    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
    val frontWave = remember { Path() }
    val backWave = remember { Path() }
    val crest = remember { Path() }
    val chamber = remember { Path() }
    // Deterministic bubble specs: (xFrac, radiusDp, speedMult, phaseOffset, wobbleDp)
    val bubbles = remember {
        listOf(
            floatArrayOf(0.14f, 2.8f, 1.0f, 0.04f, 3.4f),
            floatArrayOf(0.32f, 4.2f, 1.0f, 0.24f, 4.6f),
            floatArrayOf(0.55f, 2.4f, 2.0f, 0.11f, 2.8f),
            floatArrayOf(0.76f, 4.5f, 1.0f, 0.52f, 4.1f),
            floatArrayOf(0.24f, 2.1f, 2.0f, 0.39f, 2.5f),
            floatArrayOf(0.66f, 3.3f, 1.0f, 0.74f, 3.6f),
            floatArrayOf(0.45f, 2.7f, 2.0f, 0.63f, 3.0f),
            floatArrayOf(0.84f, 2.5f, 2.0f, 0.31f, 2.3f),
            floatArrayOf(0.20f, 3.6f, 1.0f, 0.85f, 3.7f),
            floatArrayOf(0.51f, 3.9f, 1.0f, 0.41f, 4.0f),
            floatArrayOf(0.71f, 2.0f, 2.0f, 0.88f, 2.2f),
            floatArrayOf(0.38f, 2.6f, 2.0f, 0.17f, 3.1f)
        )
    }

    Box(
        modifier
            .width(84.dp)
            .height(128.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val capW = 30.dp.toPx()
            val capH = 7.dp.toPx()
            val capGap = 3.dp.toPx()
            val bodyTop = capH + capGap
            val bodyH = h - bodyTop
            val bodyR = 22.dp.toPx()
            val inset = 5.5.dp.toPx()

            // Top terminal cap
            drawRoundRect(
                color = accentColor.copy(alpha = 0.34f),
                topLeft = Offset((w - capW) / 2f, 0f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capH / 2f, capH / 2f)
            )

            // Outer translucent shell + crisp rim
            drawRoundRect(
                color = accentColor.copy(alpha = 0.10f),
                topLeft = Offset(0f, bodyTop),
                size = Size(w, bodyH),
                cornerRadius = CornerRadius(bodyR, bodyR)
            )
            drawRoundRect(
                color = accentColor.copy(alpha = 0.32f),
                topLeft = Offset(1.dp.toPx(), bodyTop + 1.dp.toPx()),
                size = Size(w - 2.dp.toPx(), bodyH - 2.dp.toPx()),
                cornerRadius = CornerRadius(bodyR - 1.dp.toPx(), bodyR - 1.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )

            val innerLeft = inset
            val innerTop = bodyTop + inset
            val innerW = w - inset * 2f
            val innerH = bodyH - inset * 2f
            val innerR = 16.dp.toPx()
            chamber.rewind()
            chamber.addRoundRect(
                RoundRect(
                    left = innerLeft,
                    top = innerTop,
                    right = innerLeft + innerW,
                    bottom = innerTop + innerH,
                    cornerRadius = CornerRadius(innerR, innerR)
                )
            )

            val surfaceY = innerTop + innerH * (1f - animFrac)
            clipPath(chamber) {
                if (charging) {
                    // Taper amplitude smoothly near empty/full so wave always stays organic
                    val edgeFade = (minOf(animFrac, 1f - animFrac) * 6f).coerceIn(0.18f, 1f)
                    val ampBack = 5.2.dp.toPx() * edgeFade
                    val ampFront = 4.4.dp.toPx() * edgeFade
                    val steps = 28

                    // Back wave (slower, counter-drifting translucent depth layer)
                    backWave.rewind()
                    backWave.moveTo(innerLeft, innerTop + innerH + 2f)
                    for (i in 0..steps) {
                        val u = i.toFloat() / steps
                        val px = innerLeft + u * innerW
                        val py = surfaceY + sin(u * 2.0 * PI * 1.15 - wavePhase + 1.4).toFloat() * ampBack - 2.dp.toPx()
                        backWave.lineTo(px, py)
                    }
                    backWave.lineTo(innerLeft + innerW, innerTop + innerH + 2f)
                    backWave.close()
                    drawPath(backWave, color = waveHighlightColor.copy(alpha = 0.30f))

                    // Front wave (rich liquid body with vertical gradient sheen)
                    frontWave.rewind()
                    crest.rewind()
                    frontWave.moveTo(innerLeft, innerTop + innerH + 2f)
                    for (i in 0..steps) {
                        val u = i.toFloat() / steps
                        val px = innerLeft + u * innerW
                        val py = surfaceY + sin(u * 2.0 * PI * 1.35 + wavePhase).toFloat() * ampFront
                        frontWave.lineTo(px, py)
                        if (i == 0) crest.moveTo(px, py) else crest.lineTo(px, py)
                    }
                    frontWave.lineTo(innerLeft + innerW, innerTop + innerH + 2f)
                    frontWave.close()
                    drawPath(
                        frontWave,
                        brush = Brush.verticalGradient(
                            colors = listOf(waveHighlightColor.copy(alpha = 0.98f), accentColor.copy(alpha = 0.90f)),
                            startY = surfaceY - ampFront,
                            endY = innerTop + innerH
                        )
                    )

                    // Luminous specular meniscus crest gliding along the front wave surface
                    drawPath(
                        path = crest,
                        color = Color.White.copy(alpha = 0.50f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Rising energy shimmer band inside the liquid column
                    val liquidHeight = (innerTop + innerH - surfaceY).coerceAtLeast(1f)
                    val sheenCenterY = innerTop + innerH - bubbleTime * (liquidHeight + 30.dp.toPx())
                    val sheenHalf = 16.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent),
                            startY = sheenCenterY - sheenHalf,
                            endY = sheenCenterY + sheenHalf
                        ),
                        topLeft = Offset(innerLeft, surfaceY - ampFront),
                        size = Size(innerW, liquidHeight + ampFront + 2f)
                    )

                    // Rising wobbling bubbles with rim highlight & meniscus pop ring
                    bubbles.forEach { b ->
                        val prog = (bubbleTime * b[2] + b[3]) % 1f
                        val by = innerTop + innerH - prog * (liquidHeight + 10.dp.toPx())
                        val sway = sin(prog * 2.0 * PI * 1.8 + b[3] * 10.0).toFloat() * b[4].dp.toPx()
                        val bx = (innerLeft + innerW * b[0] + sway).coerceIn(innerLeft + 4.dp.toPx(), innerLeft + innerW - 4.dp.toPx())
                        val br = b[1].dp.toPx() * (0.68f + 0.48f * prog)
                        val distFromTop = by - surfaceY
                        if (distFromTop > -1.dp.toPx() && by < innerTop + innerH + 2.dp.toPx()) {
                            val fadeIn = (prog * 5.5f).coerceIn(0f, 1f)
                            val fadeOut = (distFromTop / 9.dp.toPx()).coerceIn(0f, 1f)
                            val alpha = (fadeIn * fadeOut).coerceIn(0f, 1f)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.24f * alpha),
                                radius = br,
                                center = Offset(bx, by)
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.36f * alpha),
                                radius = br,
                                center = Offset(bx, by),
                                style = Stroke(width = 0.8.dp.toPx())
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.62f * alpha),
                                radius = (br * 0.28f).coerceAtLeast(0.8.dp.toPx()),
                                center = Offset(bx - br * 0.30f, by - br * 0.30f)
                            )
                        } else if (distFromTop in (-7.dp.toPx())..(-1.dp.toPx())) {
                            // Subtle pop ripple right as the bubble breaks through the meniscus
                            val popProg = ((-distFromTop) / 6.dp.toPx()).coerceIn(0f, 1f)
                            drawCircle(
                                color = Color.White.copy(alpha = (1f - popProg) * 0.42f),
                                radius = br * (1.0f + popProg * 0.75f),
                                center = Offset(bx, surfaceY + 0.5.dp.toPx()),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                } else {
                    val fillH = innerH * animFrac
                    if (fillH > 2f) {
                        drawRoundRect(
                            color = accentColor.copy(alpha = if (healthPct != null) 0.92f else 0.44f),
                            topLeft = Offset(innerLeft, surfaceY),
                            size = Size(innerW, fillH + 4.dp.toPx()),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                    }
                }
            }

            // 80% benchmark dashed line across chamber (clear on both filled & empty areas)
            val y80 = innerTop + innerH * 0.20f
            val lineColor = if (!charging && animFrac >= 0.80f && healthPct != null) {
                containerColor.copy(alpha = 0.50f)
            } else if (charging && animFrac >= 0.80f) {
                containerColor.copy(alpha = 0.55f)
            } else {
                accentColor.copy(alpha = 0.46f)
            }
            drawLine(
                color = lineColor,
                start = Offset(innerLeft + 5.dp.toPx(), y80),
                end = Offset(innerLeft + innerW - 5.dp.toPx(), y80),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = dash
            )
        }

        if (charging) {
            Box(Modifier.padding(top = 10.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f * pulseAlpha))
                )
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(containerColor.copy(alpha = 0.90f * pulseAlpha)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Bolt,
                        contentDescription = "Charging",
                        tint = accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

/**
 * Collapses redundant flat integer-% plateaus to smooth trend midpoints and applies
 * gentle clamped smoothing so curves glide cleanly without staircase steps or overshoot.
 */
private fun smoothCurvePoints(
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
private fun smoothOffsetsInPlace(pts: List<Offset>, minY: Float, maxY: Float, passes: Int = 1): List<Offset> {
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
private fun appendMonotoneCubic(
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
    var mode by remember { mutableStateOf(0) } // 0 Power, 1 Level, 2 Temp
    var showPeak by remember { mutableStateOf(false) }
    var scrubIdx by remember { mutableStateOf<Int?>(null) }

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

    val hasTwoPowers = remember(samples) { samples.any { it.highW > it.watts + 0.15 } }
    val hasTemp = remember(samples) { samples.any { it.tempC > 0.1 } }
    val activeMode = if (mode == 2 && !hasTemp) 1 else mode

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
                0 -> (if (avgW > 0.05) "${Calc.fmtNumber(avgW)} W" else "—") to "Average power"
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
        Row(Modifier.fillMaxWidth().height(162.dp)) {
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
private fun SessionMiniStatCell(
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

/**
 * Iconic M3 Expressive organic scalloped gauge using RoundedPolygon (cookie/clover badge)
 * with smooth spring arc progress, glowing live tip dot, and optional charging rotation shimmer.
 */
@Composable
fun OrganicHealthGauge(
    progress: Float?,
    displayText: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
    accentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    trackColor: Color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f),
    badgeFill: Color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.10f),
    charging: Boolean = false
) {
    val targetSweep = ((progress ?: 0f).coerceIn(0f, 1f)) * 270f
    val animSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = ExpressiveMotion.spatialDefault(),
        label = "gauge-sweep"
    )
    val inf = rememberInfiniteTransition(label = "gauge-rot")
    val slowRot by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (charging) 14000 else 36000, easing = LinearEasing)),
        label = "rot"
    )

    val cookiePolygon = remember {
        RoundedPolygon.star(
            numVerticesPerRadius = 10,
            radius = 1f,
            innerRadius = 0.89f,
            rounding = CornerRounding(radius = 0.22f)
        )
    }

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f
            val badgeRadius = minOf(w, h) * 0.355f

            // Rotating organic M3 Expressive cookie silhouette behind the gauge
            val rawPath = cookiePolygon.toPath().asComposePath()
            val matrix = Matrix().apply {
                translate(cx, cy)
                rotateZ(slowRot)
                scale(badgeRadius, badgeRadius)
            }
            rawPath.transform(matrix)
            drawPath(rawPath, color = badgeFill)

            // Sweep arc track & active progress
            val strokePx = 11.dp.toPx()
            val arcRadius = minOf(w, h) / 2f - strokePx * 0.7f
            val topLeft = Offset(cx - arcRadius, cy - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animSweep > 0.5f) {
                drawArc(
                    color = accentColor,
                    startAngle = 135f,
                    sweepAngle = animSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                // Glowing endpoint bead
                val endRad = ((135f + animSweep) * PI / 180.0)
                val ex = cx + arcRadius * cos(endRad).toFloat()
                val ey = cy + arcRadius * sin(endRad).toFloat()
                drawCircle(accentColor.copy(alpha = 0.28f), radius = strokePx * 0.9f, center = Offset(ex, ey))
                drawCircle(accentColor, radius = strokePx * 0.36f, center = Offset(ex, ey))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                RollingDigits(
                    text = displayText,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFamily = GoogleSansDisplay,
                        fontSize = if (displayText.length >= 3) 38.sp else 46.sp,
                        lineHeight = 46.sp
                    ),
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                if (progress != null) {
                    Text(
                        "%",
                        style = MaterialTheme.typography.titleMedium,
                        color = accentColor.copy(alpha = 0.8f),
                        modifier = Modifier.padding(bottom = 7.dp, start = 1.dp)
                    )
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor.copy(alpha = 0.72f),
                maxLines = 1
            )
        }
    }
}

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

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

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
