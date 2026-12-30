package `in`.xd.batteryHealth

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val SHAPE_POINTS = 120

/** Cosine-modulated polar shapes matching ColorOS Enhancer's ShapeView. */
enum class PolarShape(val lobes: Int, val amp: Float) {
    Circle(1, 0f),
    Cookie4(4, 0.085f),
    Clover(4, 0.13f),
    Gem(6, 0.055f),
    Sunny(8, 0.07f),
    Cookie(9, 0.05f),
    Burst(12, 0.045f);

    val radii: FloatArray = FloatArray(SHAPE_POINTS).also { out ->
        val phase = if (lobes == 4) PI / 4.0 else -PI / 2.0
        var maxExtent = 0f
        for (i in 0 until SHAPE_POINTS) {
            val theta = (i * 2.0 * PI) / SHAPE_POINTS
            val r = ((1.0 - amp) + amp * cos(lobes * (theta - phase))).toFloat()
            out[i] = r
            val extent = r * maxOf(kotlin.math.abs(cos(theta)), kotlin.math.abs(sin(theta))).toFloat()
            if (extent > maxExtent) maxExtent = extent
        }
        for (i in out.indices) out[i] = out[i] / maxExtent.coerceAtLeast(0.001f)
    }

    companion object {
        val CYCLE = listOf(Cookie, Clover, Sunny, Gem, Cookie4, Burst)
        val COS = FloatArray(SHAPE_POINTS) { cos((it * 2.0 * PI) / SHAPE_POINTS).toFloat() }
        val SIN = FloatArray(SHAPE_POINTS) { sin((it * 2.0 * PI) / SHAPE_POINTS).toFloat() }

        fun buildPath(path: Path, radii: FloatArray, cx: Float, cy: Float, radius: Float) {
            path.rewind()
            for (i in 0 until SHAPE_POINTS) {
                val x = cx + radii[i] * radius * COS[i]
                val y = cy + radii[i] * radius * SIN[i]
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
    }
}

/** Morphable M3 Expressive shape badge used in Setup satellites, hero morph & About monogram. */
@Composable
fun ExpressiveShapeBadge(
    shape: PolarShape,
    bgColor: Color,
    fgColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    icon: ImageVector? = null,
    iconFraction: Float = 0.50f,
    labelText: String? = null
) {
    val curBg by animateColorAsState(bgColor, ExpressiveMotion.effectsTween(220), label = "shape-bg")
    val curFg by animateColorAsState(fgColor, ExpressiveMotion.effectsTween(220), label = "shape-fg")
    val fromRadii = remember { shape.radii.copyOf() }
    val curRadii = remember { shape.radii.copyOf() }
    val morph = remember { Animatable(1f) }
    val drawPath = remember { Path() }

    LaunchedEffect(shape) {
        System.arraycopy(curRadii, 0, fromRadii, 0, SHAPE_POINTS)
        morph.snapTo(0f)
        morph.animateTo(1f, ExpressiveMotion.spatialBouncy())
    }

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val f = morph.value
            for (i in 0 until SHAPE_POINTS) {
                curRadii[i] = fromRadii[i] + (shape.radii[i] - fromRadii[i]) * f
            }
            val r = minOf(this.size.width, this.size.height) / 2f
            PolarShape.buildPath(drawPath, curRadii, this.size.width / 2f, this.size.height / 2f, r)
            drawPath(drawPath, color = curBg)
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = curFg, modifier = Modifier.size(size * iconFraction))
        } else if (labelText != null) {
            Text(
                labelText,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = displayFontFamily, fontWeight = FontWeight.Bold),
                color = curFg
            )
        }
    }
}

private data class OrbitFeature(
    val title: String,
    val detail: String,
    val icon: ImageVector,
    val heroShape: PolarShape
)

/** Celebratory tumbling M3 geometric shape burst fired on the final onboarding step. */
@Composable
private fun ShapeConfettiBurst(
    trigger: Int,
    originX: Float,
    originY: Float,
    modifier: Modifier = Modifier
) {
    if (trigger <= 0) return
    val progress = remember(trigger) { Animatable(0f) }
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val particles = remember(trigger) {
        val rng = Random(trigger * 1337L + 42L)
        val palette = listOf(scheme.primary, scheme.primaryContainer, scheme.onPrimaryContainer, scheme.secondaryContainer)
        val allShapes = PolarShape.entries
        List(28) { idx ->
            val angle = ((idx + rng.nextFloat()) * 2.0 * PI) / 28.0
            val speedPx = with(density) { (260 + rng.nextInt(260)).dp.toPx() }
            val radiusPx = with(density) { (5 + rng.nextInt(6)).dp.toPx() }
            val p = Path()
            PolarShape.buildPath(p, allShapes[idx % allShapes.size].radii, 0f, 0f, radiusPx)
            Triple(
                p,
                floatArrayOf(
                    (cos(angle) * speedPx).toFloat(),
                    (sin(angle) * speedPx).toFloat() - with(density) { 150.dp.toPx() },
                    (rng.nextFloat() - 0.5f) * 720f
                ),
                palette[idx % palette.size]
            )
        }
    }
    val gravityPx = with(density) { 540.dp.toPx() }

    LaunchedEffect(trigger) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1500, easing = LinearEasing))
    }

    if (progress.value < 0.995f) {
        Canvas(modifier.fillMaxSize()) {
            val t = progress.value * 1.5f
            val expTerm = ((1.0 - exp(-2.2 * t)) / 2.2).toFloat()
            val alpha = ((1f - progress.value) * 2.4f).coerceIn(0f, 1f)
            particles.forEach { (path, kin, color) ->
                val x = originX + kin[0] * expTerm
                val y = originY + kin[1] * expTerm + gravityPx * t * t * 0.5f
                translate(left = x, top = y) {
                    rotate(degrees = kin[2] * t, pivot = Offset.Zero) {
                        drawPath(path, color = color.copy(alpha = alpha))
                    }
                }
            }
        }
    }
}

@Composable
fun SetupFlow(repo: AppRepo, onDone: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var step by rememberSaveable { mutableIntStateOf(repo.prefs.setupStep.coerceIn(0, 4)) }
    var showCapacity by remember { mutableStateOf(false) }
    var showLimit by remember { mutableStateOf(false) }
    var celebrated by rememberSaveable { mutableStateOf(false) }
    var confettiTick by remember { mutableIntStateOf(0) }

    val notifications = Notifications.hasPermission(context)
    val usage = UsageReader.hasAccess(context)

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && repo.prefs.monitor) MonitorJob.startMonitor(context)
        repo.notifyPrefs()
    }

    fun go(next: Int) {
        val target = next.coerceIn(0, 4)
        if (target > step && target == 4 && !celebrated) {
            celebrated = true
            confettiTick++
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        step = target
        repo.prefs.setupStep = target
    }

    val allPermsOk = notifications && usage && repo.prefs.monitor
    val heroShape = when (step) {
        1 -> if (allPermsOk) PolarShape.Cookie else PolarShape.Gem
        2 -> PolarShape.Cookie4
        3 -> PolarShape.Clover
        else -> PolarShape.Burst
    }
    val heroIcon = when (step) {
        1 -> if (allPermsOk) Icons.Rounded.Check else Icons.Rounded.Shield
        2 -> Icons.Rounded.BatteryChargingFull
        3 -> Icons.Rounded.Terminal
        else -> Icons.Rounded.Check
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val isWelcome = step == 0
        val panelTopDp by animateDpAsState(
            targetValue = if (isWelcome) 28.dp else 112.dp,
            animationSpec = ExpressiveMotion.spatialDefault(),
            label = "panel-top"
        )
        val heroSizeDp = 74.dp
        val heroCenterX = 24.dp + 37.dp
        val heroCenterY = 56.dp
        val heroCxPx = with(density) { heroCenterX.toPx() }
        val heroCyPx = with(density) { heroCenterY.toPx() }

        // Scrollable step content (Step 0 gets an original live-device welcome showcase!)
        AnimatedContent(
            targetState = step,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = panelTopDp, bottom = 84.dp),
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(ExpressiveMotion.screenTween(420)) { w -> if (forward) w / 4 else -w / 4 } + fadeIn(ExpressiveMotion.effectsTween(240)))
                    .togetherWith(slideOutHorizontally(ExpressiveMotion.effectsTween(200)) { w -> if (forward) -w / 6 else w / 6 } + fadeOut(ExpressiveMotion.effectsTween(160)))
            },
            label = "setup-step"
        ) { current ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 6.dp)
            ) {
                when (current) {
                    0 -> WelcomePanel(repo = repo)
                    1 -> PermissionsStep(
                        notifications, usage, repo.prefs.monitor,
                        onEnableNotifications = { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        onOpenUsage = { openUsageAccess(context) },
                        onOpenBatterySettings = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                        onEnableMonitor = {
                            if (!notifications && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            repo.setMonitor(true)
                        }
                    )
                    2 -> PhoneStep(repo, { showCapacity = true }, { showLimit = true })
                    3 -> AdvancedStep()
                    else -> AllSetStep(repo)
                }
            }
        }

        // Step header badge for steps 1–4 (Welcome step 0 uses its own original layout!)
        androidx.compose.animation.AnimatedVisibility(
            visible = !isWelcome,
            enter = fadeIn(ExpressiveMotion.effectsTween(220)) + scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.72f),
            exit = fadeOut(ExpressiveMotion.effectsTween(120)) + scaleOut(targetScale = 0.75f),
            modifier = Modifier.offset(x = 24.dp, y = 56.dp - heroSizeDp / 2f)
        ) {
            ExpressiveShapeBadge(
                shape = heroShape,
                bgColor = MaterialTheme.colorScheme.primaryContainer,
                fgColor = MaterialTheme.colorScheme.onPrimaryContainer,
                size = heroSizeDp,
                icon = heroIcon,
                iconFraction = 0.44f
            )
        }

        // Celebratory shape confetti on "All set" step
        ShapeConfettiBurst(
            trigger = confettiTick,
            originX = heroCxPx.coerceIn(0f, widthPx),
            originY = heroCyPx.coerceIn(0f, heightPx)
        )

        // Bottom Footer: Skip/Back · Stretching StepDots · Get started/Continue/Finish
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { if (step == 0) onDone() else go(step - 1) },
                modifier = Modifier.width(84.dp).height(52.dp),
                shape = PillShape
            ) {
                Text(if (step == 0) "Skip" else "Back", style = MaterialTheme.typography.labelLarge)
            }
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0..4) {
                    val active = i == step
                    val done = i < step
                    val w by animateDpAsState(if (active) 28.dp else 9.dp, ExpressiveMotion.spatialBouncy(), label = "dot-$i")
                    Box(
                        Modifier
                            .width(w)
                            .height(8.dp)
                            .clip(PillShape)
                            .background(
                                when {
                                    active -> MaterialTheme.colorScheme.primary
                                    done -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            )
                    )
                }
            }
            PrimaryButton(
                text = when (step) { 0 -> "Start"; 4 -> "Finish"; else -> "Next" },
                onClick = { if (step < 4) go(step + 1) else onDone() },
                modifier = Modifier.width(120.dp)
            )
        }
    }
    }

    if (showCapacity) {
        NumberDialog(
            title = "Original capacity",
            label = "Rated capacity",
            initial = if (repo.prefs.designMah > 0) repo.prefs.designMah.toString() else "",
            suffix = "mAh",
            helper = "Enter the battery capacity from your phone's spec sheet.",
            minValue = 500,
            maxValue = 30000,
            icon = Icons.Rounded.Memory,
            presets = listOf(4500, 5000, 5500, 6000),
            presetFormat = { "${it / 1000.0}k".replace(".0k", "k") },
            onConfirm = { v -> repo.prefs.designMah = v; repo.recompute() },
            onDismiss = { showCapacity = false }
        )
    }
    if (showLimit) {
        val opts = listOf("No limit", "70%", "75%", "80%", "85%", "90%", "95%")
        val vals = listOf(0, 70, 75, 80, 85, 90, 95)
        ChoiceDialog("Charge limit", opts, vals.indexOf(repo.prefs.chargeLimit).coerceAtLeast(0), { repo.prefs.chargeLimit = vals[it]; repo.notifyPrefs() }, { showLimit = false })
    }
}

@Composable
private fun WelcomePanel(repo: AppRepo) {
    val s = repo.snapshot
    val sem = batteryColors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Spacer(Modifier.height(4.dp))
        // Kicker badge
        Pill(
            text = "ON-DEVICE TELEMETRY",
            container = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.onPrimaryContainer,
            icon = Icons.Rounded.Bolt
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Know your\nbattery for real.",
            style = MaterialTheme.typography.displayMedium.copy(
                fontFamily = displayFontFamily,
                fontWeight = FontWeight.Bold,
                lineHeight = 46.sp
            ),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Real capacity from Android's fuel gauge, smooth charge curves, and zero ads — measured honestly on your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(16.dp))

        // Original live hardware snapshot preview card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "LIVE SNAPSHOT",
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.2.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier.weight(1f)
                    )
                    Pill(
                        text = if (s.charging) "Charging" else s.statusLabel,
                        container = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                        leadingDot = if (s.charging) sem.charging else sem.discharging,
                        dotActive = s.charging
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        s.level?.let { "$it%" } ?: "—",
                        style = MaterialTheme.typography.displayMedium.copy(fontFamily = displayFontFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        listOfNotNull(
                            s.tempC?.let { Calc.fmtTemp(it) },
                            s.voltageMv?.let { "${Calc.fmtNumber(it / 1000.0, 2)} V" }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                BatteryHealthMeter(
                    healthPct = s.level?.toFloat(),
                    liveLevelPct = s.level,
                    charging = s.charging && !s.full,
                    watts = s.powerW?.takeIf { s.charging && !s.full && it > 0.05 },
                    accentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                    chargingAccent = sem.charging
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // 3 calm feature pillars
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    "Weighted health math", shape,
                    subtitle = "Combines chip data, 100% reads & sessions",
                    icon = Icons.Rounded.Favorite,
                    showChevron = false
                )
                1 -> GroupedActionTile(
                    "Live usage & 3-mode charts", shape,
                    subtitle = "Smooth power, level & temperature curves",
                    icon = Icons.Rounded.Bolt,
                    showChevron = false
                )
                else -> GroupedActionTile(
                    "Local-first & private", shape,
                    subtitle = "Stats stay on-device; internet only checks updates",
                    icon = Icons.Rounded.Lock,
                    showChevron = false
                )
            }
        }
    }
}

@Composable
private fun PermissionsStep(
    notifications: Boolean, usage: Boolean, monitorOn: Boolean,
    onEnableNotifications: () -> Unit, onOpenUsage: () -> Unit,
    onOpenBatterySettings: () -> Unit, onEnableMonitor: () -> Unit
) {
    Text("Permissions", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(4.dp))
    Text("All optional. Each lets the app measure a bit more cleanly.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    GroupedContainer(4) { i, shape ->
        when (i) {
            0 -> GroupedActionTile("Battery Monitor", shape, subtitle = "Logs sessions, screen time & alerts", value = if (monitorOn) "On" else "Turn on", valueColor = if (monitorOn) batteryColors.healthy else MaterialTheme.colorScheme.primary, icon = Icons.Rounded.MonitorHeart, onClick = onEnableMonitor)
            1 -> GroupedActionTile("Notifications", shape, subtitle = "Live status bar % & alerts", value = if (notifications) "OK" else "Allow", valueColor = if (notifications) batteryColors.healthy else MaterialTheme.colorScheme.primary, icon = Icons.Rounded.Notifications, onClick = onEnableNotifications)
            2 -> GroupedActionTile("Usage access", shape, subtitle = "Exact screen-on time", value = if (usage) "OK" else "Allow", valueColor = if (usage) batteryColors.healthy else MaterialTheme.colorScheme.primary, icon = Icons.Rounded.Schedule, onClick = onOpenUsage)
            else -> GroupedActionTile("Background access", shape, subtitle = "Prevents overnight stoppage", value = "Open", icon = Icons.Rounded.BatteryChargingFull, onClick = onOpenBatterySettings)
        }
    }
}

@Composable
private fun PhoneStep(repo: AppRepo, onEditCapacity: () -> Unit, onEditLimit: () -> Unit) {
    val detected = remember { BatteryReader.readPhoneCapacity(repo.appContextCompat()) }
    Text("Your phone", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(4.dp))
    Text("Confirm rated capacity so health % is accurate.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    GroupedContainer(2) { i, shape ->
        when (i) {
            0 -> GroupedActionTile(
                "Original capacity", shape,
                subtitle = if (repo.prefs.designMah > 0) "Manual override" else "Auto-detected",
                value = if (repo.prefs.designMah > 0) "${Calc.fmtInt(repo.prefs.designMah)} mAh" else detected?.let { "${Calc.fmtInt(it)} mAh" } ?: "Set",
                icon = Icons.Rounded.Memory,
                onClick = onEditCapacity
            )
            else -> GroupedActionTile(
                "Usual charge limit", shape,
                subtitle = "Hint for estimates below 100%",
                value = if (repo.prefs.chargeLimit > 0) "${repo.prefs.chargeLimit}%" else "None",
                icon = Icons.Rounded.BatteryChargingFull,
                onClick = onEditLimit
            )
        }
    }
}

@Composable
private fun AdvancedStep() {
    Text("Advanced Mode", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(4.dp))
    Text("Optional. Adds per-app battery use & wakelocks.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    GroupedContainer(2) { i, shape ->
        when (i) {
            0 -> GroupedActionTile("One-time ADB permission", shape, subtitle = "Run two commands once for live reads", icon = Icons.Rounded.Terminal, showChevron = false)
            else -> GroupedActionTile("Import batterystats file", shape, subtitle = "Pick dumpsys output anytime in Settings", icon = Icons.Rounded.Download, showChevron = false)
        }
    }
}

@Composable
private fun AllSetStep(repo: AppRepo) {
    Text("You're all set", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(4.dp))
    Text("Everything can be tweaked anytime in Settings.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    val detected = remember { BatteryReader.readPhoneCapacity(repo.appContextCompat()) }
    val rows = listOf(
        "Capacity" to (if (repo.prefs.designMah > 0) "${Calc.fmtInt(repo.prefs.designMah)} mAh" else detected?.let { "${Calc.fmtInt(it)} mAh (auto)" } ?: "—"),
        "Charge limit" to (if (repo.prefs.chargeLimit > 0) "${repo.prefs.chargeLimit}%" else "None"),
        "Battery Monitor" to (if (repo.prefs.monitor) "On" else "Off"),
        "Notifications" to (if (Notifications.hasPermission(repo.appContextCompat())) "Allowed" else "Off")
    )
    GroupedContainer(rows.size) { i, shape ->
        GroupedActionTile(rows[i].first, shape, value = rows[i].second, showChevron = false)
    }
}
