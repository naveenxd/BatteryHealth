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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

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
                        title = currentTitle ?: "Highlights",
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
                else -> {
                    currentItems.add(parseItem(line))
                }
            }
        }
        flushSection()
        return sections
    }

    private fun parseItem(raw: String): ChangelogItem {
        val unlinked = raw.replace(LINK_REGEX, "$1").trim()
        val boldMatch = BOLD_LEAD_REGEX.find(unlinked)
        if (boldMatch != null) {
            return ChangelogItem(
                lead = cleanMarkdown(boldMatch.groupValues[1]),
                body = cleanMarkdown(boldMatch.groupValues[2])
            )
        }
        val boldOnly = BOLD_ONLY_REGEX.find(unlinked)
        if (boldOnly != null) {
            return ChangelogItem(lead = cleanMarkdown(boldOnly.groupValues[1]), body = "")
        }
        return ChangelogItem(lead = null, body = cleanMarkdown(unlinked))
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

private data class SectionVisual(
    val icon: ImageVector,
    val badgeBg: Color,
    val badgeFg: Color
)

@Composable
private fun sectionVisualFor(title: String): SectionVisual {
    val scheme = MaterialTheme.colorScheme
    val sem = batteryColors
    val key = title.lowercase(Locale.ROOT)
    return when {
        key.contains("add") || key.contains("new") || key.contains("highlight") ->
            SectionVisual(Icons.Rounded.AutoAwesome, scheme.primaryContainer, scheme.onPrimaryContainer)
        key.contains("chang") || key.contains("improv") || key.contains("update") || key.contains("polish") ->
            SectionVisual(Icons.Rounded.Tune, scheme.secondaryContainer, scheme.onSecondaryContainer)
        key.contains("fix") || key.contains("reliab") || key.contains("stabil") ->
            SectionVisual(Icons.Rounded.CheckCircle, sem.healthyContainer, sem.onHealthyContainer)
        key.contains("remov") || key.contains("deprecat") ->
            SectionVisual(Icons.Rounded.RemoveCircleOutline, sem.cautionContainer, sem.onCautionContainer)
        else ->
            SectionVisual(Icons.Rounded.Info, scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
    }
}

/**
 * Reusable sectioned changelog renderer used in both WhatsNewScreen and UpdateBottomSheet:
 * each section gets a tinted icon header, and each change sits on its own grouped row card.
 */
@Composable
fun ChangelogSectionsView(
    sections: List<ChangelogSection>,
    modifier: Modifier = Modifier,
    rowContainer: Color = MaterialTheme.colorScheme.surfaceContainerLow
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        sections.forEach { section ->
            val vis = sectionVisualFor(section.title)
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, end = 2.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(vis.badgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(vis.icon, contentDescription = null, tint = vis.badgeFg, modifier = Modifier.size(15.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        section.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Pill(
                        text = section.items.size.toString(),
                        container = vis.badgeBg,
                        content = vis.badgeFg
                    )
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    section.items.forEachIndexed { idx, item ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(groupedItemShape(idx, section.items.size, outer = 18.dp, inner = 5.dp))
                                .background(rowContainer)
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            if (item.lead != null) {
                                Text(
                                    item.lead,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (item.body.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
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
                                    color = MaterialTheme.colorScheme.onSurface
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
 * Dedicated What's New page accessible anytime from Settings → About → What's new:
 * renders a card per version with release date, status pill, and collapsible older versions.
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
                .ifEmpty { listOf(ChangelogSection("What's new", listOf(ChangelogItem(null, "Bug fixes, stability improvements, and polish.")))) }
            val remoteEntry = ChangelogEntry(
                version = remoteInfo.tag,
                date = null,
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

    var expandedVersions by rememberSaveable {
        mutableStateOf(entries.firstOrNull()?.version ?: "")
    }
    val expandedSet = remember(expandedVersions) {
        expandedVersions.split("\n").filter { it.isNotEmpty() }.toSet()
    }
    fun toggleVersion(ver: String) {
        val next = if (ver in expandedSet) expandedSet - ver else expandedSet + ver
        expandedVersions = next.joinToString("\n")
    }

    val isChecking = updateState is UpdateState.Checking
    SubScreen(
        title = "What's new",
        subtitle = "Installed v$currentVer",
        onBack = onBack,
        actions = {
            Box(Modifier.padding(end = 8.dp)) {
                TonalIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Check for updates",
                    onClick = {
                        if (!isChecking) {
                            AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = false)
                        }
                    }
                )
            }
        }
    ) {
        Spacer(Modifier.height(6.dp))
        if (entries.isEmpty()) {
            AppCard {
                Text("No release notes available", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Check GitHub Releases for the latest changes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@SubScreen
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            entries.forEachIndexed { idx, entry ->
                val isOpen = entry.version in expandedSet || (expandedSet.isEmpty() && idx == 0)
                VersionChangelogCard(
                    entry = entry,
                    expanded = isOpen,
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
    val chevronRot by animateFloatAsState(if (expanded) 180f else 0f, ExpressiveMotion.screenTween(300), label = "ver-chev")
    val dateText = remember(entry.date) { ChangelogParser.formatReleaseDate(entry.date) }
    val totalChanges = remember(entry.sections) { entry.sections.sumOf { it.items.size } }
    val isHighlighted = entry.isUpdate || entry.isCurrent
    val cardBg = if (entry.isUpdate) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    else MaterialTheme.colorScheme.surfaceContainerLow

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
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
                        "Version ${entry.version.removePrefix("v").removePrefix("V")}",
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansDisplay),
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
                            container = MaterialTheme.colorScheme.primaryContainer,
                            content = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                val subtitle = listOfNotNull(
                    dateText ?: if (entry.isUpdate) "Available on GitHub" else null,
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
                tint = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp).rotate(chevronRot)
            )
        }

        if (entry.isUpdate && updateState != null) {
            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                when (updateState) {
                    is UpdateState.Downloading -> {
                        Text(
                            "Downloading · ${(updateState.progress * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearWavyProgressIndicator(
                            progress = { updateState.progress },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            amplitude = { 0.85f },
                            wavelength = 28.dp
                        )
                    }
                    is UpdateState.Installing -> {
                        Text(
                            "Installing update…",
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
            enter = expandVertically(ExpressiveMotion.screenTween(340)) + fadeIn(ExpressiveMotion.effectsTween(200)),
            exit = shrinkVertically(ExpressiveMotion.screenTween(240)) + fadeOut(ExpressiveMotion.effectsTween(140))
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 16.dp)
            ) {
                DividerLine()
                Spacer(Modifier.height(12.dp))
                ChangelogSectionsView(
                    sections = entry.sections,
                    rowContainer = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
    }
}
