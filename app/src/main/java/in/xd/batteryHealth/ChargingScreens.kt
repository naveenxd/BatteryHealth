package `in`.xd.batteryHealth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Reusable AccuBattery-inspired expandable Charge Session card:
 * shows relative time, duration, % range bar, wear cycles, +mAh, and smoothly
 * expands the inline 3-mode SessionDetailChart (Power · Level · Temp) directly beneath
 * with join()-flattened touching corners.
 */
@Composable
fun ExpandableChargeSessionCard(
    session: ChargeSession,
    live: Boolean,
    index: Int,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenDetail: (() -> Unit)? = null,
    ratedMah: Int? = null,
    selected: Boolean = false,
    showChevron: Boolean = true
) {
    val sem = batteryColors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val drawable = session.samples.size >= 2
    val headShape = groupedItemShape(index, count, openBottom = expanded && drawable)
    val tailShape = groupedItemShape(index, count, openTop = true)
    val chevronRot by animateFloatAsState(if (expanded && drawable) 180f else 0f, ExpressiveMotion.screenTween(350), label = "chev")
    val gained = (session.endLevel - session.startLevel).coerceAtLeast(0)
    val wearCycles = gained / 100.0
    val estCap = session.capacityMah
    val estHealth = if (estCap != null && ratedMah != null && ratedMah > 0) ((estCap * 100.0) / ratedMah).roundToInt().coerceIn(1, 100) else null

    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .expressivePressScale(interaction, 0.985f)
                .clip(headShape)
                .background(
                    when {
                        selected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        expanded && drawable -> MaterialTheme.colorScheme.surfaceContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    }
                )
                .then(
                    if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), headShape)
                    else Modifier
                )
                .clickable(interactionSource = interaction, indication = ripple()) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (drawable) onToggle() else onOpenDetail?.invoke()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (live) "Charging · ${Calc.fmtDurationCompact(session.durationMs)}" else "Charged for ${Calc.fmtDurationCompact(session.durationMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (live) sem.charging else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (live) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (live) "Live now" else Calc.fmtRelativeDayTime(session.end),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    "${session.startLevel}% to ${session.endLevel}%",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily).tabular(),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "+$gained%",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily).tabular(),
                    fontWeight = FontWeight.Bold,
                    color = sem.charging
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val meta = buildList {
                    add("${Calc.fmtNumber(wearCycles, 2)} cyc")
                    if (session.peakW > 0.5) add("${Calc.fmtNumber(session.peakW)} W")
                    if (session.tag.isNotBlank()) add(session.tag)
                    if (estHealth != null) add("$estHealth% est")
                }.joinToString(" · ")
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (session.addedMah > 0) {
                    Text(
                        "+${Calc.fmtInt(session.addedMah)} mAh",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (drawable && showChevron) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse graph" else "Expand graph",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp).rotate(chevronRot)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SessionRangeBar(fromPct = session.startLevel, toPct = session.endLevel, color = sem.charging)
        }

        if (drawable) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(ExpressiveMotion.screenTween(360)) + fadeIn(ExpressiveMotion.effectsTween(220)),
                exit = shrinkVertically(ExpressiveMotion.screenTween(260)) + fadeOut(ExpressiveMotion.effectsTween(140))
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(tailShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
                ) {
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    SessionDetailChart(session = session, live = live)
                    if (onOpenDetail != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            SmallTextButton(if (session.tag.isBlank()) "Details & tag" else "Full details", onClick = onOpenDetail)
                        }
                    }
                }
            }
        }
    }
}

/** Monthly charging insights card inspired by ColorOS Enhancer's MonthStats + MonthPicker. */
@Composable
fun MonthlyChargingSummaryCard(
    sessions: List<ChargeSession>,
    targetLevel: Int,
    modifier: Modifier = Modifier
) {
    val sem = batteryColors
    val summaries = remember(sessions, targetLevel) { Calc.monthlySummaries(sessions, targetLevel) }
    if (summaries.isEmpty()) return
    var selectedMonth by rememberSaveable { mutableLongStateOf(summaries.first().monthStartMs) }
    val current = summaries.firstOrNull { it.monthStartMs == selectedMonth } ?: summaries.first()

    AppCard(modifier = modifier, padding = PaddingValues(16.dp)) {
        MonthPickerBar(
            months = summaries.map { it.monthStartMs to "${it.charges} ${if (it.charges == 1) "charge" else "charges"}" },
            selectedMonthMs = current.monthStartMs,
            onSelect = { selectedMonth = it }
        )
        Spacer(Modifier.height(12.dp))
        val highLabel = if (current.targetLevel >= 100) "Time at 100%" else "Time above ${current.targetLevel}%"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MonthMiniCell(current.charges.toString(), "Charges", RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
            MonthMiniCell(if (current.addedMah > 0) "${Calc.fmtInt(current.addedMah)} mAh" else "—", "Charge added", RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 6.dp), Modifier.weight(1f), sem.charging)
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MonthMiniCell(current.avgTempC?.let { Calc.fmtTempShort(it, 0) } ?: "—", "Average temp", RoundedCornerShape(6.dp), Modifier.weight(1f), sem.tempCurve)
            MonthMiniCell(current.maxTempC?.let { Calc.fmtTempShort(it, 0) } ?: "—", "Hottest", RoundedCornerShape(6.dp), Modifier.weight(1f), if ((current.maxTempC ?: 0.0) >= 40.0) sem.caution else sem.tempCurve)
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            MonthMiniCell(if (current.chargingMs >= 60_000L) Calc.fmtDurationCompact(current.chargingMs) else "0h 0m", "Time charging", RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 6.dp), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
            MonthMiniCell(if (current.highMs >= 60_000L) Calc.fmtDurationCompact(current.highMs) else "0h 0m", highLabel, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 18.dp), Modifier.weight(1f), if (current.highMs > 30 * 60_000L) sem.caution else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun MonthMiniCell(
    value: String,
    label: String,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium.tabular(), fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
fun ChargeHistoryScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val sessions = remember(repo.sessions) { repo.sessions.sortedByDescending { it.end } }
    var expandedKey by remember { mutableStateOf<Long?>(null) }

    SubScreen(title = "Charge History", subtitle = "${sessions.size} saved · tap any charge for graph", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (sessions.isEmpty()) {
            AppCard {
                Text("No charges logged yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (repo.prefs.monitor) "Plug in and charge — sessions save automatically when you unplug."
                    else "Turn on Battery Monitor in Settings to log charges automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            MonthlyChargingSummaryCard(sessions = sessions, targetLevel = repo.prefs.chargeAlertLevel)
            Spacer(Modifier.height(8.dp))

            // Group sessions cleanly by local day (Today / Yesterday / date)
            val grouped = remember(sessions) {
                sessions.groupBy { s -> dayGroupLabel(s.start) }
            }
            grouped.forEach { (dayLabel, dayList) ->
                SectionLabel(dayLabel)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    dayList.forEachIndexed { i, session ->
                        val isOpen = expandedKey == session.start
                        ExpandableChargeSessionCard(
                            session = session,
                            live = false,
                            index = i,
                            count = dayList.size,
                            expanded = isOpen,
                            onToggle = { expandedKey = if (isOpen) null else session.start },
                            onOpenDetail = { open("session:${session.start}") },
                            ratedMah = repo.snapshot.capacityMah
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionDetailScreen(repo: AppRepo, startKey: Long, onBack: () -> Unit) {
    repo.uiVersion
    repo.prefsVersion
    val session = (repo.sessions + listOfNotNull(repo.activeSession)).firstOrNull { it.start == startKey }
    val isActive = session != null && repo.activeSession?.start == session.start
    var showCustomTag by remember { mutableStateOf(false) }
    var customTagText by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    SubScreen(
        title = "Charge Session",
        onBack = onBack,
        actions = {
            if (session != null && !isActive) {
                Box(Modifier.padding(end = 8.dp)) {
                    TonalIconButton(Icons.Rounded.DeleteOutline, "Delete charge session", onClick = { confirmDelete = true })
                }
            }
        }
    ) {
        Spacer(Modifier.height(6.dp))
        if (session == null) {
            AppCard { Text("That charge is no longer saved.", style = MaterialTheme.typography.bodyMedium) }
            return@SubScreen
        }
        val sem = batteryColors
        AppHero(
            sharedKey = "session:${session.start}",
            container = sem.healthyContainer,
            contentColor = sem.onHealthyContainer
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isActive) "LIVE CHARGE" else "SAVED CHARGE",
                    style = MaterialTheme.typography.labelMedium,
                    color = sem.onHealthyContainer.copy(alpha = 0.72f),
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.weight(1f)
                )
                Pill(
                    when (session.plug) { 1 -> "AC"; 2 -> "USB"; 4 -> "Wireless"; 8 -> "Dock"; else -> "Plugged" },
                    container = sem.onHealthyContainer.copy(alpha = 0.12f),
                    content = sem.onHealthyContainer
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${session.startLevel}% → ${session.endLevel}%",
                style = MaterialTheme.typography.displaySmall,
                color = sem.onHealthyContainer
            )
            Text(
                "${Calc.fmtDateTime(session.start)} · ${Calc.fmtDurationCompact(session.durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = sem.onHealthyContainer.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(10.dp))
            SessionRangeBar(
                fromPct = session.startLevel,
                toPct = session.endLevel,
                color = sem.onHealthyContainer,
                height = 7.dp
            )
        }

        if (session.samples.size >= 2) {
            Spacer(Modifier.height(10.dp))
            AppCard(padding = PaddingValues(16.dp)) {
                SessionDetailChart(session = session, live = isActive)
            }
        }

        SectionLabel("Details")
        val throttle = remember(session.samples) { Calc.detectChargingThrottle(session.samples) }
        val rows = buildList {
            add("Started" to Calc.fmtDateTime(session.start))
            add("Ended" to if (isActive) "Still charging" else Calc.fmtDateTime(session.end))
            add("Battery wear" to "${Calc.fmtNumber(max(0, session.endLevel - session.startLevel) / 100.0, 2)} cycles")
            add("Charge counter" to "${Calc.fmtMah(session.startMah)} → ${Calc.fmtMah(session.endMah)}")
            add("Max temperature" to if (session.maxTemp > 0) Calc.fmtTempShort(session.maxTemp) else "—")
            if (throttle != null) {
                val tempPart = if (throttle.tempC > 0.0) " · ${Calc.fmtTempShort(throttle.tempC, 0)}" else ""
                add("Throttling" to "At ${throttle.level}% · ${Calc.fmtNumber(throttle.fromW, 0)}→${Calc.fmtNumber(throttle.toW, 0)} W$tempPart")
            }
        }
        GroupedContainer(rows.size) { i, shape ->
            GroupedActionTile(rows[i].first, shape, value = rows[i].second, showChevron = false)
        }

        SectionLabel("Charger / cable tag")
        val tagOptions = remember(repo.prefsVersion, session.tag) {
            (repo.allChargerTags() + listOfNotNull(session.tag.takeIf(String::isNotBlank))).distinct()
        }
        AppCard(padding = PaddingValues(14.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tagOptions.forEach { option ->
                    val selected = session.tag.equals(option, ignoreCase = true)
                    Box(
                        Modifier
                            .clip(PillShape)
                            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                repo.updateSessionTag(session.start, if (selected) "" else option)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                option,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            if (selected) {
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Clear tag",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .clip(PillShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable {
                            customTagText = ""
                            showCustomTag = true
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Custom",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Tag charges to compare chargers & cables in History → Charges.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val cap = session.capacityMah
        val boundaryUsed = session.boundarySpan >= 15
        Spacer(Modifier.height(10.dp))
        AppCard(
            color = if (cap != null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = if (cap != null) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (cap != null) {
                    RoundIcon(Icons.Rounded.Verified, tint = MaterialTheme.colorScheme.onSecondaryContainer, bg = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.12f))
                    Spacer(Modifier.width(12.dp))
                }
                Column {
                    Text(
                        cap?.let { "${Calc.fmtInt(it)} mAh estimated" } ?: "Capacity estimate unavailable",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when {
                            cap != null && boundaryUsed -> "From ${session.boundarySpan}% integer-boundary crossings (span-weighted)"
                            cap != null -> "From ${session.endLevel - session.startLevel}% charge delta (weight ×2)"
                            else -> "Needs ≥20% charge with ≥15% boundary span (this charge: ${session.endLevel - session.startLevel}%)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (cap != null) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (showCustomTag && session != null) {
        AlertDialog(
            onDismissRequest = { showCustomTag = false },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Custom charger tag") },
            text = {
                OutlinedTextField(
                    value = customTagText,
                    onValueChange = { customTagText = it.take(24) },
                    singleLine = true,
                    placeholder = { Text("e.g. 65W GaN, Desk pad") },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val saved = customTagText.trim()
                    if (saved.isNotEmpty()) repo.updateSessionTag(session.start, saved)
                    showCustomTag = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomTag = false }) { Text("Cancel") }
            }
        )
    }
    if (confirmDelete && session != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Delete charge session?") },
            text = { Text("Removes ${session.startLevel}% → ${session.endLevel}% from your history and health estimates.") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = repo.deleteSession(session.start)
                    confirmDelete = false
                    if (deleted) {
                        repo.showNotice("Charge session deleted")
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
