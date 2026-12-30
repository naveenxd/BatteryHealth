package `in`.xd.batteryHealth

import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun HealthScreen(
    repo: AppRepo,
    open: (String) -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    repo.uiVersion
    repo.prefsVersion
    val s = repo.snapshot
    val h = repo.health
    val prefs = repo.prefs
    val sem = batteryColors
    val care = repo.care
    val heat = Calc.heatInfo(s.tempC, repo.thermalStatus)
    val wear = repo.wear
    val avgLifeHrs = remember(repo.sessions) { Calc.avgBatteryLifeHours(repo.sessions) }
    val fullChargeMs = remember(repo.sessions) { Calc.typicalFullChargeMs(repo.sessions) }

    val readings = remember(repo.readings) { repo.readings.sortedBy { it.ts } }
    val showHistoryRow = readings.size < 2

    val heroCard: @Composable (Modifier) -> Unit = { mod ->
        // Style 4 Liquid Meniscus Hero (calm flat Health % on battery; live dual-wave + bubbles when charging)
        val isChargingLive = s.charging && !s.full
        val heroBg = if (isChargingLive) sem.healthyContainer else MaterialTheme.colorScheme.primaryContainer
        val heroInk = if (isChargingLive) sem.onHealthyContainer else MaterialTheme.colorScheme.onPrimaryContainer
        val chargeEtaMs = if (isChargingLive) Calc.chargeEtaMs(s, repo.activeSession, 100, recentSessions = repo.sessions) else null

        AppHero(
            modifier = mod.staggeredEnter(0),
            container = heroBg,
            contentColor = heroInk,
            accentGlow = heroInk.copy(alpha = 0.08f),
            sharedKey = "hero_health",
            onClick = { open("how") }
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BatteryHealthCell(
                    healthPct = h.healthPct?.toFloat(),
                    liveLevelPct = s.level,
                    charging = isChargingLive,
                    accentColor = heroInk,
                    containerColor = heroBg,
                    waveHighlightColor = if (isChargingLive) sem.charging else heroInk
                )

                Spacer(Modifier.width(18.dp))

                Column(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (isChargingLive) {
                            val wLabel = s.powerW?.takeIf { it > 0.05 }?.let { " · ${if (s.powerIsEstimated) "~" else ""}${Calc.fmtNumber(it, if (it >= 10) 0 else 1)} W" } ?: ""
                            Pill(
                                text = "Charging$wLabel",
                                container = heroInk.copy(alpha = 0.14f),
                                content = heroInk,
                                icon = Icons.Rounded.Bolt
                            )
                        } else if (h.healthPct != null) {
                            val badge = Calc.healthBadge(h)
                            val badgeIcon = when (badge) {
                                "Preliminary", "Mixed" -> Icons.Rounded.Info
                                "Degraded" -> Icons.Rounded.WarningAmber
                                else -> Icons.Rounded.CheckCircle
                            }
                            Pill(
                                text = badge,
                                container = heroInk.copy(alpha = 0.14f),
                                content = heroInk,
                                icon = badgeIcon
                            )
                        } else {
                            Pill(
                                text = if (h.tooLow) "Below 50%" else "Calibrating",
                                container = heroInk.copy(alpha = 0.14f),
                                content = heroInk
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (h.healthPct != null) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            RollingDigits(
                                text = h.healthPct.roundToInt().toString(),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFamily = displayFontFamily,
                                    fontSize = 58.sp,
                                    lineHeight = 58.sp,
                                    letterSpacing = (-2.2).sp
                                ),
                                color = heroInk,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "%",
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = displayFontFamily),
                                color = heroInk.copy(alpha = 0.78f),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 7.dp, start = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        val capText = h.capacityInt?.let { Calc.fmtInt(it) }
                        val origText = h.originalMah?.let { Calc.fmtInt(it.roundToInt()) }
                        Text(
                            when {
                                capText != null && origText != null -> "$capText / $origText mAh"
                                capText != null -> "$capText mAh estimated"
                                else -> h.confidence.ifBlank { "Battery health" }
                            },
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            fontWeight = FontWeight.SemiBold,
                            color = heroInk.copy(alpha = 0.94f),
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                isChargingLive && chargeEtaMs != null -> "Charging live at ${s.level ?: "—"}% · Full in ${Calc.fmtDurationCompact(chargeEtaMs)}"
                                isChargingLive -> "Charging live at ${s.level ?: "—"}% · ${s.plugLabel}"
                                else -> "80% threshold marked · Now ${s.level ?: "—"}%"
                            },
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = heroInk.copy(alpha = 0.80f),
                            maxLines = 2
                        )
                    } else {
                        Text(
                            if (h.tooLow) "Charge\nto 100%" else "Not measured\nyet",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFamily = displayFontFamily,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 34.sp
                            ),
                            color = heroInk
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                isChargingLive -> "Charging live at ${s.level ?: "—"}% · hit 100% once to measure"
                                s.counterMah == null -> "Keep Monitor on and log a charge."
                                h.tooLow -> "Now ${s.level}%. Reach 50% for estimate or 100% for exact."
                                else -> "Charge by 20%+ or hit 100% once."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = heroInk.copy(alpha = 0.82f),
                            maxLines = 3
                        )
                    }
                }
            }

            // Compact inline footer inside hero with live telemetry / method summary
            val footerLeft = when {
                isChargingLive -> listOfNotNull(
                    s.currentMa?.let { "${Calc.fmtNumber(abs(it), 0)} mA" },
                    s.tempC?.let { Calc.fmtTempShort(it) }
                ).joinToString(" · ").ifBlank { s.plugLabel }
                h.healthPct != null && prefs.settingsPct > 0 -> {
                    val diff = h.healthPct - prefs.settingsPct
                    if (abs(diff) <= 0.5) "Matches Settings (${prefs.settingsPct}%)"
                    else "Settings ${prefs.settingsPct}% (${if (diff > 0) "+" else "−"}${Calc.fmtNumber(abs(diff))})"
                }
                h.healthPct != null && !h.direct && prefs.chargeLimit in 1..99 ->
                    "Limit ${prefs.chargeLimit}% · hit 100% once"
                h.healthPct != null && h.methods.isNotEmpty() -> {
                    val count = h.methods.count { it.included }
                    if (!Calc.hasDirectHealthMethod(h) && count == 1) {
                        "Low confidence · charge to 100% once"
                    } else {
                        "$count ${if (count == 1) "method" else "methods"} counted"
                    }
                }
                else -> "Tap to inspect methods"
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(heroInk.copy(alpha = 0.14f)))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    footerLeft,
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = heroInk.copy(alpha = 0.90f),
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    Calc.fmtTime(s.ts),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = heroInk.copy(alpha = 0.74f)
                )
            }
        }
    }

    val calibrationTip: @Composable () -> Unit = {
        // Dismissible calibration guide when no 100% full-charge reading exists yet
        if (repo.readings.isEmpty() && !prefs.calibrationTipDismissed) {
            Spacer(Modifier.height(10.dp))
            AppCard(
                modifier = Modifier.staggeredEnter(1),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                padding = PaddingValues(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(top = 2.dp).size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Charge to 100% once",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Partial charges can swing high or low on some phones. One cool charge to 100% anchors a direct reading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.84f)
                        )
                    }
                    IconButton(
                        onClick = {
                            prefs.calibrationTipDismissed = true
                            repo.notifyPrefs()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss tip",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    val fullLastsCard: @Composable (Modifier) -> Unit = { mod ->
        val hrs = (avgLifeHrs ?: 0.0).roundToInt().coerceAtLeast(1)
        val label = if (hrs >= 48) "${hrs / 24}d ${hrs % 24}h" else "${hrs}h"
        MetricCard(
            label = "Full lasts",
            iconVec = Icons.Rounded.Schedule,
            value = "~$label",
            sub = "Avg from recent gaps",
            accentColor = sem.discharging,
            modifier = mod,
            onClick = { open("tab_discharging") }
        )
    }

    val fullChargeCard: @Composable (Modifier) -> Unit = { mod ->
        MetricCard(
            label = "Full charge",
            iconVec = Icons.Rounded.Bolt,
            value = "~${Calc.fmtDurationCompact(fullChargeMs ?: 0L)}",
            sub = "0→100% avg pace",
            accentColor = sem.charging,
            modifier = mod,
            onClick = { open("charge_history") }
        )
    }

    val careCard: @Composable (Modifier) -> Unit = { mod ->
        val careAccent = when {
            care.score == null -> MaterialTheme.colorScheme.primary
            care.score >= 80 -> sem.healthy
            care.score >= 60 -> sem.caution
            else -> sem.critical
        }
        MetricCard(
            label = "Care score",
            iconVec = Icons.Rounded.Favorite,
            value = care.score?.toString() ?: "—",
            unit = if (care.score != null) "/100" else null,
            sub = if (care.score != null) care.label else "Need ${Calc.plural(3 - care.sessionsCount, "more charge", "more charges")}",
            accentColor = careAccent,
            sharedKey = "tile_care",
            modifier = mod,
            onClick = { open("care") }
        )
    }

    val tempCard: @Composable (Modifier) -> Unit = { mod ->
        val tempHot = (s.tempC ?: 0.0) >= 40.0
        val tempAccent = when {
            (s.tempC ?: 0.0) >= 43.0 -> sem.critical
            tempHot -> sem.caution
            else -> sem.tempCurve
        }
        MetricCard(
            label = "Temperature",
            iconVec = Icons.Rounded.Thermostat,
            value = s.tempC?.let { Calc.fmtTempValue(it) } ?: "—",
            unit = if (s.tempC != null) Calc.tempUnit() else null,
            sub = if (s.tempC != null) heat.first + (repo.cpuTemp?.let { " · CPU ${Calc.fmtTempShort(it, 0)}" } ?: "") else "Unavailable",
            accentColor = tempAccent,
            containerColor = if ((s.tempC ?: 0.0) >= 43.0) sem.criticalContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerLow,
            sharedKey = "tile_temp",
            modifier = mod,
            onClick = { open("temperature") }
        )
    }

    val trendCard: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { mod, chartHeight ->
        AppCard(
            modifier = mod.staggeredEnter(2),
            sharedKey = "tile_history",
            onClick = { open("history") },
            padding = PaddingValues(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Health trend", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                val diff = readings.last().mah - readings.first().mah
                Pill(
                    "${if (diff >= 0) "+" else "−"}${Calc.fmtInt(abs(diff))} mAh",
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(Modifier.height(6.dp))
            LineChart(
                points = readings.map { it.ts.toFloat() to it.mah.toFloat() },
                color = MaterialTheme.colorScheme.primary,
                height = chartHeight
            )
        }
    }

    val detailsCard: @Composable (Modifier, Boolean) -> Unit = { mod, cardStyle ->
        val detailCount = if (showHistoryRow) 3 else 2
        val tileBg = if (cardStyle) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow
        val tiles: @Composable () -> Unit = {
            GroupedContainer(detailCount, modifier = Modifier.staggeredEnter(3)) { idx, shape ->
                when {
                    idx == 0 -> GroupedActionTile(
                        title = "Wear estimate",
                        subtitle = when {
                            wear.cycleBased -> "${Calc.fmtNumber(wear.lostPer100 ?: 0.0, 2)}% lost per 100 cycles"
                            wear.available -> "${Calc.fmtNumber(wear.lostPerMonth ?: 0.0, 2)}% lost per month"
                            else -> "Needs 20 cycles or 2 weeks of readings"
                        },
                        value = when {
                            wear.cycleBased && wear.cyclesTo80 != null -> "~${wear.cyclesTo80.roundToInt()} cyc"
                            wear.available && wear.monthsTo80 != null -> "~${wear.monthsTo80.roundToInt()} mo"
                            else -> null
                        },
                        icon = Icons.AutoMirrored.Rounded.TrendingDown,
                        shape = shape,
                        containerColor = tileBg,
                        sharedKey = "tile_wear",
                        onClick = { open("wear") }
                    )
                    showHistoryRow && idx == 1 -> GroupedActionTile(
                        title = "Health history",
                        subtitle = Calc.plural(repo.readings.size, "saved full-charge reading"),
                        value = repo.readings.lastOrNull()?.let { "${Calc.fmtInt(it.mah)} mAh" },
                        icon = Icons.Rounded.AutoGraph,
                        shape = shape,
                        containerColor = tileBg,
                        sharedKey = "tile_history",
                        onClick = { open("history") }
                    )
                    else -> GroupedActionTile(
                        title = "How it's measured",
                        subtitle = if (h.methods.isNotEmpty()) "${h.methods.count { it.included }} of ${Calc.plural(h.methods.size, "method")} weighted" else "Charge counter & battery chip",
                        icon = Icons.Rounded.Shield,
                        shape = shape,
                        containerColor = tileBg,
                        onClick = { open("how") }
                    )
                }
            }
        }
        if (cardStyle) {
            AppCard(
                modifier = mod.staggeredEnter(3),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                padding = PaddingValues(16.dp)
            ) {
                Text("Details", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(10.dp))
                tiles()
            }
        } else {
            Column(mod) {
                SectionLabel("Details")
                tiles()
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoColumn = maxWidth >= 840.dp
        if (twoColumn) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = Spacing.md)
                    .padding(bottom = Spacing.md)
                    .navigationBarsPadding()
            ) {
                PageHeader(
                    title = "Battery Health",
                    kicker = when {
                        s.full -> "Full · ${s.level ?: 100}%"
                        s.charging -> "Charging · ${s.level ?: 0}%"
                        else -> "Live · ${s.level ?: 0}% ${s.statusLabel}"
                    },
                    liveDot = s.charging || prefs.monitor,
                    liveColor = if (s.charging) sem.charging else sem.healthy,
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TonalIconButton(
                                Icons.Rounded.Share,
                                "Share battery health",
                                onClick = { open("share") },
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            if (!LocalHasNavRail.current) {
                                TonalIconButton(Icons.Rounded.Settings, "Settings", onClick = { open("settings") })
                            }
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                // Top Bento row: Hero balanced against a tight equal-height metric grid (zero dead void!)
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    heroCard(Modifier.weight(1.15f).fillMaxHeight())
                    Column(
                        Modifier.weight(1f).fillMaxHeight().staggeredEnter(1),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            avgLifeHrs != null && fullChargeMs != null -> {
                                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    fullLastsCard(Modifier.weight(1f).fillMaxHeight())
                                    fullChargeCard(Modifier.weight(1f).fillMaxHeight())
                                }
                                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    careCard(Modifier.weight(1f).fillMaxHeight())
                                    tempCard(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                            avgLifeHrs != null -> {
                                fullLastsCard(Modifier.fillMaxWidth().weight(1f))
                                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    careCard(Modifier.weight(1f).fillMaxHeight())
                                    tempCard(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                            fullChargeMs != null -> {
                                fullChargeCard(Modifier.fillMaxWidth().weight(1f))
                                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    careCard(Modifier.weight(1f).fillMaxHeight())
                                    tempCard(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                            else -> {
                                careCard(Modifier.fillMaxWidth().weight(1f))
                                tempCard(Modifier.fillMaxWidth().weight(1f))
                            }
                        }
                    }
                }
                calibrationTip()
                Spacer(Modifier.height(12.dp))
                // Bottom Bento row: exact same 1.15 : 1 column split + matching card header & bottom edge
                if (readings.size >= 2) {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        trendCard(Modifier.weight(1.15f).fillMaxHeight(), 128.dp)
                        detailsCard(Modifier.weight(1f).fillMaxHeight(), true)
                    }
                } else {
                    detailsCard(Modifier.fillMaxWidth(), false)
                }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = Spacing.md)
                    .padding(bottom = Spacing.bottomBarClearance)
                    .navigationBarsPadding()
            ) {
                PageHeader(
                    title = "Battery Health",
                    kicker = when {
                        s.full -> "Full · ${s.level ?: 100}%"
                        s.charging -> "Charging · ${s.level ?: 0}%"
                        else -> "Live · ${s.level ?: 0}% ${s.statusLabel}"
                    },
                    liveDot = s.charging || prefs.monitor,
                    liveColor = if (s.charging) sem.charging else sem.healthy,
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TonalIconButton(
                                Icons.Rounded.Share,
                                "Share battery health",
                                onClick = { open("share") },
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            if (!LocalHasNavRail.current) {
                                TonalIconButton(Icons.Rounded.Settings, "Settings", onClick = { open("settings") })
                            }
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                heroCard(Modifier.fillMaxWidth())
                calibrationTip()
                if (avgLifeHrs != null || fullChargeMs != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).staggeredEnter(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (avgLifeHrs != null) fullLastsCard(Modifier.weight(1f).fillMaxHeight())
                        if (fullChargeMs != null) fullChargeCard(Modifier.weight(1f).fillMaxHeight())
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).staggeredEnter(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    careCard(Modifier.weight(1f).fillMaxHeight())
                    tempCard(Modifier.weight(1f).fillMaxHeight())
                }
                if (readings.size >= 2) {
                    Spacer(Modifier.height(12.dp))
                    trendCard(Modifier.fillMaxWidth(), 88.dp)
                }
                detailsCard(Modifier.fillMaxWidth(), false)
            }
        }
    }
}

@Composable
fun HowMeasuredScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val h = repo.health
    val s = repo.snapshot
    val sem = batteryColors
    val isChargingLive = s.charging && !s.full
    val heroBg = if (isChargingLive) sem.healthyContainer else MaterialTheme.colorScheme.primaryContainer
    val heroInk = if (isChargingLive) sem.onHealthyContainer else MaterialTheme.colorScheme.onPrimaryContainer
    SubScreen(title = "How It's Measured", subtitle = "Weighted multi-source model", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero(
            container = heroBg,
            contentColor = heroInk,
            accentGlow = heroInk.copy(alpha = 0.08f),
            sharedKey = "hero_health"
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BatteryHealthCell(
                    healthPct = h.healthPct?.toFloat(),
                    liveLevelPct = s.level,
                    charging = isChargingLive,
                    accentColor = heroInk,
                    containerColor = heroBg,
                    waveHighlightColor = if (isChargingLive) sem.charging else heroInk
                )
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    if (h.healthPct != null) {
                        val badge = Calc.healthBadge(h)
                        val badgeIcon = when (badge) {
                            "Preliminary", "Mixed" -> Icons.Rounded.Info
                            "Degraded" -> Icons.Rounded.WarningAmber
                            else -> Icons.Rounded.CheckCircle
                        }
                        Pill(
                            text = badge,
                            container = heroInk.copy(alpha = 0.14f),
                            content = heroInk,
                            icon = badgeIcon
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            RollingDigits(
                                text = h.healthPct.roundToInt().toString(),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFamily = displayFontFamily,
                                    fontSize = 54.sp,
                                    lineHeight = 54.sp,
                                    letterSpacing = (-2.0).sp
                                ),
                                color = heroInk,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "%",
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = displayFontFamily),
                                color = heroInk.copy(alpha = 0.78f),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 6.dp, start = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        val capText = h.capacityInt?.let { Calc.fmtInt(it) }
                        val origText = h.originalMah?.let { Calc.fmtInt(it.roundToInt()) }
                        Text(
                            when {
                                capText != null && origText != null -> "$capText / $origText mAh"
                                capText != null -> "$capText mAh estimated"
                                else -> "Battery health"
                            },
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            fontWeight = FontWeight.SemiBold,
                            color = heroInk.copy(alpha = 0.94f),
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            h.confidence.ifBlank { "From charge counter" },
                            style = MaterialTheme.typography.bodySmall,
                            color = heroInk.copy(alpha = 0.80f),
                            maxLines = 2
                        )
                    } else {
                        Pill(
                            text = if (h.tooLow) "Below 50%" else "Calibrating",
                            container = heroInk.copy(alpha = 0.14f),
                            content = heroInk
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Not measured",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = displayFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = heroInk
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Charge to 100% once to measure capacity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = heroInk.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }

        SectionLabel("Methods")
        if (h.methods.isEmpty()) {
            AppCard {
                Text(
                    "At 100%, health = charge counter ÷ original capacity. Between 50–99% it is scaled and marked as an estimate. Log full charges to unlock weighted multi-method scoring.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            GroupedContainer(h.methods.size) { i, shape ->
                val m = h.methods[i]
                val ratio = (m.capacityMah / (h.originalMah ?: m.capacityMah)).toFloat().coerceIn(0f, 1.05f)
                val animRatio by animateFloatAsState(ratio.coerceIn(0f, 1f), ExpressiveMotion.spatialDefault(), label = "method-$i")
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(
                                if (m.included) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "×${m.weight.toInt()}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = if (m.included) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(m.note, style = MaterialTheme.typography.bodySmall, color = if (m.included) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                        }
                        Text("${Calc.fmtInt(m.capacityMah.roundToInt())} mAh", style = MaterialTheme.typography.labelLarge.tabular(), color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { animRatio },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(PillShape),
                        color = if (m.included) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
            if (h.excludedCount > 0) {
                HelpCard("${h.excludedCount} outlier${if (h.excludedCount == 1) " was" else "s were"} >6% from the best direct reading and excluded.")
            }
        }

        SectionLabel("Explore")
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile("Saved Full-Charge Readings", shape, subtitle = "${repo.readings.size} saved at 100%", icon = Icons.Rounded.Download, onClick = { open("readings") })
                1 -> GroupedActionTile("Health History", shape, subtitle = "Capacity curve over time", icon = Icons.Rounded.AutoGraph, onClick = { open("history") })
                else -> GroupedActionTile("Accuracy & Tips", shape, subtitle = "Best practices for clean readings", icon = Icons.Rounded.Info, onClick = { open("methodology") })
            }
        }
    }
}

@Composable
fun HealthHistoryScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val readings = repo.readings.sortedBy { it.ts }
    val orig = repo.health.originalMah ?: repo.snapshot.capacityMah?.toDouble()
    SubScreen(title = "Health History", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (readings.isEmpty()) {
            AppCard {
                Text("No full-charge readings yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Charge to 100% with Monitor on to start tracking capacity.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            AppCard(sharedKey = "tile_history", color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Text("FULL-CHARGE CAPACITY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                Spacer(Modifier.height(4.dp))
                Text("${Calc.fmtInt(readings.last().mah)} mAh", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                LineChart(points = readings.map { it.ts.toFloat() to it.mah.toFloat() }, color = MaterialTheme.colorScheme.primary, height = 160.dp)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Calc.fmtShortDate(readings.first().ts), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (readings.size > 1) {
                        val diff = readings.last().mah - readings.first().mah
                        Text("${if (diff >= 0) "+" else "−"}${Calc.fmtInt(abs(diff))} mAh change", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(Calc.fmtShortDate(readings.last().ts), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Average", Calc.fmtInt(readings.map { it.mah }.average().roundToInt()), "mAh across ${readings.size}", Modifier.weight(1f))
                MetricCard("Latest health", orig?.let { "${(readings.last().mah * 100.0 / it).roundToInt()}%" } ?: "—", orig?.let { "of ${Calc.fmtInt(it.roundToInt())} mAh" } ?: "Rated unknown", Modifier.weight(1f))
            }
            SectionLabel("Readings")
            GroupedContainer(readings.size) { i, shape ->
                val r = readings[readings.lastIndex - i]
                GroupedActionTile(
                    title = "${Calc.fmtInt(r.mah)} mAh",
                    subtitle = Calc.fmtDateTime(r.ts),
                    value = orig?.takeIf { it > 0 }?.let { "${Calc.fmtNumber(r.mah * 100.0 / it)}%" },
                    shape = shape,
                    showChevron = false
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Manage saved readings", onClick = { open("readings") }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun ReadingsScreen(repo: AppRepo, onBack: () -> Unit) {
    repo.uiVersion
    val readings = repo.readings.sortedByDescending { it.ts }
    val outliers = remember(readings) { Calc.outlierReadingTimestamps(readings) }
    val orig = repo.health.originalMah ?: repo.snapshot.capacityMah?.toDouble()
    var confirm by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Reading?>(null) }
    SubScreen(title = "Saved Readings", subtitle = "Kept automatically at 100%", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (readings.isEmpty()) {
            AppCard {
                Text("Nothing saved yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Up to 30 full-charge readings are stored; the latest 7 feed health scoring.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            GroupedContainer(readings.size) { i, shape ->
                val r = readings[i]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        val isOutlier = r.ts in outliers
                        Text(
                            "${Calc.fmtInt(r.mah)} mAh",
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (isOutlier) "${Calc.fmtDateTime(r.ts)} · >6% off median" else Calc.fmtDateTime(r.ts),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isOutlier) batteryColors.caution else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    orig?.takeIf { it > 0 }?.let {
                        Text(
                            "${Calc.fmtNumber(r.mah * 100.0 / it)}%",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    IconButton(onClick = { pendingDelete = r }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete reading",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = PillShape) {
                Text("Clear all readings", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (pendingDelete != null) {
        val target = pendingDelete!!
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Delete reading?") },
            text = { Text("Removes ${Calc.fmtInt(target.mah)} mAh from ${Calc.fmtDateTime(target.ts)}.") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = repo.deleteReading(target.ts)
                    pendingDelete = null
                    if (deleted) repo.showNotice("Reading deleted")
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Clear saved readings?") },
            text = { Text("Removes all ${Calc.plural(readings.size, "full-charge reading")}.") },
            confirmButton = {
                TextButton(onClick = {
                    repo.clearReadings()
                    repo.showNotice("Saved readings cleared")
                    confirm = false
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CareScreen(repo: AppRepo, onBack: () -> Unit) {
    repo.uiVersion
    val care = repo.care
    val sem = batteryColors
    SubScreen(title = "Battery Care", subtitle = "Last ${care.windowDays} days · ${care.sessionsCount} charges", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero(sharedKey = "tile_care") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OrganicHealthGauge(
                    progress = care.score?.let { it / 100f },
                    displayText = care.score?.toString() ?: "—",
                    subtitle = if (care.score != null) "/ 100" else "Need 3",
                    size = 118.dp,
                    accentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (care.score != null) care.label else "Not enough data",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        care.message.ifBlank { "Scored from your charging habits over the last ${care.windowDays} days." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }
        if (care.habits.isNotEmpty()) {
            val insights = remember(care) { Calc.careInsights(care) }
            val bestScore = repo.prefs.bestCareScore
            val highlights = buildList {
                if (bestScore > 0) add(Triple("Best care score", "$bestScore / 100", Icons.Rounded.Favorite to sem.healthy))
                insights.cleanest?.let { add(Triple("Cleanest habit", it.name, Icons.Rounded.CheckCircle to sem.healthy)) }
                insights.biggestDrag?.let { add(Triple("Biggest wear source", it.name, Icons.Rounded.WarningAmber to sem.caution)) }
            }
            if (highlights.isNotEmpty()) {
                SectionLabel("Highlights")
                GroupedContainer(highlights.size) { i, shape ->
                    val (title, value, iconPair) = highlights[i]
                    GroupedActionTile(
                        title = title,
                        value = value,
                        valueColor = iconPair.second,
                        icon = iconPair.first,
                        shape = shape,
                        showChevron = false
                    )
                }
            }
            SectionLabel("Habit breakdown")
            GroupedContainer(care.habits.size) { i, shape ->
                val habit = care.habits[i]
                val frac = (habit.earned / habit.max).toFloat().coerceIn(0f, 1f)
                val animFrac by animateFloatAsState(frac, ExpressiveMotion.spatialDefault(), label = "habit-$i")
                val barColor = when {
                    frac >= 0.8f -> sem.healthy
                    frac >= 0.5f -> sem.caution
                    else -> sem.critical
                }
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            habit.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${Calc.fmtNumber(habit.earned, 0)} / ${Calc.fmtNumber(habit.max, 0)}", style = MaterialTheme.typography.labelLarge.tabular(), color = barColor)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { animFrac },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(PillShape),
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(habit.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun WearScreen(repo: AppRepo, onBack: () -> Unit) {
    val wear = repo.wear
    val health = repo.health.healthPct
    SubScreen(title = "Wear Estimate", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero(sharedKey = "tile_wear") {
            Text("AGEING PACE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f), letterSpacing = 1.2.sp)
            Spacer(Modifier.height(6.dp))
            when {
                wear.cycleBased -> {
                    Text("${Calc.fmtNumber(wear.lostPer100 ?: 0.0, 2)}%", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("lost per 100 cycles", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        wear.cyclesTo80?.let { "80% in roughly ${Calc.fmtInt(it.roundToInt())} cycles" } ?: "Already at or below 80%",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                wear.available -> {
                    Text("${Calc.fmtNumber(wear.lostPerMonth ?: 0.0, 2)}%", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("lost per month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        wear.monthsTo80?.let { "80% in about ${Calc.fmtInt(it.roundToInt())} months" } ?: "Holding steady",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                else -> {
                    Text("Not ready yet", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text(wear.message.ifBlank { "Needs 20+ cycles or readings over 14 days." }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                }
            }
        }
        SectionLabel("Inputs")
        val projection = remember(health, wear, repo.sessions) {
            computeHealthProjection(health, wear, repo.sessions)
        }
        GroupedContainer(3) { i, shape ->
            when (i) {
                0 -> GroupedActionTile("Reported cycles", shape, value = repo.snapshot.chip.cycles?.toString() ?: "—", showChevron = false)
                1 -> GroupedActionTile("Full-charge readings", shape, value = repo.readings.size.toString(), showChevron = false)
                else -> GroupedActionTile("Current health", shape, value = health?.let { "${it.roundToInt()}%" } ?: "—", showChevron = false)
            }
        }
        if (projection != null) {
            val sem = batteryColors
            val primaryColor = MaterialTheme.colorScheme.primary
            val benchColor = MaterialTheme.colorScheme.outlineVariant
            val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
            SectionLabel("24-month projection")
            AppCard(padding = PaddingValues(16.dp)) {
                Text(
                    "Model-based estimate${projection.avgChargeTempC?.let { " · avg peak ${Calc.fmtTempShort(it, 0)}" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                    val w = size.width
                    val h = size.height
                    val lo = 70f
                    val hi = maxOf(102f, (health ?: 100.0).toFloat() + 2f)
                    val y80 = h - (((80f - lo) / (hi - lo)).coerceIn(0f, 1f)) * h
                    drawLine(benchColor, Offset(0f, y80), Offset(w, y80), strokeWidth = 1.2.dp.toPx(), pathEffect = dash)

                    fun drawProj(pts: List<Pair<Float, Float>>, color: Color, dashed: Boolean) {
                        if (pts.size < 2) return
                        val path = Path()
                        pts.forEachIndexed { idx, (m, pct) ->
                            val x = (m / 24f).coerceIn(0f, 1f) * w
                            val y = h - (((pct - lo) / (hi - lo)).coerceIn(0f, 1f)) * h
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path, color = color,
                            style = Stroke(
                                width = 2.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = if (dashed) dash else null
                            )
                        )
                    }
                    drawProj(projection.coolerPoints, sem.healthy, dashed = true)
                    drawProj(projection.currentPoints, primaryColor, dashed = false)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        projection.currentMonthsTo80?.let { "Current: ~${formatMonthsDuration(it)} to 80%" } ?: "Current: ~${Calc.fmtNumber(projection.currentLostPerMonth, 2)}%/mo",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = primaryColor
                    )
                    Text(
                        if (projection.monthsGained >= 1.0) "Cooler (<37°C): +${formatMonthsDuration(projection.monthsGained)}"
                        else "Cooler (<37°C): steady",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = sem.healthy
                    )
                }
            }
        }
        HelpCard("80% is a common replacement benchmark. Real-world ageing varies with heat and charge habits.")
    }
}

@Composable
fun TemperatureScreen(repo: AppRepo, onBack: () -> Unit) {
    val s = repo.snapshot
    val context = LocalContext.current
    val sem = batteryColors
    val heat = Calc.heatInfo(s.tempC, repo.thermalStatus)
    val headroom: Float? = remember(s.ts) {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.getThermalHeadroom(0).takeIf { !it.isNaN() && it >= 0f }
        } catch (_: Throwable) { null }
    }
    val thermalLabel = when (repo.thermalStatus) {
        0 -> "None"; 1 -> "Light"; 2 -> "Moderate"; 3 -> "Severe"; 4 -> "Critical"; 5 -> "Emergency"; 6 -> "Shutdown"; else -> "—"
    }
    val hot = (s.tempC ?: 0.0) >= 42.0
    SubScreen(title = "Temperature", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero(
            sharedKey = "tile_temp",
            container = if (hot) sem.criticalContainer else sem.cautionContainer,
            contentColor = if (hot) sem.onCriticalContainer else sem.onCautionContainer
        ) {
            Text("BATTERY SENSOR", style = MaterialTheme.typography.labelMedium, color = (if (hot) sem.onCriticalContainer else sem.onCautionContainer).copy(alpha = 0.72f), letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            RollingText(
                s.tempC?.let { Calc.fmtTempShort(it) } ?: "—",
                style = MaterialTheme.typography.displayLarge.copy(fontFamily = displayFontFamily),
                color = if (hot) sem.onCriticalContainer else sem.onCautionContainer,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(heat.first, style = MaterialTheme.typography.titleLarge, color = if (hot) sem.onCriticalContainer else sem.onCautionContainer)
            Text(heat.second, style = MaterialTheme.typography.bodySmall, color = (if (hot) sem.onCriticalContainer else sem.onCautionContainer).copy(alpha = 0.82f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("CPU", repo.cpuTemp?.let { Calc.fmtTempValue(it) } ?: "—", if (repo.cpuTemp != null) "Thermal zone" else "Not exposed", Modifier.weight(1f), unit = if (repo.cpuTemp != null) Calc.tempUnit() else null)
            MetricCard("Heat status", thermalLabel, "Android level ${repo.thermalStatus}", Modifier.weight(1f))
        }
        SectionLabel("Thermal headroom")
        AppCard {
            if (headroom != null) {
                val pct = (headroom * 100).roundToInt()
                val anim by animateFloatAsState(headroom.coerceIn(0f, 1f), ExpressiveMotion.spatialDefault(), label = "headroom")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$pct%", style = MaterialTheme.typography.headlineLarge.copy(fontFamily = displayFontFamily), color = if (pct >= 90) sem.critical else MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text("before throttling", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { anim },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(PillShape),
                    color = if (pct >= 90) sem.critical else sem.caution,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round
                )
            } else {
                Text("Not reported by this phone", style = MaterialTheme.typography.titleMedium)
            }
        }
        HelpCard("Keeping the battery under ${Calc.fmtTempThreshold(40)} while charging significantly slows long-term wear.")
    }
}

@Composable
fun OvernightScreen(repo: AppRepo, onBack: () -> Unit) {
    repo.uiVersion
    repo.prefsVersion
    val sem = batteryColors
    val nights = repo.nights.sortedByDescending { it.end }
    val latest = nights.firstOrNull()
    val prefs = repo.prefs
    val now = System.currentTimeMillis()
    val s = repo.snapshot
    val drainRunning = prefs.drainStart > 0
    var pendingDeleteNight by remember { mutableStateOf<NightRecord?>(null) }

    SubScreen(title = "Overnight Drain", subtitle = "Standby loss & deep sleep", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero(sharedKey = "tile_overnight") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("LAST NIGHT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f), letterSpacing = 1.2.sp, modifier = Modifier.weight(1f))
                if (latest != null) {
                    val (label, tint) = when {
                        latest.rate <= 0.8 -> "Excellent" to sem.healthy
                        latest.rate <= 1.5 -> "Normal" to sem.caution
                        else -> "High drain" to sem.critical
                    }
                    Pill(label, container = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), content = MaterialTheme.colorScheme.onPrimaryContainer, leadingDot = tint, dotActive = false)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (latest != null) {
                val deepFrac = (latest.deepSleepPct / 100.0).toFloat().coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.Bottom) {
                    RollingDigits(
                        "−${Calc.fmtNumber(latest.rate)}",
                        style = MaterialTheme.typography.displayMedium.copy(fontFamily = displayFontFamily),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Text("%/h", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f), modifier = Modifier.padding(bottom = 7.dp, start = 4.dp))
                }
                Text("${latest.startLevel}% → ${latest.endLevel}% · ${Calc.fmtDurationCompact(latest.end - latest.start)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
                Spacer(Modifier.height(12.dp))
                // Sleep composition pill bar: deep sleep vs awake off
                Row(Modifier.fillMaxWidth().height(10.dp).clip(PillShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (deepFrac > 0.01f) {
                        Box(Modifier.weight(deepFrac.coerceAtLeast(0.05f)).fillMaxSize().clip(PillShape).background(MaterialTheme.colorScheme.onPrimaryContainer))
                    }
                    if (1f - deepFrac > 0.01f) {
                        Box(Modifier.weight((1f - deepFrac).coerceAtLeast(0.05f)).fillMaxSize().clip(PillShape).background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f)))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    OvernightStat("Used", if (latest.usedMah > 0) "${Calc.fmtInt(latest.usedMah)} mAh" else "—", Modifier.weight(1f))
                    OvernightStat("Deep sleep", "${Calc.fmtNumber(latest.deepSleepPct, 0)}%", Modifier.weight(1f))
                    OvernightStat("Awake", "${(100 - latest.deepSleepPct.roundToInt()).coerceAtLeast(0)}%", Modifier.weight(1f))
                    OvernightStat("Checks", latest.wakeChecks.toString(), Modifier.weight(1f))
                }
            } else {
                Text("No night recorded yet", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Leave unplugged with screen off for 3+ hours overnight (e.g. 9 PM → 10 AM), or run a manual test below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
            }
        }
        if (nights.size >= 2) {
            val avgRate = nights.map { it.rate }.average()
            val avgDeep = nights.map { it.deepSleepPct }.average()
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Average", "${Calc.fmtNumber(avgRate)} %/h", Calc.plural(nights.size, "night"), Modifier.weight(1f), iconVec = Icons.Rounded.Bedtime)
                MetricCard("Deep sleep", "${Calc.fmtNumber(avgDeep, 0)}%", "Avg doze share", Modifier.weight(1f), iconVec = Icons.Rounded.Schedule)
            }
            Spacer(Modifier.height(10.dp))
            // Night-over-night drain bar chart
            AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent nights", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Text("Avg ${Calc.fmtNumber(avgRate)}%/h", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                val chartNights = nights.take(7).reversed()
                val maxRate = (chartNights.maxOf { it.rate }.coerceAtLeast(1.0) * 1.15)
                Row(
                    Modifier.fillMaxWidth().height(96.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    chartNights.forEach { n ->
                        val frac = (n.rate / maxRate).toFloat().coerceIn(0.08f, 1f)
                        val barColor = when {
                            n.rate <= 0.8 -> sem.healthy
                            n.rate <= 1.5 -> sem.caution
                            else -> sem.critical
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Calc.fmtNumber(n.rate, 1), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            Spacer(Modifier.height(4.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height((60.dp * frac).coerceAtLeast(8.dp))
                                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                    .background(barColor)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(Calc.fmtShortDate(n.start).substringBefore(" "), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }

        SectionLabel("Manual test")
        AppCard {
            if (!drainRunning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(Icons.Rounded.Bedtime, tint = MaterialTheme.colorScheme.onSecondaryContainer, bg = MaterialTheme.colorScheme.secondaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Text("Start before sleep and stop when you wake for a clean standby test.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Start manual test", onClick = {
                    if (s.plugged) repo.showNotice("Unplug charger first")
                    else { repo.startManualDrain(); repo.showNotice("Manual overnight test started") }
                }, enabled = !s.plugged, modifier = Modifier.fillMaxWidth())
            } else {
                val elapsed = (now - prefs.drainStart).coerceAtLeast(0)
                val used = s.level?.let { max(0, prefs.drainLevel - it) } ?: 0
                val rate = if (elapsed > 36_000L && !s.plugged) used / (elapsed / 3_600_000.0) else null
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(if (s.plugged) sem.caution else sem.healthy, active = !s.plugged)
                    Spacer(Modifier.width(6.dp))
                    Text(if (s.plugged) "Paused while charging" else "Running · ${Calc.fmtDurationCompact(elapsed)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(8.dp))
                InfoRow("Level", "${prefs.drainLevel}% → ${s.level?.let { "$it%" } ?: "—"}")
                DividerLine()
                InfoRow("Rate", if (s.plugged) "Paused" else rate?.let { "${Calc.fmtNumber(it)} %/h" } ?: "Calculating…")
                Spacer(Modifier.height(10.dp))
                TonalButton("Stop test", onClick = { repo.stopManualDrain(); repo.showNotice("Manual test stopped") }, modifier = Modifier.fillMaxWidth())
            }
        }

        if (nights.isNotEmpty()) {
            SectionLabel("History")
            GroupedContainer(nights.size) { i, shape ->
                val n = nights[i]
                val rateColor = when {
                    n.rate <= 0.8 -> sem.healthy
                    n.rate <= 1.5 -> sem.caution
                    else -> sem.critical
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Calc.fmtDateTime(n.start),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${n.startLevel}% → ${n.endLevel}% · ${Calc.fmtDurationCompact(n.end - n.start)} · ${Calc.fmtNumber(n.deepSleepPct, 0)}% deep",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "−${Calc.fmtNumber(n.rate)}%/h",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = rateColor,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    IconButton(onClick = { pendingDeleteNight = n }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete overnight record",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (!prefs.monitor) {
            Spacer(Modifier.height(10.dp))
            AppCard(color = sem.cautionContainer, contentColor = sem.onCautionContainer) {
                Text("Battery Monitor is off", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text("Turn on Monitor so overnight sleep is automatically logged in the background.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                PrimaryButton("Turn on Monitor", onClick = { repo.setMonitor(true); repo.showNotice("Monitor turned on") }, modifier = Modifier.fillMaxWidth())
            }
        }
        SectionLabel("Detection")
        GroupedContainer(2) { i, shape ->
            when (i) {
                0 -> GroupedActionTile("Automatic detection", shape, subtitle = "Always on · logs 3+ h sleep overlapping night (e.g. 9 PM → 10 AM)", value = "Always on", valueColor = MaterialTheme.colorScheme.primary, showChevron = false)
                else -> GroupedToggleTile("Morning summary", shape, prefs.nightNotify, { prefs.nightNotify = it; repo.notifyPrefs() }, subtitle = "Show overnight drain rate on wake")
            }
        }
        HelpCard("Healthy standby drain is typically under 0.8%/h on Wi-Fi. Quick checks under 2 minutes won't split your night.")
    }
    if (pendingDeleteNight != null) {
        val target = pendingDeleteNight!!
        AlertDialog(
            onDismissRequest = { pendingDeleteNight = null },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Delete overnight record?") },
            text = { Text("Removes ${target.startLevel}% → ${target.endLevel}% (${Calc.fmtDateTime(target.start)}).") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = repo.deleteNight(target.start)
                    pendingDeleteNight = null
                    if (deleted) repo.showNotice("Overnight record deleted")
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteNight = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun OvernightStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(end = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f), maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleSmall.tabular(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun ShareHealthScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    val h = repo.health
    val s = repo.snapshot
    val care = repo.care
    val wear = repo.wear
    SubScreen(title = "Share Health", subtitle = "Matches your app theme & accent", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (h.healthPct == null) {
            AppCard {
                Text("Unlocks after your first health reading", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Charge to 100% once with Monitor on, then share your clean card.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@SubScreen
        }
        AppHero(
            container = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Text("BATTERY HEALTH", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OrganicHealthGauge(
                    progress = (h.healthPct / 100.0).toFloat().coerceIn(0f, 1.05f),
                    displayText = h.healthPct.roundToInt().toString(),
                    subtitle = "Health",
                    size = 116.dp,
                    accentColor = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    badgeFill = MaterialTheme.colorScheme.surfaceContainerLow
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        h.capacityInt?.let { "${Calc.fmtInt(it)} mAh" } ?: "—",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = displayFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        h.originalMah?.let { "of ${Calc.fmtInt(it.roundToInt())} mAh rated" } ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    s.chip.cycles?.let {
                        Text("$it cycles reported", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    care.score?.let {
                        Spacer(Modifier.height(4.dp))
                        Text("Care score $it/100 · ${care.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (wear.available) {
                        val wearLine = when {
                            wear.cycleBased && wear.cyclesTo80 != null -> "~${wear.cyclesTo80.roundToInt()} cycles to 80%"
                            !wear.cycleBased && wear.monthsTo80 != null -> "~${Calc.fmtNumber(wear.monthsTo80, 0)} mo to 80%"
                            else -> null
                        }
                        wearLine?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Share image card", icon = Icons.Rounded.Share, onClick = {
            val file = Sharing.createHealthCard(context, repo)
            if (file != null) runCatching { Sharing.shareFile(context, file, "image/png", "Share battery health") }
                .onFailure { repo.showNotice("Could not open share sheet") }
            else repo.showNotice("Could not create card")
        }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        TonalButton("Share as text", onClick = {
            val text = "Battery Health · ${h.healthPct.roundToInt()}%\n" +
                (h.capacityInt?.let { "${Calc.fmtInt(it)} mAh" } ?: "") +
                (h.originalMah?.let { " of ${Calc.fmtInt(it.roundToInt())} mAh rated" } ?: "") +
                "\n${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
            runCatching { Sharing.shareText(context, text, "Share battery health") }
        }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun MethodologyScreen(onBack: () -> Unit) {
    SubScreen(title = "Accuracy & Tips", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        val tips = listOf(
            "Use the original charger" to "Accurate power readings and smoother taper curves.",
            "Charge to 100% occasionally" to "Let it sit plugged 10–15 min for a clean fuel-gauge reading.",
            "Set your box capacity" to "If auto-detection looks off, override it in Settings.",
            "Watch the median" to "Combined scoring excludes outliers >6% from direct readings."
        )
        GroupedContainer(tips.size) { i, shape ->
            val (t, s) = tips[i]
            GroupedActionTile(t, shape, subtitle = s, icon = Icons.Rounded.CheckCircle, showChevron = false)
        }
        HelpCard("Missing hardware sensors always show as unavailable — never fabricated.")
    }
}
