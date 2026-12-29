package `in`.xd.batteryHealth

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import kotlin.math.PI
import kotlin.math.cos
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

