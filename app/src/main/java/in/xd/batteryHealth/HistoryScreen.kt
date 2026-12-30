package `in`.xd.batteryHealth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class WeeklyComparison(
    val avgScreenOnMs: Long?,
    val sotDeltaMs: Long?,
    val avgNightRate: Double?,
    val nightDeltaRate: Double?,
    val chargeCount: Int,
    val chargeDeltaCount: Int?
) {
    val hasAnyData: Boolean get() = chargeCount > 0 || avgScreenOnMs != null || avgNightRate != null
}

internal fun computeWeeklyComparison(
    sessions: List<ChargeSession>,
    discharges: List<DischargeRecord>,
    nights: List<NightRecord>,
    nowMs: Long = System.currentTimeMillis()
): WeeklyComparison {
    val weekMs = 7L * 86_400_000L
    val thisStart = nowMs - weekMs
    val prevStart = nowMs - 2L * weekMs

    val thisCharges = sessions.count { it.end in thisStart..nowMs }
    val prevCharges = sessions.count { it.end >= prevStart && it.end < thisStart }

    val thisSots = discharges.filter { it.end in thisStart..nowMs && it.end > it.start && it.screenOnMs > 0L }.map { it.screenOnMs }
    val prevSots = discharges.filter { it.end >= prevStart && it.end < thisStart && it.end > it.start && it.screenOnMs > 0L }.map { it.screenOnMs }
    val avgSot = if (thisSots.isEmpty()) null else thisSots.average().toLong()
    val prevAvgSot = if (prevSots.isEmpty()) null else prevSots.average().toLong()

    val thisNights = nights.filter { it.end in thisStart..nowMs }.map { it.rate }
    val prevNights = nights.filter { it.end >= prevStart && it.end < thisStart }.map { it.rate }
    val avgNight = if (thisNights.isEmpty()) null else thisNights.average()
    val prevAvgNight = if (prevNights.isEmpty()) null else prevNights.average()

    return WeeklyComparison(
        avgScreenOnMs = avgSot,
        sotDeltaMs = if (avgSot != null && prevAvgSot != null) avgSot - prevAvgSot else null,
        avgNightRate = avgNight,
        nightDeltaRate = if (avgNight != null && prevAvgNight != null) avgNight - prevAvgNight else null,
        chargeCount = thisCharges,
        chargeDeltaCount = if (prevCharges > 0) thisCharges - prevCharges else null
    )
}

private sealed class HistoryEntry(val sortTs: Long) {
    data class Charge(val session: ChargeSession, val live: Boolean) : HistoryEntry(session.end.coerceAtLeast(session.start))
    data class Drain(val record: DischargeRecord, val live: Boolean) : HistoryEntry(if (record.end > 0L) record.end else System.currentTimeMillis())
    data class Night(val record: NightRecord) : HistoryEntry(record.end.coerceAtLeast(record.start))
}

internal fun dayGroupLabel(ts: Long): String {
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val target = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        target.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "Today"
        target.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
        else -> Calc.fmtShortDate(ts)
    }
}

/**
 * Unified AccuBattery-style History tab:
 * ONE clear home for all saved charges, discharges, overnight logs, monthly totals, and benchmark tests.
 */
@Composable
fun HistoryScreen(
    repo: AppRepo,
    filter: Int,
    onFilter: (Int) -> Unit,
    open: (String) -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    repo.uiVersion
    repo.prefsVersion
    val safeFilter = filter.coerceIn(0, 3)
    val s = repo.snapshot
    val prefs = repo.prefs
    val totalCount = repo.sessions.size + repo.discharges.size + repo.nights.size
    var expandedChargeKey by remember { mutableStateOf<Long?>(null) }
    var selectedPreviewKey by remember { mutableStateOf<String?>(null) }
    var showAllEntries by remember { mutableStateOf(false) }

    val allEntries = remember(repo.uiVersion) {
        val list = mutableListOf<HistoryEntry>()
        val activeS = repo.activeSession?.takeIf { it.end > it.start }
        if (activeS != null) list.add(HistoryEntry.Charge(activeS, live = true))
        repo.sessions.forEach { ses ->
            if (activeS == null || ses.start != activeS.start) list.add(HistoryEntry.Charge(ses, live = false))
        }
        val activeD = repo.activeDischarge?.takeIf { it.end == 0L && it.start > 0L }
        if (activeD != null) list.add(HistoryEntry.Drain(activeD, live = true))
        repo.discharges.forEach { d ->
            if (activeD == null || d.start != activeD.start) list.add(HistoryEntry.Drain(d, live = false))
        }
        repo.nights.forEach { n -> list.add(HistoryEntry.Night(n)) }
        list.sortedByDescending { it.sortTs }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= 840.dp
        val activeEntry = remember(allEntries, selectedPreviewKey) {
            when {
                selectedPreviewKey != null -> allEntries.firstOrNull { entryKey(it) == selectedPreviewKey } ?: allEntries.firstOrNull()
                else -> allEntries.firstOrNull()
            }
        }
        val activeKey = activeEntry?.let(::entryKey)
        val listContent: @Composable (Modifier) -> Unit = { listMod ->
            Column(
                listMod
                    .verticalScroll(scrollState)
                    .padding(horizontal = if (twoPane) 0.dp else Spacing.md)
                    .padding(bottom = if (twoPane) Spacing.md else Spacing.bottomBarClearance)
                    .navigationBarsPadding()
            ) {
        PageHeader(
            title = "History",
            kicker = when {
                totalCount == 0 -> "No logs yet"
                else -> "$totalCount saved"
            },
            action = if (!LocalHasNavRail.current) {
                { TonalIconButton(Icons.Rounded.Settings, "Settings", onClick = { open("settings") }) }
            } else null
        )

        Spacer(Modifier.height(8.dp))

        ExpressiveSegmentedTabs(
            options = listOf("All", "Charges", "Drains", "Nights"),
            selectedIndex = safeFilter,
            onSelect = {
                showAllEntries = false
                onFilter(it)
            },
            modifier = Modifier.staggeredEnter(0)
        )

        Spacer(Modifier.height(12.dp))

        AnimatedContent(
            targetState = safeFilter,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(ExpressiveMotion.spatialDefault()) { w -> if (forward) w / 6 else -w / 6 } + fadeIn(tween(180)))
                    .togetherWith(slideOutHorizontally(ExpressiveMotion.spatialFast()) { w -> if (forward) -w / 8 else w / 8 } + fadeOut(tween(120)))
            },
            label = "history-filter"
        ) { mode ->
            Column(Modifier.fillMaxWidth()) {
                when (mode) {
                    0 -> {
                        val weekly = remember(repo.sessions, repo.discharges, repo.nights, repo.uiVersion) {
                            computeWeeklyComparison(repo.sessions, repo.discharges, repo.nights)
                        }
                        if (weekly.hasAnyData) {
                            WeeklySummaryStrip(weekly)
                            Spacer(Modifier.height(4.dp))
                        }

                        val visible = if (showAllEntries) allEntries else allEntries.take(25)
                        if (visible.isEmpty()) {
                            EmptyHistoryCard(
                                title = "No battery history yet",
                                body = if (prefs.monitor) "Plug in or unplug normally — charges, discharges, and sleep nights save here automatically."
                                else "Turn on Battery Monitor in Settings to log charges, discharges, and overnight drain automatically."
                            )
                        } else {
                            val grouped = visible.groupBy { entry ->
                                if (entry is HistoryEntry.Charge && entry.live) "Today"
                                else if (entry is HistoryEntry.Drain && entry.live) "Today"
                                else dayGroupLabel(entry.sortTs)
                            }
                            grouped.forEach { (dayLabel, dayList) ->
                                SectionLabel(dayLabel)
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    dayList.forEachIndexed { idx, entry ->
                                        when (entry) {
                                            is HistoryEntry.Charge -> {
                                                val isOpen = expandedChargeKey == entry.session.start
                                                val key = entryKey(entry)
                                                ExpandableChargeSessionCard(
                                                    session = entry.session,
                                                    live = entry.live,
                                                    index = idx,
                                                    count = dayList.size,
                                                    expanded = if (twoPane) false else isOpen,
                                                    onToggle = {
                                                        if (twoPane) selectedPreviewKey = key
                                                        else expandedChargeKey = if (isOpen) null else entry.session.start
                                                    },
                                                    onOpenDetail = {
                                                        if (twoPane) selectedPreviewKey = key
                                                        else open("session:${entry.session.start}")
                                                    },
                                                    ratedMah = s.capacityMah,
                                                    selected = twoPane && activeKey == key,
                                                    showChevron = !twoPane
                                                )
                                            }
                                            is HistoryEntry.Drain -> {
                                                val key = entryKey(entry)
                                                DischargeSessionCard(
                                                    record = entry.record,
                                                    live = entry.live,
                                                    currentLevel = s.level,
                                                    repo = repo,
                                                    index = idx,
                                                    count = dayList.size,
                                                    onClick = {
                                                        if (twoPane) selectedPreviewKey = key
                                                        else open("discharge:${entry.record.start}")
                                                    },
                                                    selected = twoPane && activeKey == key
                                                )
                                            }
                                            is HistoryEntry.Night -> {
                                                val key = entryKey(entry)
                                                NightHistoryTile(
                                                    night = entry.record,
                                                    shape = groupedItemShape(idx, dayList.size),
                                                    onClick = {
                                                        if (twoPane) selectedPreviewKey = key
                                                        else open("overnight")
                                                    },
                                                    selected = twoPane && activeKey == key
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (!showAllEntries && allEntries.size > 25) {
                                Spacer(Modifier.height(10.dp))
                                TonalButton(
                                    text = "Show all (${allEntries.size})",
                                    onClick = { showAllEntries = true },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        // Benchmarks live once here instead of duplicating across Live & Drain.
                        SectionLabel("Benchmarks & Tests")
                        GroupedContainer(2) { i, shape ->
                            when (i) {
                                0 -> GroupedActionTile(
                                    title = "Discharge Capacity Test",
                                    shape = shape,
                                    subtitle = repo.capRun?.let { "Running · ${it.startLevel}% → ${it.latestLevel}%" }
                                        ?: repo.capResults.maxByOrNull { it.t }?.let { "Last: ${Calc.fmtInt(it.capacityMah)} mAh" }
                                        ?: "Start at 100% unplugged",
                                    icon = Icons.Rounded.Science,
                                    onClick = { open("capacity_test") }
                                )
                                else -> GroupedActionTile(
                                    title = "Battery Life Test",
                                    shape = shape,
                                    subtitle = if (prefs.lifeStart > 0) "Running now · screen kept on"
                                    else repo.lifeResults.maxByOrNull { it.t }?.let { "Last: ${Calc.fmtNumber(it.ratePerHour)}%/h" }
                                        ?: "Standardised screen-on drain",
                                    icon = Icons.Rounded.Timer,
                                    onClick = { open("life_test") }
                                )
                            }
                        }
                    }

                    1 -> {
                        val activeS = repo.activeSession?.takeIf { it.end > it.start }
                        val chargeSessions = buildList {
                            if (activeS != null) add(activeS to true)
                            repo.sessions.sortedByDescending { it.end }.forEach { ses ->
                                if (activeS == null || ses.start != activeS.start) add(ses to false)
                            }
                        }
                        if (chargeSessions.isEmpty()) {
                            EmptyHistoryCard(
                                title = "No charges logged yet",
                                body = if (prefs.monitor) "Plug in and charge — sessions save automatically with power and temperature graphs."
                                else "Turn on Battery Monitor in Settings to log charges automatically."
                            )
                        } else {
                            if (repo.sessions.isNotEmpty()) {
                                MonthlyChargingSummaryCard(sessions = repo.sessions, targetLevel = prefs.chargeAlertLevel)
                            }
                            val chargerCmp = remember(repo.sessions) { summarizeChargers(repo.sessions) }
                            if (chargerCmp != null) {
                                Spacer(Modifier.height(10.dp))
                                ChargerComparisonStrip(chargerCmp)
                            }
                            if (repo.sessions.size >= 2) {
                                Spacer(Modifier.height(10.dp))
                                ChargingTrendCard(sessions = repo.sessions)
                                if (repo.sessions.count { it.samples.size >= 2 } >= 2) {
                                    Spacer(Modifier.height(10.dp))
                                    TonalButton(
                                        text = "Compare 2 charges",
                                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                                        onClick = { open("compare_charges") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            val grouped = chargeSessions.groupBy { (ses, live) -> if (live) "Today" else dayGroupLabel(ses.end.coerceAtLeast(ses.start)) }
                            grouped.forEach { (dayLabel, dayList) ->
                                SectionLabel(dayLabel)
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    dayList.forEachIndexed { idx, (ses, live) ->
                                        val isOpen = expandedChargeKey == ses.start
                                        val key = "c:${ses.start}"
                                        ExpandableChargeSessionCard(
                                            session = ses,
                                            live = live,
                                            index = idx,
                                            count = dayList.size,
                                            expanded = if (twoPane) false else isOpen,
                                            onToggle = {
                                                if (twoPane) selectedPreviewKey = key
                                                else expandedChargeKey = if (isOpen) null else ses.start
                                            },
                                            onOpenDetail = {
                                                if (twoPane) selectedPreviewKey = key
                                                else open("session:${ses.start}")
                                            },
                                            ratedMah = s.capacityMah,
                                            selected = twoPane && activeKey == key,
                                            showChevron = !twoPane
                                        )
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        val activeD = repo.activeDischarge?.takeIf { it.end == 0L && it.start > 0L }
                        val drainList = buildList {
                            if (activeD != null) add(activeD to true)
                            repo.discharges.sortedByDescending { it.start }.forEach { d ->
                                if (activeD == null || d.start != activeD.start) add(d to false)
                            }
                        }
                        if (drainList.isEmpty()) {
                            EmptyHistoryCard(
                                title = "No discharges yet",
                                body = if (prefs.monitor) "Unplug to build discharge history with screen-on and deep-sleep splits."
                                else "Turn on Battery Monitor in Settings to record discharges automatically."
                            )
                        } else {
                            val grouped = drainList.groupBy { (d, live) -> if (live) "Today" else dayGroupLabel(d.end.takeIf { it > 0L } ?: d.start) }
                            grouped.forEach { (dayLabel, dayList) ->
                                SectionLabel(dayLabel)
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    dayList.forEachIndexed { idx, (rec, live) ->
                                        val key = "d:${rec.start}"
                                        DischargeSessionCard(
                                            record = rec,
                                            live = live,
                                            currentLevel = s.level,
                                            repo = repo,
                                            index = idx,
                                            count = dayList.size,
                                            onClick = {
                                                if (twoPane) selectedPreviewKey = key
                                                else open("discharge:${rec.start}")
                                            },
                                            selected = twoPane && activeKey == key
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val nights = repo.nights.sortedByDescending { it.end }
                        val sem = batteryColors
                        if (nights.isEmpty()) {
                            EmptyHistoryCard(
                                title = "No nights recorded yet",
                                body = "Leave unplugged with screen off for 3+ hours overnight, or run a manual overnight test."
                            )
                            Spacer(Modifier.height(10.dp))
                            GroupedContainer(1) { _, shape ->
                                GroupedActionTile(
                                    title = "Overnight test & settings",
                                    shape = shape,
                                    subtitle = "Start a manual standby test or toggle morning summary",
                                    icon = Icons.Rounded.Bedtime,
                                    onClick = { open("overnight") }
                                )
                            }
                        } else {
                            val avgRate = nights.map { it.rate }.average()
                            val avgDeep = nights.map { it.deepSleepPct }.average()
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard("Average", "${Calc.fmtNumber(avgRate)} %/h", Calc.plural(nights.size, "night"), Modifier.weight(1f), iconVec = Icons.Rounded.Bedtime)
                                MetricCard("Deep sleep", "${Calc.fmtNumber(avgDeep, 0)}%", "Avg doze share", Modifier.weight(1f), iconVec = Icons.Rounded.Schedule)
                            }
                            if (nights.size >= 2) {
                                Spacer(Modifier.height(10.dp))
                                AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(16.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Recent nights", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                        Text("Avg ${Calc.fmtNumber(avgRate)}%/h", style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    val chartNights = nights.take(7).reversed()
                                    val maxRate = (chartNights.maxOf { it.rate }.coerceAtLeast(1.0) * 1.15)
                                    Row(
                                        Modifier.fillMaxWidth().height(92.dp),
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
                                                        .height((56.dp * frac).coerceAtLeast(8.dp))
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
                            SectionLabel("Saved nights")
                            GroupedContainer(nights.size) { i, shape ->
                                val key = "n:${nights[i].start}"
                                NightHistoryTile(
                                    night = nights[i],
                                    shape = shape,
                                    onClick = {
                                        if (twoPane) selectedPreviewKey = key
                                        else open("overnight")
                                    },
                                    selected = twoPane && activeKey == key
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            GroupedContainer(1) { _, shape ->
                                GroupedActionTile(
                                    title = "Overnight test & settings",
                                    shape = shape,
                                    subtitle = "Manual standby test & morning alert",
                                    icon = Icons.Rounded.Bedtime,
                                    onClick = { open("overnight") }
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        }

        if (twoPane) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                listContent(Modifier.weight(1f))
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(top = 74.dp, bottom = Spacing.md)
                        .navigationBarsPadding()
                ) {
                    HistoryPreviewPane(entry = activeEntry, repo = repo, open = open)
                }
            }
        } else {
            listContent(Modifier.fillMaxSize())
        }
    }
}

private fun entryKey(entry: HistoryEntry): String = when (entry) {
    is HistoryEntry.Charge -> "c:${entry.session.start}"
    is HistoryEntry.Drain -> "d:${entry.record.start}"
    is HistoryEntry.Night -> "n:${entry.record.start}"
}

@Composable
private fun HistoryPreviewPane(entry: HistoryEntry?, repo: AppRepo, open: (String) -> Unit) {
    if (entry == null) {
        AppCard {
            Text("Select an entry", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text("Tap any charge, discharge, or overnight log to inspect its details here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    when (entry) {
        is HistoryEntry.Charge -> {
            val s = entry.session
            val sem = batteryColors
            AppHero(container = sem.healthyContainer, contentColor = sem.onHealthyContainer) {
                Text(if (entry.live) "LIVE CHARGE" else "CHARGE SESSION", style = MaterialTheme.typography.labelMedium, color = sem.onHealthyContainer.copy(alpha = 0.72f))
                Spacer(Modifier.height(4.dp))
                Text("${s.startLevel}% → ${s.endLevel}%", style = MaterialTheme.typography.displaySmall, color = sem.onHealthyContainer)
                Text("${Calc.fmtDateTime(s.start)} · ${Calc.fmtDurationCompact(s.durationMs)}${if (s.tag.isNotBlank()) " · ${s.tag}" else ""}", style = MaterialTheme.typography.bodySmall, color = sem.onHealthyContainer.copy(alpha = 0.8f))
            }
            if (s.samples.size >= 2) {
                Spacer(Modifier.height(10.dp))
                AppCard(padding = PaddingValues(16.dp)) { SessionDetailChart(session = s, live = entry.live) }
            } else {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCard("Peak power", if (s.peakW > 0.05) "${Calc.fmtNumber(s.peakW)} W" else "—", "Live reading", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Bolt, accentColor = sem.charging)
                    MetricCard("Added", if (s.addedMah > 0) "+${Calc.fmtInt(s.addedMah)} mAh" else "Collecting…", if (s.maxTemp > 0) Calc.fmtTempShort(s.maxTemp, 1) else "Starting up", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Timer)
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Open full details", onClick = { open("session:${s.start}") }, modifier = Modifier.fillMaxWidth())
        }
        is HistoryEntry.Drain -> {
            val d = entry.record
            val sem = batteryColors
            val now = System.currentTimeMillis()
            val endLvl = if (entry.live) (repo.snapshot.level ?: d.endLevel) else d.endLevel
            val totalMs = d.liveTotalMs(now)
            val screenOnMs = repo.accurateScreenOnMs(d, now).coerceAtMost(totalMs)
            val screenOffMs = (totalMs - screenOnMs).coerceAtLeast(0L)
            val deepMs = d.deepSleepMs.coerceAtMost(screenOffMs)
            val awakeOffMs = (screenOffMs - deepMs).coerceAtLeast(0L)
            val drop = (d.startLevel - endLvl).coerceAtLeast(0)
            val ratePct = if (totalMs > 60_000L && drop > 0) drop / (totalMs / 3_600_000.0) else null
            val rateMah = if (totalMs > 60_000L && d.usedMah > 0) (d.usedMah / (totalMs / 3_600_000.0)).roundToInt() else null
            val sotShare = if (totalMs > 0L) (screenOnMs * 100.0 / totalMs).roundToInt() else 0
            val deepShare = if (totalMs > 0L) (deepMs * 100.0 / totalMs).roundToInt() else 0
            val topApps = (d.screenApps.ifEmpty { d.apps }).sortedByDescending { it.mah }.take(4)

            AppHero(container = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface) {
                Text(if (entry.live) "LIVE DISCHARGE" else "DISCHARGE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("${d.startLevel}% → $endLvl%", style = MaterialTheme.typography.displaySmall.tabular(), color = MaterialTheme.colorScheme.onSurface)
                Text("${Calc.fmtDateTime(d.start)} · ${Calc.fmtDurationCompact(totalMs)}${if (d.usedMah > 0) " · −${Calc.fmtInt(d.usedMah)} mAh" else ""}", style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Screen on", Calc.fmtDurationCompact(screenOnMs), "$sotShare% of session", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Timer, accentColor = sem.discharging)
                MetricCard("Screen off", Calc.fmtDurationCompact(screenOffMs), "Awake ${Calc.fmtDurationCompact(awakeOffMs)}", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Schedule)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Deep sleep", Calc.fmtDurationCompact(deepMs), "$deepShare% of session", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Bedtime, accentColor = MaterialTheme.colorScheme.primary)
                MetricCard(
                    "Drain rate",
                    ratePct?.let { "${Calc.fmtNumber(it)}%/h" } ?: "—",
                    rateMah?.let { "−${Calc.fmtInt(it)} mAh/h" } ?: "$drop% used",
                    Modifier.weight(1f).fillMaxHeight(),
                    iconVec = Icons.Rounded.Bolt,
                    accentColor = sem.caution
                )
            }
            if (totalMs > 0L) {
                val deepColor = MaterialTheme.colorScheme.tertiary
                Spacer(Modifier.height(10.dp))
                AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(16.dp)) {
                    Text("Time breakdown", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().height(12.dp).clip(PillShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        if (screenOnMs > 0L) Box(Modifier.weight(screenOnMs.toFloat().coerceAtLeast(1f)).fillMaxHeight().background(sem.discharging))
                        if (awakeOffMs > 0L) Box(Modifier.weight(awakeOffMs.toFloat().coerceAtLeast(1f)).fillMaxHeight().background(sem.caution))
                        if (deepMs > 0L) Box(Modifier.weight(deepMs.toFloat().coerceAtLeast(1f)).fillMaxHeight().background(deepColor))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PreviewDotLegend(sem.discharging, "Screen ${sotShare}%")
                        PreviewDotLegend(sem.caution, "Awake ${((awakeOffMs * 100.0) / totalMs).roundToInt()}%")
                        PreviewDotLegend(deepColor, "Deep ${deepShare}%")
                    }
                }
            }
            if (topApps.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val maxMah = topApps.maxOf { it.mah }.coerceAtLeast(1.0)
                AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(16.dp)) {
                    Text("Top draining apps", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        topApps.forEach { app ->
                            Column(Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label.ifBlank { app.pkg }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    val right = buildList {
                                        if (app.mah > 0.5) add("${Calc.fmtInt(app.mah.roundToInt())} mAh")
                                        if (app.screenMs >= 60_000L) add(Calc.fmtDurationCompact(app.screenMs))
                                    }.joinToString(" · ")
                                    Text(right, style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth().height(5.dp).clip(PillShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                                    Box(Modifier.fillMaxWidth((app.mah / maxMah).toFloat().coerceIn(0.06f, 1f)).fillMaxHeight().clip(PillShape).background(sem.discharging))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Open full details", onClick = { open("discharge:${d.start}") }, modifier = Modifier.fillMaxWidth())
        }
        is HistoryEntry.Night -> {
            val n = entry.record
            val sem = batteryColors
            val rateColor = when {
                n.rate <= 0.8 -> sem.healthy
                n.rate <= 1.5 -> sem.caution
                else -> sem.critical
            }
            AppHero {
                Text("OVERNIGHT DRAIN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f))
                Spacer(Modifier.height(4.dp))
                Text("−${Calc.fmtNumber(n.rate)}%/h", style = MaterialTheme.typography.displaySmall.tabular(), color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("${n.startLevel}% → ${n.endLevel}% · ${Calc.fmtDateTime(n.start)}", style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Duration", Calc.fmtDurationCompact(n.end - n.start), "${(n.startLevel - n.endLevel).coerceAtLeast(0)}% drop", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Timer)
                MetricCard("Deep sleep", "${Calc.fmtNumber(n.deepSleepPct, 0)}%", "Doze efficiency", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Bedtime, accentColor = rateColor)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Used", if (n.usedMah > 0) "−${Calc.fmtInt(n.usedMah)} mAh" else "—", "Estimated draw", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Bolt, accentColor = sem.discharging)
                MetricCard("Wake checks", n.wakeChecks.toString(), "Night interrupts", Modifier.weight(1f).fillMaxHeight(), iconVec = Icons.Rounded.Schedule)
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Open overnight view", onClick = { open("overnight") }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun WeeklySummaryStrip(weekly: WeeklyComparison) {
    val sem = batteryColors
    val nightColor = when {
        weekly.avgNightRate == null -> MaterialTheme.colorScheme.onSurface
        weekly.avgNightRate <= 0.8 -> sem.healthy
        weekly.avgNightRate <= 1.5 -> sem.caution
        else -> sem.critical
    }
    val sotDelta = weekly.sotDeltaMs?.takeIf { abs(it) >= 60_000L }?.let {
        "${if (it > 0) "↑" else "↓"} ${Calc.fmtDurationCompact(abs(it))}"
    }
    val nightDelta = weekly.nightDeltaRate?.takeIf { abs(it) >= 0.05 }?.let {
        "${if (it > 0) "↑" else "↓"} ${Calc.fmtNumber(abs(it))}%"
    }
    val nightDeltaColor = when {
        weekly.nightDeltaRate == null || abs(weekly.nightDeltaRate) < 0.05 -> MaterialTheme.colorScheme.onSurfaceVariant
        weekly.nightDeltaRate < 0 -> sem.healthy
        else -> sem.caution
    }
    val chargeDelta = weekly.chargeDeltaCount?.let {
        when {
            it == 0 -> "Same"
            it > 0 -> "↑ $it"
            else -> "↓ ${abs(it)}"
        }
    }
    val hasAnyDelta = sotDelta != null || nightDelta != null || chargeDelta != null
    SectionLabel(if (hasAnyDelta) "This week · vs last" else "This week")
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        WeeklyPillTile(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp),
            icon = Icons.Rounded.Timer,
            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
            iconBg = MaterialTheme.colorScheme.primaryContainer,
            value = weekly.avgScreenOnMs?.let { Calc.fmtDurationCompact(it) } ?: "—",
            valueColor = MaterialTheme.colorScheme.onSurface,
            label = "Avg SOT",
            delta = sotDelta,
            deltaColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
        WeeklyPillTile(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = RoundedCornerShape(8.dp),
            icon = Icons.Rounded.Bedtime,
            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
            iconBg = MaterialTheme.colorScheme.primaryContainer,
            value = weekly.avgNightRate?.let { "−${Calc.fmtNumber(it)}%" } ?: "—",
            valueColor = nightColor,
            label = "Night /h",
            delta = nightDelta,
            deltaColor = nightDeltaColor
        )
        WeeklyPillTile(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp),
            icon = Icons.Rounded.Bolt,
            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
            iconBg = MaterialTheme.colorScheme.primaryContainer,
            value = weekly.chargeCount.toString(),
            valueColor = MaterialTheme.colorScheme.onSurface,
            label = if (weekly.chargeCount == 1) "Charge" else "Charges",
            delta = chargeDelta,
            deltaColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WeeklyPillTile(
    modifier: Modifier,
    shape: androidx.compose.ui.graphics.Shape,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    iconBg: androidx.compose.ui.graphics.Color,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    label: String,
    delta: String? = null,
    deltaColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = displayFontFamily).tabular(),
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        if (delta != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                delta,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = deltaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal data class ChargerTagStat(
    val tag: String,
    val count: Int,
    val avgPeakW: Double?,
    val avgMaxTempC: Double?
)

internal data class ChargerComparison(
    val fastest: ChargerTagStat?,
    val coolest: ChargerTagStat?
)

internal fun summarizeChargers(sessions: List<ChargeSession>): ChargerComparison? {
    val grouped = sessions
        .filter { it.tag.isNotBlank() }
        .groupBy { it.tag.trim().lowercase() }
    if (grouped.size < 2) return null
    val stats = grouped.values.map { list ->
        val peaks = list.map { it.peakW }.filter { it > 0.2 }
        val temps = list.map { it.maxTemp }.filter { it > 1.0 }
        ChargerTagStat(
            tag = list.first().tag.trim(),
            count = list.size,
            avgPeakW = if (peaks.isEmpty()) null else peaks.average(),
            avgMaxTempC = if (temps.isEmpty()) null else temps.average()
        )
    }
    val fastest = stats.filter { it.avgPeakW != null }.maxByOrNull { it.avgPeakW!! }
    val coolest = stats.filter { it.avgMaxTempC != null }.minByOrNull { it.avgMaxTempC!! }
    if (fastest == null && coolest == null) return null
    return ChargerComparison(fastest, coolest)
}

@Composable
private fun ChargerComparisonStrip(cmp: ChargerComparison) {
    val sem = batteryColors
    val items = buildList {
        cmp.fastest?.let {
            add(Triple("Fastest", it.tag, "${Calc.fmtNumber(it.avgPeakW ?: 0.0, 0)} W avg" to sem.charging))
        }
        cmp.coolest?.let {
            add(Triple("Coolest", it.tag, "${Calc.fmtTempShort(it.avgMaxTempC, 0)} avg" to sem.healthy))
        }
    }
    if (items.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEachIndexed { idx, (label, tag, meta) ->
            val shape = when {
                items.size == 1 -> RoundedCornerShape(20.dp)
                idx == 0 -> RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                else -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp)
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(tag, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta.first, style = MaterialTheme.typography.labelSmall.tabular(), color = meta.second, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EmptyHistoryCard(title: String, body: String) {
    AppCard {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PreviewDotLegend(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NightHistoryTile(
    night: NightRecord,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    val sem = batteryColors
    val rateColor = when {
        night.rate <= 0.8 -> sem.healthy
        night.rate <= 1.5 -> sem.caution
        else -> sem.critical
    }
    Box(
        Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), shape)
                else Modifier
            )
    ) {
        GroupedActionTile(
            title = "Overnight · ${night.startLevel}% → ${night.endLevel}%",
            subtitle = "${Calc.fmtDurationCompact(night.end - night.start)} · ${night.deepSleepPct.roundToInt()}% deep sleep",
            value = "−${Calc.fmtNumber(night.rate)}%/h",
            valueColor = rateColor,
            icon = Icons.Rounded.Bedtime,
            shape = shape,
            onClick = onClick
        )
    }
}
