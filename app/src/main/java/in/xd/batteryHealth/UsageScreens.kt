package `in`.xd.batteryHealth

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dedicated Charging tab (AccuBattery-style):
 * Live charging hero, live/last charge curve, cell config, alerts (single home!), and link to History.
 */
@Composable
fun ChargeScreen(
    repo: AppRepo,
    open: (String) -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    repo.uiVersion
    repo.prefsVersion
    val s = repo.snapshot
    val prefs = repo.prefs
    val sem = batteryColors
    val active = repo.activeSession
    val fullNow = s.full
    val chargingNow = s.charging && !fullNow
    val curveSession = remember(repo.uiVersion) {
        active?.takeIf { it.samples.size >= 2 }
            ?: repo.sessions.filter { it.samples.size >= 2 }.maxByOrNull { it.end }
    }
    var editCells by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = Spacing.md)
            .padding(bottom = Spacing.bottomBarClearance)
            .navigationBarsPadding()
    ) {
        PageHeader(
            title = "Charging",
            kicker = when {
                fullNow -> "Full · ${s.plugLabel}"
                chargingNow -> "Live · ${s.plugLabel}"
                s.plugged -> "Connected · ${s.statusLabel}"
                else -> "Unplugged · ${s.level ?: "—"}%"
            },
            liveDot = chargingNow,
            liveColor = sem.charging,
            action = if (!LocalHasNavRail.current) {
                { TonalIconButton(Icons.Rounded.Settings, "Settings", onClick = { open("settings") }) }
            } else null
        )

        Spacer(Modifier.height(10.dp))

        LiveChargingHero(repo = repo)

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().staggeredEnter(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = "Phone ETA",
                iconVec = Icons.Rounded.Schedule,
                value = when {
                    s.full -> "Full"
                    !s.charging -> "—"
                    s.etaPhoneMs != null -> Calc.fmtDurationCompact(s.etaPhoneMs)
                    else -> "—"
                },
                sub = "Android estimate",
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Cell config",
                iconVec = Icons.Rounded.Memory,
                value = if (s.cells == 2) "Dual" else "Single",
                sub = if (prefs.cells == 0) "Auto · tap to change" else "Manual override",
                modifier = Modifier.weight(1f),
                onClick = { editCells = true }
            )
        }

        if (curveSession != null) {
            val isLiveCurve = active != null && curveSession.start == active.start
            Spacer(Modifier.height(12.dp))
            AppCard(
                modifier = Modifier.staggeredEnter(2),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                padding = PaddingValues(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isLiveCurve) "Live charge curve" else "Last charge curve",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            if (isLiveCurve) "${curveSession.startLevel}% → ${curveSession.endLevel}% · in progress"
                            else "${curveSession.startLevel}% → ${curveSession.endLevel}% · ${Calc.fmtRelativeDayTime(curveSession.end)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SmallTextButton("Details", onClick = { open("session:${curveSession.start}") })
                }
                Spacer(Modifier.height(10.dp))
                SessionDetailChart(session = curveSession, live = isLiveCurve)
            }
        }

        // Single home for Charge & Temperature alert controls (Settings links here instead of duplicating!)
        SectionLabel("Alerts")
        Column(Modifier.fillMaxWidth().staggeredEnter(3), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            ExpandableAlertTile(
                title = "Charge alert",
                subtitle = if (prefs.chargeAlert) "Notify once at ${prefs.chargeAlertLevel}%" else "Off · tap toggle to pick target",
                index = 0,
                count = 2,
                checked = prefs.chargeAlert,
                onCheckedChange = { prefs.chargeAlert = it; prefs.setFlag("charge_fired", false); repo.notifyPrefs() },
                sliderLabel = "Alert level",
                value = prefs.chargeAlertLevel.coerceIn(50, 100),
                range = 50..100,
                presets = listOf(60, 80, 90, 100),
                format = { "$it%" },
                onValueChange = { v -> prefs.chargeAlertLevel = v; prefs.setFlag("charge_fired", false); repo.notifyPrefs() },
                icon = Icons.Rounded.Bolt,
                iconBg = sem.healthyContainer,
                iconTint = sem.onHealthyContainer,
                accentColor = MaterialTheme.colorScheme.primary,
                onAccentColor = MaterialTheme.colorScheme.onPrimary
            )
            ExpandableAlertTile(
                title = "Temperature alert",
                subtitle = if (prefs.tempAlert) "Warn at ${Calc.fmtTempThreshold(prefs.tempAlertC)} · re-arms −${if (prefs.useFahrenheit) "4°F" else "2°C"}" else "Off · tap toggle to pick limit",
                index = 1,
                count = 2,
                checked = prefs.tempAlert,
                onCheckedChange = { prefs.tempAlert = it; prefs.setFlag("temp_fired", false); repo.notifyPrefs() },
                sliderLabel = "Heat threshold",
                value = prefs.tempAlertC.coerceIn(35, 50),
                range = 35..50,
                presets = listOf(38, 40, 42, 45),
                format = { Calc.fmtTempThreshold(it) },
                onValueChange = { v -> prefs.tempAlertC = v; prefs.setFlag("temp_fired", false); repo.notifyPrefs() },
                icon = Icons.Rounded.Thermostat,
                iconBg = sem.cautionContainer,
                iconTint = sem.onCautionContainer,
                accentColor = sem.caution,
                onAccentColor = if (sem.caution.luminance() > 0.45f) Color(0xFF2E1A00) else Color.White
            )
        }

        Spacer(Modifier.height(14.dp))
        GroupedContainer(1, modifier = Modifier.staggeredEnter(4)) { _, shape ->
            GroupedActionTile(
                title = "View charge history",
                subtitle = if (repo.sessions.isEmpty()) "Sessions save automatically when you unplug"
                else "${Calc.plural(repo.sessions.size, "saved charge")} & monthly totals",
                icon = Icons.Rounded.History,
                shape = shape,
                onClick = { open("charge_history") }
            )
        }
    }

    if (editCells) {
        val opts = listOf("Auto-detect", "Single cell", "Dual cell")
        val vals = listOf(0, 1, 2)
        ChoiceDialog("Battery cell type", opts, vals.indexOf(prefs.cells).coerceAtLeast(0), { idx ->
            prefs.cells = vals[idx]; repo.bump()
        }, { editCells = false })
    }
}

/**
 * Dedicated Discharging tab (AccuBattery-style):
 * Screen-on / awake-off / deep-sleep split hero, live drain rates & Time left,
 * interactive 24h / Since unplug timeline graph, and clean breakdown links.
 */
@Composable
fun DrainScreen(
    repo: AppRepo,
    open: (String) -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    repo.uiVersion
    repo.prefsVersion
    val s = repo.snapshot
    val prefs = repo.prefs
    val sem = batteryColors
    val now = System.currentTimeMillis()
    var metricIndex by rememberSaveable { mutableIntStateOf(0) }
    var rangeIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = 24h, 1 = Since unplug

    val active = repo.activeDischarge?.takeIf { it.end == 0L }
    val rec = when {
        s.plugged -> repo.lastDischarge
        active != null -> active
        else -> repo.lastDischarge
    }
    val timeline = remember(repo.uiVersion, rangeIndex, rec?.start) {
        if (rangeIndex == 1 && rec != null) repo.unifiedTimeline(windowMs = 0L, minTs = rec.start)
        else repo.unifiedTimeline(windowMs = 24L * 3_600_000L)
    }
    val totalMs = rec?.liveTotalMs(now) ?: 0L
    val screenOn = rec?.let { repo.accurateScreenOnMs(it, now) } ?: 0L
    val screenOff = (totalMs - screenOn).coerceAtLeast(0L)
    val deep = rec?.liveDeepSleepMs(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())?.coerceAtMost(screenOff) ?: 0L
    val offAwake = (screenOff - deep).coerceAtLeast(0L)
    val endLevel = if (rec != null && rec.end == 0L) (s.level ?: rec.endLevel) else rec?.endLevel
    val drop = if (rec != null && endLevel != null) max(0, rec.startLevel - endLevel) else 0
    val drainRate = if (totalMs > 60_000L && drop > 0) drop / (totalMs / 3_600_000.0) else null
    val avgCurrent = remember(repo.uiVersion) { repo.avgCurrentMa(now) }
    val split = rec?.let { repo.drainSplit(it, now, s.level) }
    val powerDrawW = s.powerW?.takeIf { !s.plugged && it > 0.05 }
    val liveEst = repo.liveTimeLeft(rec, now)
    val latestNight = repo.nights.maxByOrNull { it.end }
    val stats = repo.advancedStats

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = Spacing.md)
            .padding(bottom = Spacing.bottomBarClearance)
            .navigationBarsPadding()
    ) {
        PageHeader(
            title = "Discharging",
            kicker = when {
                s.plugged -> "Plugged in · last discharge"
                rec != null -> "On battery · ${Calc.fmtDurationCompact(totalMs)}"
                else -> "On battery · ${s.level ?: "—"}%"
            },
            liveDot = !s.plugged && prefs.monitor,
            liveColor = sem.discharging,
            action = if (!LocalHasNavRail.current) {
                { TonalIconButton(Icons.Rounded.Settings, "Settings", onClick = { open("settings") }) }
            } else null
        )

        Spacer(Modifier.height(10.dp))

        LiveDischargingHero(
            rec = rec,
            level = s.level,
            monitorOn = prefs.monitor,
            totalMs = totalMs,
            screenOn = screenOn,
            offAwake = offAwake,
            deep = deep,
            drop = drop,
            drainRate = drainRate,
            onClick = if (rec != null) ({ open("discharge:${rec.start}") }) else null
        )

        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth().staggeredEnter(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(
                label = "Time left",
                iconVec = Icons.Rounded.Schedule,
                value = if (s.plugged) "—" else liveEst?.let { Calc.fmtDurationCompact(it.ms) } ?: "—",
                sub = when {
                    s.plugged -> "Unplug to estimate"
                    liveEst != null -> "${liveEst.sourceLabel} · ${Calc.fmtNumber(liveEst.ratePctPerHr)}%/h"
                    else -> "Gathering rate"
                },
                accentColor = sem.discharging,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Avg current",
                iconVec = Icons.Rounded.Bolt,
                value = avgCurrent?.let { Calc.fmtNumber(abs(it), 0) } ?: "—",
                unit = if (avgCurrent != null) "mA" else null,
                sub = powerDrawW?.let { "${Calc.fmtNumber(it)} W live draw" } ?: "1-minute average",
                accentColor = sem.caution,
                modifier = Modifier.weight(1f)
            )
        }

        if (split != null && (split.screenOnPctPerHr != null || split.screenOffPctPerHr != null)) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().staggeredEnter(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    label = "Screen on rate",
                    iconVec = Icons.Rounded.Timer,
                    value = split.screenOnPctPerHr?.let { Calc.fmtNumber(it) } ?: "—",
                    unit = if (split.screenOnPctPerHr != null) "%/h" else null,
                    sub = if (split.screenOnBasisMs >= 300_000L && split.screenOnPctPerHr != null) {
                        "${Calc.fmtNumber(split.screenOnDropPct, 0)}% over ${Calc.fmtDurationCompact(split.screenOnBasisMs)}"
                    } else "Needs more samples",
                    accentColor = sem.screenOn,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "Screen off rate",
                    iconVec = Icons.Rounded.Bedtime,
                    value = split.screenOffPctPerHr?.let { Calc.fmtNumber(it) } ?: "—",
                    unit = if (split.screenOffPctPerHr != null) "%/h" else null,
                    sub = if (split.screenOffBasisMs >= 600_000L && split.screenOffPctPerHr != null) {
                        "${Calc.fmtNumber(split.screenOffDropPct, 0)}% over ${Calc.fmtDurationCompact(split.screenOffBasisMs)}"
                    } else "Needs more samples",
                    accentColor = sem.deepSleep,
                    modifier = Modifier.weight(1f)
                )
            }
        } else if (drainRate != null) {
            Spacer(Modifier.height(10.dp))
            MetricCard(
                label = "Combined drain",
                iconVec = Icons.Rounded.Speed,
                value = Calc.fmtNumber(drainRate),
                unit = "%/h",
                sub = "$drop% in ${Calc.fmtDurationCompact(totalMs)} (incl. sleep)",
                accentColor = sem.discharging,
                modifier = Modifier.fillMaxWidth().staggeredEnter(1)
            )
        }

        Spacer(Modifier.height(12.dp))

        AppCard(
            modifier = Modifier.staggeredEnter(2),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            padding = PaddingValues(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Charge & drain graph",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Drag to inspect",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                }
                MetricMiniPills(
                    options = listOf("%", "W", Calc.tempUnit()),
                    selected = metricIndex,
                    onSelect = { metricIndex = it }
                )
            }
            Spacer(Modifier.height(10.dp))
            UnifiedTimelineChart(
                points = timeline,
                metric = TimelineMetric.entries[metricIndex.coerceIn(0, TimelineMetric.entries.lastIndex)],
                height = 188.dp
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("24h", "Since unplug").forEachIndexed { idx, lbl ->
                    val selected = rangeIndex == idx
                    Box(
                        Modifier
                            .clip(PillShape)
                            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                            .clickable { rangeIndex = idx }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            lbl,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        SectionLabel("Breakdown")
        GroupedContainer(3, modifier = Modifier.staggeredEnter(3)) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    title = "Top battery use",
                    shape = shape,
                    subtitle = stats?.apps?.firstOrNull()?.let { "Top: ${it.label} (${Calc.fmtNumber(it.mah)} mAh)" } ?: "Needs Advanced Mode",
                    value = stats?.apps?.size?.toString(),
                    icon = Icons.Rounded.Apps,
                    onClick = { open("battery_use") }
                )
                1 -> GroupedActionTile(
                    title = "Overnight drain",
                    shape = shape,
                    subtitle = if (latestNight != null) "${Calc.fmtDurationCompact(latestNight.end - latestNight.start)} · ${Calc.fmtNumber(latestNight.deepSleepPct, 0)}% deep sleep"
                    else "Always on · sleep nights & manual test",
                    value = latestNight?.let { "−${Calc.fmtNumber(it.rate)}%/h" } ?: "—",
                    icon = Icons.Rounded.Bedtime,
                    sharedKey = "tile_overnight",
                    onClick = { open("overnight") }
                )
                else -> GroupedActionTile(
                    title = "Screen-on from 100%",
                    shape = shape,
                    subtitle = "Compare full discharges",
                    value = repo.discharges.count { it.startLevel >= 100 && it.complete }.toString(),
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = { open("screen_history") }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        GroupedContainer(1, modifier = Modifier.staggeredEnter(4)) { _, shape ->
            GroupedActionTile(
                title = "View discharge history",
                subtitle = if (repo.discharges.isEmpty()) "Unplug with Monitor on to save sessions"
                else Calc.plural(repo.discharges.size, "saved discharge"),
                icon = Icons.Rounded.History,
                shape = shape,
                onClick = { open("use_history") }
            )
        }
    }
}

@Composable
internal fun MetricMiniPills(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.clip(PillShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val active = idx == selected
            Box(
                Modifier
                    .clip(PillShape)
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LiveChargingHero(repo: AppRepo, onClick: (() -> Unit)? = null) {
    val s = repo.snapshot
    val prefs = repo.prefs
    val sem = batteryColors
    val session = repo.activeSession
    val fullNow = s.full
    val chargingNow = s.charging && !fullNow
    val pluggedIdle = s.plugged && !s.charging && !fullNow
    val isActiveGreen = chargingNow || fullNow
    val eta = if (chargingNow) Calc.chargeEtaMs(s, session, 100, recentSessions = repo.sessions) else null
    val target = prefs.chargeAlertLevel
    val targetEta = if (chargingNow && prefs.chargeAlert && (s.level ?: 0) < target) Calc.chargeEtaMs(s, session, target, recentSessions = repo.sessions) else null
    val lastCharge = repo.sessions.maxByOrNull { it.end }

    val containerColor = if (isActiveGreen) sem.healthyContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val ink = if (isActiveGreen) sem.onHealthyContainer else MaterialTheme.colorScheme.onSurface
    val subInk = if (isActiveGreen) sem.onHealthyContainer.copy(alpha = 0.84f) else MaterialTheme.colorScheme.onSurfaceVariant

    AppHero(
        container = containerColor,
        contentColor = ink,
        accentGlow = if (isActiveGreen) ink.copy(alpha = 0.08f) else Color.Transparent,
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (chargingNow) {
                PulseDot(sem.charging, active = true)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                when {
                    fullNow -> "FULL · ${s.plugLabel.uppercase()}"
                    chargingNow -> "CHARGING · ${s.plugLabel.uppercase()}"
                    pluggedIdle -> "CONNECTED · ${s.plugLabel.uppercase()}"
                    else -> "NOT CHARGING · ON BATTERY"
                },
                style = MaterialTheme.typography.labelMedium,
                color = subInk,
                letterSpacing = 1.0.sp,
                modifier = Modifier.weight(1f)
            )
            if (chargingNow) {
                s.powerW?.takeIf { it > 0.0 }?.let { w ->
                    Pill(Calc.chargingSpeedLabel(w), ink.copy(alpha = 0.14f), ink)
                }
            } else if (!s.plugged) {
                Pill("Unplugged", ink.copy(alpha = 0.10f), ink)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                RollingText(
                    text = when {
                        fullNow -> "Full"
                        chargingNow && s.powerW != null -> "${if (s.powerIsEstimated) "~" else ""}${Calc.fmtNumber(s.powerW!!)} W"
                        chargingNow -> "Charging"
                        pluggedIdle -> s.statusLabel
                        else -> "On battery"
                    },
                    style = if (isActiveGreen) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge.copy(fontFamily = displayFontFamily),
                    color = ink,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    when {
                        fullNow -> "Unplug when ready"
                        chargingNow && eta != null -> "Full in ${Calc.fmtDurationCompact(eta)} · ${Calc.fmtTime(s.ts + eta)}"
                        chargingNow -> "Calculating full-charge ETA…"
                        pluggedIdle -> "Connected to ${s.plugLabel} · not charging"
                        lastCharge != null -> "Last charge ${Calc.fmtRelativeDayTime(lastCharge.end)} · ${lastCharge.startLevel}%→${lastCharge.endLevel}%"
                        else -> "Plug in to track charging speed & ETA"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = subInk
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                RollingText(
                    "${s.level ?: "—"}%",
                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = displayFontFamily),
                    color = ink,
                    fontWeight = FontWeight.Bold
                )
                if (targetEta != null) {
                    Text("$target% in ${Calc.fmtDurationCompact(targetEta)}", style = MaterialTheme.typography.labelSmall, color = subInk)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (chargingNow) {
            LinearWavyProgressIndicator(
                progress = { ((s.level ?: 0) / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(12.dp),
                color = ink,
                trackColor = ink.copy(alpha = 0.18f),
                amplitude = { 0.85f },
                wavelength = 32.dp
            )
        } else {
            LinearProgressIndicator(
                progress = { ((if (fullNow) 100 else (s.level ?: 0)) / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(9.dp).clip(PillShape),
                color = if (isActiveGreen) ink else MaterialTheme.colorScheme.primary,
                trackColor = ink.copy(alpha = 0.14f),
                strokeCap = StrokeCap.Round
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!s.plugged) {
                HeroStatChip(if (s.powerIsEstimated) "Power out (~)" else "Power out", s.powerW?.let { "${if (s.powerIsEstimated) "~" else ""}${Calc.fmtNumber(it)} W" } ?: "—", ink, Modifier.weight(1f))
            } else {
                HeroStatChip("Current", s.currentMa?.let { "${Calc.fmtNumber(abs(it), 0)} mA" } ?: "—", ink, Modifier.weight(1f))
            }
            HeroStatChip("Voltage", s.voltageMv?.let { "${Calc.fmtNumber(it / 1000.0, 2)} V" } ?: "—", ink, Modifier.weight(1f))
            HeroStatChip("Temp", s.tempC?.let { Calc.fmtTempShort(it) } ?: "—", ink, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LiveDischargingHero(
    rec: DischargeRecord?,
    level: Int?,
    monitorOn: Boolean,
    totalMs: Long,
    screenOn: Long,
    offAwake: Long,
    deep: Long,
    drop: Int,
    drainRate: Double?,
    onClick: (() -> Unit)? = null
) {
    val sem = batteryColors
    val totalParts = (screenOn + offAwake + deep).coerceAtLeast(1L).toFloat()
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val ink = MaterialTheme.colorScheme.onSurface
    val subInk = MaterialTheme.colorScheme.onSurfaceVariant
    AppHero(
        container = container,
        contentColor = ink,
        accentGlow = Color.Transparent,
        ambientCookie = false,
        onClick = onClick
    ) {
        if (rec == null) {
            Text("ON BATTERY", style = MaterialTheme.typography.labelMedium, color = subInk, letterSpacing = 1.1.sp)
            Spacer(Modifier.height(4.dp))
            RollingText(level?.let { "$it%" } ?: "—", style = MaterialTheme.typography.displayMedium, color = ink)
            Text(
                if (monitorOn) "Unplug to start tracking screen-on & deep sleep."
                else "Turn on Monitor in Settings to track screen-on & deep sleep.",
                style = MaterialTheme.typography.bodySmall,
                color = subInk
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (rec.end > 0L) "LAST DISCHARGE" else "SCREEN ON SINCE UNPLUG",
                    style = MaterialTheme.typography.labelMedium,
                    color = subInk,
                    letterSpacing = 1.0.sp,
                    modifier = Modifier.weight(1f)
                )
                Pill(
                    "${drop}% used",
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                RollingText(
                    Calc.fmtDurationCompact(screenOn),
                    style = MaterialTheme.typography.displayMedium,
                    color = ink,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text("${((screenOn / totalParts) * 100).roundToInt()}%", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = displayFontFamily), color = ink, fontWeight = FontWeight.Bold)
                    Text("of ${Calc.fmtDurationCompact(totalMs)}", style = MaterialTheme.typography.labelSmall, color = subInk)
                }
            }
            Spacer(Modifier.height(12.dp))
            SplitBar(
                listOf(
                    (screenOn / totalParts) to sem.screenOn,
                    (offAwake / totalParts) to sem.caution,
                    (deep / totalParts) to sem.deepSleep
                ),
                height = 12.dp
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SplitLegend("Screen on", Calc.fmtDurationCompact(screenOn), sem.screenOn, Modifier.weight(1f))
                SplitLegend("Awake off", Calc.fmtDurationCompact(offAwake), sem.caution, Modifier.weight(1f))
                SplitLegend("Deep sleep", Calc.fmtDurationCompact(deep), sem.deepSleep, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroStatChip(label: String, value: String, ink: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(ink.copy(alpha = 0.09f)).padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.78f), maxLines = 1)
        Text(value, style = MaterialTheme.typography.labelLarge.tabular(), color = ink, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun SplitLegend(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
internal fun DischargeSessionCard(
    record: DischargeRecord,
    live: Boolean,
    currentLevel: Int?,
    repo: AppRepo,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    val sem = batteryColors
    val now = System.currentTimeMillis()
    val totalMs = record.liveTotalMs(now)
    val screenOnMs = repo.accurateScreenOnMs(record, now)
    val endLvl = if (live) (currentLevel ?: record.endLevel) else record.endLevel
    val drop = (record.startLevel - endLvl).coerceAtLeast(0)
    val sotPct = if (totalMs > 0L) ((screenOnMs * 100.0) / totalMs).roundToInt().coerceIn(0, 100) else 0
    val drainRate = if (totalMs > 60_000L && drop > 0) drop / (totalMs / 3_600_000.0) else null
    val shape = groupedItemShape(index, count)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

    Column(
        Modifier
            .fillMaxWidth()
            .expressivePressScale(interaction, 0.985f)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow)
            .then(
                if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), shape)
                else Modifier
            )
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple()) {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (live) "On battery · ${Calc.fmtDurationCompact(totalMs)}" else "Used for ${Calc.fmtDurationCompact(totalMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = if (live) sem.discharging else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (live) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (live) "Live now" else Calc.fmtRelativeDayTime(record.end.takeIf { it > 0L } ?: record.start),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(
                "${record.startLevel}% to $endLvl%",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily).tabular(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "−$drop%",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily).tabular(),
                fontWeight = FontWeight.Bold,
                color = sem.discharging
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Screen on: ${Calc.fmtDurationCompact(screenOnMs)} ($sotPct%)",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                when {
                    record.usedMah > 0 -> "−${Calc.fmtInt(record.usedMah)} mAh"
                    drainRate != null -> "${Calc.fmtNumber(drainRate)}%/h"
                    else -> "—"
                },
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(10.dp))
        SessionRangeBar(fromPct = record.startLevel, toPct = endLvl, color = sem.discharging)
    }
}

// ── Usage Sub-Screens ────────────────────────────────────────────────────────

@Composable
fun TopBatteryUseScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.uiVersion
    val context = LocalContext.current
    val stats = repo.advancedStats
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var rangeIdx by rememberSaveable { mutableIntStateOf(0) } // 0 = Current, 1 = 7d, 2 = 30d

    SubScreen(title = "Top Battery Use", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        ExpressiveSegmentedTabs(
            options = listOf("Current", "7 days", "30 days"),
            selectedIndex = rangeIdx,
            onSelect = { rangeIdx = it }
        )
        Spacer(Modifier.height(10.dp))
        if (rangeIdx > 0) {
            val windowMs = if (rangeIdx == 1) 7L * 86_400_000L else 30L * 86_400_000L
            val agg = remember(repo.appDrainSnapshots, rangeIdx) {
                AppDrainAnalyzer.aggregateSnapshots(repo.appDrainSnapshots, windowMs)
            }
            if (agg.isEmpty()) {
                AppCard {
                    Text("No ${if (rangeIdx == 1) "7-day" else "30-day"} history yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Refresh live stats in Advanced Mode over a few days to build multi-week app drain trends.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val maxMah = agg.maxOf { it.mah }.coerceAtLeast(0.01)
                val totalMah = agg.sumOf { it.mah }
                AppHero {
                    Text(if (rangeIdx == 1) "LAST 7 DAYS" else "LAST 30 DAYS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f), letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("${Calc.fmtNumber(totalMah)} mAh", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("Sum of daily latest snapshots in local SQLite DB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f))
                }
                SectionLabel("Top drainers")
                GroupedContainer(agg.size) { i, shape ->
                    val app = agg[i]
                    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (app.pkg.isNotBlank()) Text(app.pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("${Calc.fmtNumber(app.mah)} mAh", style = MaterialTheme.typography.labelLarge.tabular())
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (app.mah / maxMah).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(start = 24.dp).height(6.dp).clip(PillShape),
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
            }
            return@SubScreen
        }
        if (stats == null || stats.apps.isEmpty()) {
            AppCard {
                Text(if (stats == null) "No battery stats loaded yet" else "No app use since last 100%", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Grant one-time ADB or Shizuku permission, or import a batterystats file in Advanced Mode.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Open Advanced Mode", onClick = { open("advanced") }, modifier = Modifier.fillMaxWidth())
            return@SubScreen
        }
        AppHero {
            Text("SINCE LAST FULL CHARGE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f), letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(if (stats.totalMah > 0) "${Calc.fmtNumber(stats.totalMah)} mAh" else Calc.plural(stats.apps.size, "app"), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("${stats.source} · ${Calc.fmtDateTime(stats.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f))
        }
        Spacer(Modifier.height(10.dp))
        TonalButton(if (refreshing) "Reading stats…" else "Refresh live stats", enabled = !refreshing, modifier = Modifier.fillMaxWidth(), onClick = {
            refreshing = true
            scope.launch {
                val res = withContext(Dispatchers.IO) { AdbAccess.fetchCheckin() }
                refreshing = false
                res.onSuccess { repo.showNotice(repo.parseAdvanced(it, "Live via ADB")) }
                    .onFailure { repo.showNotice(it.message ?: AdbAccess.DEFAULT_DENIAL) }
            }
        })
        SectionLabel("Apps")
        val screenTimes = remember(repo.uiVersion, stats.timestamp) {
            val since = repo.discharges.filter { it.startLevel >= 100 }.maxByOrNull { it.start }?.start
                ?: repo.activeDischarge?.start
                ?: (System.currentTimeMillis() - 24L * 3_600_000L)
            UsageReader.screenTimeByPackage(context, since)
        }
        val enriched = remember(stats, screenTimes, repo.snapshot.capacityMah) {
            AppDrainAnalyzer.mergeAppEfficiency(stats, screenTimes, repo.snapshot.capacityMah)
        }
        val maxMah = enriched.maxOfOrNull { it.mah }?.coerceAtLeast(0.01) ?: 1.0
        val shown = enriched.take(30)
        GroupedContainer(shown.size) { i, shape ->
            val app = shown[i]
            Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val meta = buildList {
                            if (app.activePctPerHr != null) add("~${Calc.fmtNumber(app.activePctPerHr)}%/h active")
                            if (app.screenMs >= 60_000L) add(Calc.fmtDurationCompact(app.screenMs))
                            if (app.pkg.isNotBlank() && app.activePctPerHr == null) add(app.pkg)
                        }.joinToString(" · ")
                        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${Calc.fmtNumber(app.mah)} mAh", style = MaterialTheme.typography.labelLarge.tabular())
                        if (stats.totalMah > 0) Text("${Calc.fmtNumber(app.sharePct)}%", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (app.mah / maxMah).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp).height(6.dp).clip(PillShape),
                    strokeCap = StrokeCap.Round
                )
            }
        }
        if (stats.wakelocks.isNotEmpty()) {
            SectionLabel("Kept phone awake")
            val wl = stats.wakelocks.take(12)
            GroupedContainer(wl.size) { i, shape ->
                val w = wl[i]
                GroupedActionTile(w.name.substringAfterLast("/").take(42), shape, subtitle = "${w.label} · ${w.count}×", value = Calc.fmtDurationCompact(w.ms), showChevron = false)
            }
        }
    }
}

@Composable
fun BatteryUseHistoryScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val list = listOfNotNull(repo.activeDischarge?.takeIf { it.end == 0L && it.start > 0 && repo.discharges.none { d -> d.start == it.start } }) +
        repo.discharges.sortedByDescending { it.start }
    SubScreen(title = "Discharge History", subtitle = "${list.size} saved", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (list.isEmpty()) {
            AppCard {
                Text("No discharges yet", style = MaterialTheme.typography.titleMedium)
                Text("Unplug with Monitor on to start recording discharges.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.forEachIndexed { i, rec ->
                    DischargeSessionCard(
                        record = rec,
                        live = rec.end == 0L,
                        currentLevel = repo.snapshot.level,
                        repo = repo,
                        index = i,
                        count = list.size,
                        onClick = { open("discharge:${rec.start}") }
                    )
                }
            }
        }
    }
}

@Composable
fun DischargeDetailScreen(repo: AppRepo, startKey: Long, onBack: () -> Unit, open: (String) -> Unit) {
    val rec = (repo.discharges + listOfNotNull(repo.activeDischarge, repo.lastDischarge)).firstOrNull { it.start == startKey }
    val isActive = rec != null && rec.end == 0L
    val points: JSONArray = remember(startKey, repo.uiVersion) {
        if (repo.lastDischarge?.start == startKey) repo.lastDischargePoints()
        else if (repo.activeDischarge?.start == startKey) repo.dischargePoints()
        else JSONArray()
    }
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    SubScreen(
        title = "Discharge Detail",
        onBack = onBack,
        actions = {
            if (rec != null && !isActive) {
                Box(Modifier.padding(end = 8.dp)) {
                    TonalIconButton(Icons.Rounded.DeleteOutline, "Delete discharge", onClick = { confirmDelete = true })
                }
            }
        }
    ) {
        Spacer(Modifier.height(6.dp))
        if (rec == null) {
            AppCard { Text("That discharge is no longer saved.", style = MaterialTheme.typography.bodyMedium) }
            return@SubScreen
        }
        val now = System.currentTimeMillis()
        val totalMs = rec.liveTotalMs(now)
        val screenOn = repo.accurateScreenOnMs(rec, now)
        val deep = rec.liveDeepSleepMs(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())
        val endLevel = if (isActive) (repo.snapshot.level ?: rec.endLevel) else rec.endLevel
        val drop = max(0, rec.startLevel - endLevel)
        val split = repo.drainSplit(rec, now, repo.snapshot.level)

        AppHero(
            sharedKey = "discharge:${rec.start}",
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            accentGlow = Color.Transparent,
            ambientCookie = false
        ) {
            Text(if (isActive) "LIVE DISCHARGE" else "SAVED DISCHARGE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text("${rec.startLevel}% → $endLevel%", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
            Text("${Calc.fmtDateTime(rec.start)} · ${Calc.fmtDurationCompact(totalMs)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (points.length() >= 2) {
            Spacer(Modifier.height(10.dp))
            AppCard {
                val pts = (0 until points.length()).mapNotNull { i ->
                    val a = points.optJSONArray(i) ?: return@mapNotNull null
                    a.optLong(0).toFloat() to a.optInt(1).toFloat()
                }
                LineChart(pts, color = batteryColors.discharging, height = 148.dp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("Screen on", Calc.fmtDurationCompact(screenOn), "$drop% total used", Modifier.weight(1f))
            MetricCard("Deep sleep", Calc.fmtDurationCompact(deep), split.overallPctPerHr?.let { "${Calc.fmtNumber(it)}%/h combined" } ?: "—", Modifier.weight(1f))
        }
        if (split.screenOnPctPerHr != null || split.screenOffPctPerHr != null) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Active drain", split.screenOnPctPerHr?.let { Calc.fmtNumber(it) } ?: "—", "Screen on · ${Calc.fmtNumber(split.screenOnDropPct, 0)}%", Modifier.weight(1f), unit = if (split.screenOnPctPerHr != null) "%/h" else null)
                MetricCard("Idle drain", split.screenOffPctPerHr?.let { Calc.fmtNumber(it) } ?: "—", "Screen off · ${Calc.fmtNumber(split.screenOffDropPct, 0)}%", Modifier.weight(1f), unit = if (split.screenOffPctPerHr != null) "%/h" else null)
            }
        }
        val apps = rec.apps.filter { it.mah > 0 }
        if (apps.isNotEmpty()) {
            SectionLabel("Battery use apps")
            GroupedContainer(apps.size) { i, shape ->
                val a = apps[i]
                GroupedActionTile(a.label, shape, subtitle = a.pkg, value = "${Calc.fmtNumber(a.mah)} mAh", showChevron = false)
            }
        }
        val screenApps = rec.screenApps.filter { it.screenMs > 0 }.ifEmpty { if (repo.lastDischarge?.start == rec.start || isActive) repo.usageScreenAppsNow() else emptyList() }
        if (screenApps.isNotEmpty()) {
            SectionLabel("On screen")
            val shown = screenApps.take(12)
            GroupedContainer(shown.size) { i, shape ->
                val a = shown[i]
                GroupedActionTile(a.label, shape, subtitle = a.pkg, value = UsageReader.formatScreenTime(a.screenMs), showChevron = false)
            }
        } else if (!UsageReader.hasAccess(context)) {
            Spacer(Modifier.height(10.dp))
            TonalButton("Allow Usage Access for per-app screen time", onClick = { openUsageAccess(context) }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (confirmDelete && rec != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Delete discharge?") },
            text = { Text("Removes ${rec.startLevel}% → ${rec.endLevel}% from your history.") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = repo.deleteDischarge(rec.start)
                    confirmDelete = false
                    if (deleted) {
                        repo.showNotice("Discharge deleted")
                        onBack()
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ScreenOnHistoryScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val full = repo.discharges.filter { it.startLevel >= 100 && it.end > 0 }.sortedByDescending { it.start }.take(5)
    SubScreen(title = "Screen-On From 100%", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (full.isEmpty()) {
            AppCard {
                Text("No full-charge discharges yet", style = MaterialTheme.typography.titleMedium)
                Text("Unplug at 100% with Monitor on to compare clean screen-on totals.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            AppHero {
                Text("AVERAGE SCREEN ON", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f), letterSpacing = 1.2.sp)
                Text(Calc.fmtDurationCompact(full.map { it.screenOnMs }.average().toLong()), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Across ${full.size} full discharge${if (full.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
            }
            Spacer(Modifier.height(12.dp))
            GroupedContainer(full.size) { i, shape ->
                val rec = full[i]
                GroupedActionTile(
                    title = Calc.fmtDateTime(rec.start),
                    subtitle = "${rec.startLevel}% → ${rec.endLevel}% · ${Calc.fmtDurationCompact(rec.liveTotalMs(System.currentTimeMillis()))}",
                    value = Calc.fmtDurationCompact(rec.screenOnMs),
                    shape = shape,
                    onClick = { open("discharge:${rec.start}") }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CapacityTestScreen(repo: AppRepo, onBack: () -> Unit) {
    val s = repo.snapshot
    val run = repo.capRun
    val results = repo.capResults.sortedByDescending { it.t }
    SubScreen(title = "Capacity Test", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (run != null) {
            val drop = run.startLevel - (s.level ?: run.latestLevel)
            val delivered = s.counterMah?.let { if (run.startMah > 0) max(0, run.startMah - it) else null } ?: run.usedMah
            val capSoFar = if (drop >= 10 && delivered > 0) (delivered * 100.0 / drop).roundToInt() else null
            AppHero {
                Text("RUNNING · ${drop}% OF 50%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f), letterSpacing = 1.2.sp)
                Text("${s.level ?: run.latestLevel}%", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(8.dp))
                LinearWavyProgressIndicator(progress = { (drop / 50f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))
            }
            Spacer(Modifier.height(10.dp))
            GroupedContainer(3) { i, shape ->
                when (i) {
                    0 -> GroupedActionTile("Delivered", shape, value = if (delivered > 0) "${Calc.fmtInt(delivered)} mAh" else "—", showChevron = false)
                    1 -> GroupedActionTile("Capacity so far", shape, value = capSoFar?.let { "${Calc.fmtInt(it)} mAh" } ?: "At 10% drop", showChevron = false)
                    else -> GroupedActionTile("Elapsed", shape, value = Calc.fmtDurationCompact(System.currentTimeMillis() - run.start), showChevron = false)
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { repo.stopCapTest() }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = PillShape) {
                Text("Stop and discard", color = MaterialTheme.colorScheme.error)
            }
        } else {
            val canStart = !s.plugged && s.level == 100 && s.counterMah != null
            AppCard {
                Text("Requirements", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                CheckLine("At 100% and unplugged", !s.plugged && s.level == 100)
                CheckLine("Battery Monitor active", repo.prefs.monitor)
                CheckLine("Charge counter available", s.counterMah != null)
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Start discharge test", enabled = canStart, modifier = Modifier.fillMaxWidth(), onClick = {
                    val err = repo.startCapTest()
                    repo.showNotice(err ?: "Discharge test started")
                })
            }
        }
        if (results.isNotEmpty()) {
            SectionLabel("Saved Results")
            GroupedContainer(results.size) { i, shape ->
                val r = results[i]
                GroupedActionTile("${Calc.fmtInt(r.capacityMah)} mAh", shape, subtitle = "${Calc.fmtDateTime(r.t)} · ${r.startLevel}% → ${r.endLevel}%", value = "${Calc.fmtNumber(r.hours)}h", showChevron = false)
            }
        }
    }
}

@Composable
private fun CheckLine(text: String, ok: Boolean) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = if (ok) batteryColors.healthy else MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun LifeTestScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = repo.prefs
    val s = repo.snapshot
    val running = prefs.lifeStart > 0
    val results = repo.lifeResults.sortedByDescending { it.t }
    val canWrite = remember(repo.uiVersion) { Settings.System.canWrite(context) }

    DisposableEffect(running) {
        val window = (context as? android.app.Activity)?.window
        if (running && window != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { if (running && window != null) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    SubScreen(title = "Battery Life Test", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (running) {
            val elapsedMs = (System.currentTimeMillis() - prefs.lifeStart).coerceAtLeast(0L)
            val elapsedMin = elapsedMs / 60_000.0
            val used = s.level?.let { max(0, prefs.lifeLevel - it) } ?: 0
            val rate = if (elapsedMin >= 1.0 && used > 0) used / (elapsedMin / 60.0) else null
            val projected = if (rate != null && rate > 0) (100.0 / rate * 3_600_000L).toLong() else null
            val pulse by rememberInfiniteTransition(label = "life").animateFloat(0.75f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "p")
            AppHero {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f * pulse)), contentAlignment = Alignment.Center) {
                        PulseDot(MaterialTheme.colorScheme.onPrimaryContainer, active = true, size = 10.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(Calc.fmtDurationCompact(elapsedMs), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Screen kept on · min 15m & 1% used", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Used", "$used%", "${prefs.lifeLevel}% → ${s.level ?: "—"}%", Modifier.weight(1f))
                MetricCard("Projected", projected?.let { Calc.fmtDurationCompact(it) } ?: "—", rate?.let { "${Calc.fmtNumber(it)}%/h" } ?: "Calculating…", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Stop & save", onClick = { repo.stopLifeTest() }, modifier = Modifier.fillMaxWidth())
        } else {
            AppCard {
                Text("Standardised drain test", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Keeps screen on at ~50% brightness. Minimum 15 min & 1% used.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Start life test", enabled = !s.plugged && s.level != null, modifier = Modifier.fillMaxWidth(), onClick = {
                    val err = repo.startLifeTest()
                    repo.showNotice(err ?: "Life test started")
                })
                if (!canWrite) {
                    Spacer(Modifier.height(6.dp))
                    SmallTextButton("Allow brightness lock (optional)", onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                }
            }
        }
        if (results.isNotEmpty()) {
            SectionLabel("Saved Results")
            GroupedContainer(results.take(20).size) { i, shape ->
                val r = results[i]
                GroupedActionTile("${Calc.fmtNumber(r.ratePerHour)}%/h", shape, subtitle = "${Calc.fmtDateTime(r.t)} · ${Calc.fmtNumber(r.minutes, 0)}m · ${r.usedPct}%", value = Calc.fmtDurationCompact(r.projectedMs), showChevron = false)
            }
        }
    }
}
