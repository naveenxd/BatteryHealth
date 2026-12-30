package `in`.xd.batteryHealth

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

private const val EXPAND_AUTO = "__auto__"

data class ChangelogItem(
    val lead: String?,
    val body: String
)

data class ChangelogSection(
    val title: String,
    val items: List<ChangelogItem>
)

data class ChangelogEntry(
    val version: String,
    val date: String?,
    val sections: List<ChangelogSection>,
    val isCurrent: Boolean = false,
    val isUpdate: Boolean = false
)

object ChangelogParser {
    private val VERSION_HEADER = Regex("""^##\s+\[?([^\]\s]+)\]?(?:\s*[-–—]\s*(\d{4}-\d{2}-\d{2}))?""")
    private val LINK_REGEX = Regex("""\[([^\]]+)\]\([^)]+\)""")
    private val BOLD_LEAD_REGEX = Regex("""^\*\*([^*]+)\*\*\s*(?:[:—–-]\s*)(.+)$""")
    private val BOLD_ONLY_REGEX = Regex("""^\*\*([^*]+)\*\*$""")

    fun loadBundled(context: Context): String = runCatching {
        context.assets.open("changelog.md").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    fun parseChangelog(raw: String, currentVersion: String): List<ChangelogEntry> {
        val entries = mutableListOf<ChangelogEntry>()
        var version: String? = null
        var date: String? = null
        val buffer = mutableListOf<String>()

        fun flush() {
            val v = version ?: return
            val sections = parseReleaseNotes(buffer.joinToString("\n"))
            if (sections.isNotEmpty()) {
                val normV = v.removePrefix("v").removePrefix("V")
                val normCur = currentVersion.removePrefix("v").removePrefix("V")
                entries.add(
                    ChangelogEntry(
                        version = v,
                        date = date,
                        sections = sections,
                        isCurrent = normV == normCur
                    )
                )
            }
            buffer.clear()
        }

        raw.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("## ")) {
                flush()
                val m = VERSION_HEADER.find(trimmed)
                val parsedVer = m?.groupValues?.getOrNull(1)?.trim()
                if (parsedVer != null && !parsedVer.equals("Unreleased", ignoreCase = true)) {
                    version = parsedVer
                    date = m.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
                } else {
                    version = null
                    date = null
                }
            } else if (version != null) {
                buffer.add(rawLine)
            }
        }
        flush()
        return entries
    }

    fun parseReleaseNotes(raw: String): List<ChangelogSection> {
        val sections = mutableListOf<ChangelogSection>()
        var currentTitle: String? = null
        val currentItems = mutableListOf<ChangelogItem>()

        fun flushSection() {
            if (currentItems.isNotEmpty()) {
                sections.add(
                    ChangelogSection(
                        title = currentTitle ?: "What's new",
                        items = currentItems.toList()
                    )
                )
                currentItems.clear()
            }
        }

        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return emptyList()

        cleaned.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("### ") || line.startsWith("## ") || line.startsWith("# ") -> {
                    val heading = cleanMarkdown(line.trimStart('#').trim())
                    if (heading.isNotBlank()) {
                        flushSection()
                        currentTitle = heading
                    }
                }
                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> {
                    val content = line.drop(2).trim()
                    if (content.isNotEmpty()) currentItems.add(parseItem(content))
                }
                else -> currentItems.add(parseItem(line))
            }
        }
        flushSection()
        return sections
    }

    private fun polishSentence(text: String): String {
        val cleaned = cleanMarkdown(text)
        if (cleaned.isEmpty()) return cleaned
        return cleaned.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }

    private fun parseItem(raw: String): ChangelogItem {
        val unlinked = raw.replace(LINK_REGEX, "$1").trim()
        val boldMatch = BOLD_LEAD_REGEX.find(unlinked)
        if (boldMatch != null) {
            return ChangelogItem(
                lead = cleanMarkdown(boldMatch.groupValues[1]),
                body = polishSentence(boldMatch.groupValues[2])
            )
        }
        val boldOnly = BOLD_ONLY_REGEX.find(unlinked)
        if (boldOnly != null) {
            return ChangelogItem(lead = cleanMarkdown(boldOnly.groupValues[1]), body = "")
        }
        return ChangelogItem(lead = null, body = polishSentence(unlinked))
    }

    private fun cleanMarkdown(text: String): String = text
        .replace(LINK_REGEX, "$1")
        .replace("**", "")
        .replace("`", "")
        .trim()

    fun formatReleaseDate(isoDate: String?): String? {
        if (isoDate.isNullOrBlank()) return null
        return runCatching {
            val d = LocalDate.parse(isoDate.trim())
            val today = LocalDate.now()
            val label = when {
                d == today -> "today"
                d == today.minusDays(1) -> "yesterday"
                else -> d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
            }
            "Released $label"
        }.getOrNull()
    }
}

@Composable
private fun sectionTint(title: String): Color {
    val scheme = MaterialTheme.colorScheme
    val sem = batteryColors
    val key = title.lowercase(Locale.ROOT)
    return when {
        key.contains("add") || key.contains("new") || key.contains("highlight") -> sem.charging
        key.contains("fix") || key.contains("reliab") || key.contains("stabil") -> sem.healthy
        key.contains("kept") || key.contains("secur") || key.contains("privac") -> sem.discharging
        key.contains("remov") || key.contains("deprecat") -> sem.caution
        else -> scheme.primary
    }
}

private fun sectionIcon(title: String): ImageVector {
    val key = title.lowercase(Locale.ROOT)
    return when {
        key.contains("add") || key.contains("new") || key.contains("highlight") -> Icons.Rounded.Add
        key.contains("fix") || key.contains("reliab") || key.contains("stabil") -> Icons.Rounded.CheckCircle
        key.contains("kept") || key.contains("secur") || key.contains("privac") -> Icons.Rounded.Shield
        else -> Icons.Rounded.Tune
    }
}

/**
 * Grouped M3 Expressive highlight list used inside the Update & post-update What's New sheets.
 * Pairs tinted semantic icon badges with clean hairline-separated cards and a soft scroll fade.
 */
@Composable
internal fun ChangelogHighlightsList(
    sections: List<ChangelogSection>,
    modifier: Modifier = Modifier,
    maxHeight: androidx.compose.ui.unit.Dp = 276.dp
) {
    val scrollState = rememberScrollState()
    val scheme = MaterialTheme.colorScheme
    val fadeColor = scheme.surfaceContainerLow

    Box(modifier.fillMaxWidth().heightIn(max = maxHeight)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            sections.forEach { section ->
                val accent = sectionTint(section.title)
                val badgeIcon = sectionIcon(section.title)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        Modifier.padding(start = 4.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Text(
                            section.title.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = accent
                        )
                    }
                    section.items.forEachIndexed { idx, item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(groupedItemShape(idx, section.items.size))
                                .background(scheme.surfaceContainer)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                Modifier
                                    .padding(top = 1.dp)
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    badgeIcon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                if (item.lead != null) {
                                    Text(
                                        item.lead,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface
                                    )
                                    if (item.body.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            item.body,
                                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                            color = scheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Text(
                                        item.body,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                        color = scheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (scrollState.canScrollForward) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, fadeColor))
                    )
            )
        }
    }
}

/**
 * Calm, flat sectioned changelog layout (no nested box-in-box clutter):
 * crisp tinted section label + clean bullet rows directly on the parent card surface.
 */
@Composable
fun ChangelogSectionsView(
    sections: List<ChangelogSection>,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        sections.forEach { section ->
            val accent = sectionTint(section.title)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    section.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                section.items.forEach { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.72f))
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            if (item.lead != null) {
                                Text(
                                    item.lead,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (item.body.isNotBlank()) {
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        item.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Text(
                                    item.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean What's New screen: one card per version, every version (including current) can be
 * collapsed cleanly, backed by bundled CHANGELOG.md plus live GitHub release checks.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WhatsNewScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVer = remember { AppUpdater.currentVersion(context) }
    val updateState = AppUpdater.updateState

    val bundledEntries = remember(currentVer) {
        val raw = ChangelogParser.loadBundled(context)
        ChangelogParser.parseChangelog(raw, currentVer)
    }

    val remoteInfo = when (updateState) {
        is UpdateState.Available -> updateState.info
        is UpdateState.Downloading -> updateState.info
        is UpdateState.Ready -> updateState.info
        is UpdateState.Installing -> updateState.info
        is UpdateState.Error -> updateState.info
        else -> null
    }

    val entries = remember(bundledEntries, remoteInfo, currentVer) {
        val normCur = currentVer.removePrefix("v").removePrefix("V")
        val remoteNewer = remoteInfo != null && AppUpdater.isNewer(normCur, remoteInfo.tag)
        if (remoteNewer) {
            val remoteSections = ChangelogParser.parseReleaseNotes(remoteInfo.notes)
                .ifEmpty { listOf(ChangelogSection("What's new", listOf(ChangelogItem(null, "Bug fixes and improvements.")))) }
            val remoteEntry = ChangelogEntry(
                version = remoteInfo.tag,
                date = remoteInfo.publishedDate.ifBlank { null },
                sections = remoteSections,
                isCurrent = false,
                isUpdate = true
            )
            val normRemote = remoteInfo.tag.removePrefix("v").removePrefix("V")
            listOf(remoteEntry) + bundledEntries.filterNot {
                it.version.removePrefix("v").removePrefix("V") == normRemote
            }
        } else {
            bundledEntries
        }
    }

    // EXPAND_AUTO opens the latest version on first visit only; empty string means all collapsed.
    var expandedState by rememberSaveable { mutableStateOf(EXPAND_AUTO) }
    val expandedSet = remember(expandedState, entries) {
        if (expandedState == EXPAND_AUTO) setOfNotNull(entries.firstOrNull()?.version)
        else expandedState.split("\n").filter { it.isNotEmpty() }.toSet()
    }
    fun toggleVersion(ver: String) {
        val next = if (ver in expandedSet) expandedSet - ver else expandedSet + ver
        expandedState = next.joinToString("\n")
    }

    val isChecking = updateState is UpdateState.Checking
    SubScreen(
        title = "Changelog",
        subtitle = "Installed v$currentVer",
        onBack = onBack,
        actions = {
            Box(Modifier.padding(end = 8.dp)) {
                if (isChecking) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    TonalIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Check for updates",
                        onClick = {
                            AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = false)
                        }
                    )
                }
            }
        }
    ) {
        Spacer(Modifier.height(6.dp))
        if (entries.isEmpty()) {
            AppCard {
                Text("No release notes yet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Check GitHub Releases for the latest updates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@SubScreen
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            entries.forEach { entry ->
                VersionChangelogCard(
                    entry = entry,
                    expanded = entry.version in expandedSet,
                    onToggle = { toggleVersion(entry.version) },
                    updateState = if (entry.isUpdate) updateState else null,
                    onUpdateClick = {
                        AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = false)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VersionChangelogCard(
    entry: ChangelogEntry,
    expanded: Boolean,
    onToggle: () -> Unit,
    updateState: UpdateState?,
    onUpdateClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val chevronRot by animateFloatAsState(if (expanded) 180f else 0f, ExpressiveMotion.screenTween(280), label = "ver-chev")
    val dateText = remember(entry.date) { ChangelogParser.formatReleaseDate(entry.date) }
    val totalChanges = remember(entry.sections) { entry.sections.sumOf { it.items.size } }
    val cardBg = if (entry.isUpdate) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.surfaceContainerLow

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(interactionSource = interaction, indication = ripple()) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle()
                }
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        entry.version.removePrefix("v").removePrefix("V"),
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    when {
                        entry.isUpdate -> Pill(
                            text = "New",
                            container = MaterialTheme.colorScheme.primary,
                            content = MaterialTheme.colorScheme.onPrimary
                        )
                        entry.isCurrent -> Pill(
                            text = "Current",
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            content = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                val subtitle = listOfNotNull(
                    dateText ?: if (entry.isUpdate) "Available now" else null,
                    "$totalChanges ${if (totalChanges == 1) "change" else "changes"}"
                ).joinToString(" · ")
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp).rotate(chevronRot)
            )
        }

        if (entry.isUpdate && updateState != null) {
            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                when (updateState) {
                    is UpdateState.Downloading -> {
                        val smoothP = smoothDownloadProgress(updateState.progress)
                        val label = if (updateState.totalBytes > 0L) {
                            "Downloading · ${(smoothP * 100f).roundToInt().coerceIn(0, 100)}% · ${AppUpdater.formatBytes(updateState.downloadedBytes)} / ${AppUpdater.formatBytes(updateState.totalBytes)}"
                        } else {
                            val b = AppUpdater.formatBytes(updateState.downloadedBytes)
                            if (b.isNotEmpty()) "Downloading · $b" else "Downloading…"
                        }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        if (updateState.totalBytes > 0L) {
                            LinearWavyProgressIndicator(
                                progress = { smoothP },
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                amplitude = { 0.85f },
                                wavelength = 28.dp
                            )
                        } else {
                            LinearWavyProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        }
                    }
                    is UpdateState.Installing -> {
                        Text(
                            "Installing…",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                    else -> {
                        PrimaryButton(
                            text = if (updateState is UpdateState.Ready) "Install now" else "Update now",
                            icon = if (updateState is UpdateState.Ready) Icons.Rounded.SystemUpdate else Icons.Rounded.Download,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onUpdateClick
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(ExpressiveMotion.screenTween(300)) + fadeIn(ExpressiveMotion.effectsTween(180)),
            exit = shrinkVertically(ExpressiveMotion.screenTween(220)) + fadeOut(ExpressiveMotion.effectsTween(120))
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
            ) {
                DividerLine()
                Spacer(Modifier.height(14.dp))
                ChangelogSectionsView(sections = entry.sections)
            }
        }
    }
}

/**
 * Post-update What's New bottom sheet shown automatically on the first open after updating,
 * using the same clean, flat ColorOS-Enhancer-inspired layout as the Changelog page.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WhatsNewSheet(
    repo: AppRepo,
    onOpenChangelog: () -> Unit
) {
    val context = LocalContext.current
    val currentVer = remember { AppUpdater.currentVersion(context) }
    val entry = remember(currentVer) {
        val raw = ChangelogParser.loadBundled(context)
        val parsed = ChangelogParser.parseChangelog(raw, currentVer)
        parsed.firstOrNull { it.isCurrent } ?: parsed.firstOrNull()
    }
    if (entry == null) {
        androidx.compose.runtime.LaunchedEffect(currentVer) {
            repo.prefs.lastSeenVersion = currentVer
            AppUpdater.showWhatsNewSheet = false
        }
        return
    }

    val dateText = remember(entry.date) { ChangelogParser.formatReleaseDate(entry.date) }
    val displayVer = entry.version.removePrefix("v").removePrefix("V")
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    fun dismiss() {
        repo.prefs.lastSeenVersion = currentVer
        AppUpdater.showWhatsNewSheet = false
    }

    val sem = batteryColors
    val ctaBg = sem.charging
    val ctaFg = if (ctaBg.luminance() > 0.45f) Color(0xFF002116) else Color.White

    ModalBottomSheet(
        onDismissRequest = ::dismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                sem.healthyContainer,
                                sem.healthyContainer.copy(alpha = 0.80f)
                            )
                        )
                    )
                    .padding(18.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Pill(
                            text = "UPDATED",
                            container = sem.onHealthyContainer.copy(alpha = 0.12f),
                            content = sem.onHealthyContainer,
                            leadingDot = sem.charging
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "What's new in v$displayVer",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = displayFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = sem.onHealthyContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            dateText ?: "Installed v$currentVer",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.onHealthyContainer.copy(alpha = 0.78f)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ExpressiveShapeBadge(
                        shape = PolarShape.Cookie,
                        bgColor = sem.charging.copy(alpha = 0.24f),
                        fgColor = sem.onHealthyContainer,
                        size = 54.dp,
                        icon = Icons.Rounded.AutoAwesome,
                        iconFraction = 0.48f
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            ChangelogHighlightsList(sections = entry.sections, maxHeight = 320.dp)
            Spacer(Modifier.height(16.dp))

            Button(
                onClick = ::dismiss,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(containerColor = ctaBg, contentColor = ctaFg)
            ) {
                Text("Got it", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                SmallTextButton("View full changelog", onClick = {
                    dismiss()
                    onOpenChangelog()
                })
            }
        }
    }
}
