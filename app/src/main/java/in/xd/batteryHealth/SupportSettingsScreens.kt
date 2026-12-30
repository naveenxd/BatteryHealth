package `in`.xd.batteryHealth

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun FeedbackScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    val topics = listOf("Bug or crash", "Wrong reading", "Feature idea", "Design", "Other")
    var topic by rememberSaveable { mutableIntStateOf(0) }
    var message by rememberSaveable { mutableStateOf("") }
    var includeDetails by rememberSaveable { mutableStateOf(true) }
    var showTopics by remember { mutableStateOf(false) }

    SubScreen(title = "Feedback", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        GroupedContainer(1) { _, shape ->
            GroupedActionTile("Topic", shape, value = topics[topic], onClick = { showTopics = true })
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = message, onValueChange = { message = it.take(3500) },
            placeholder = { Text("Describe what happened…") },
            modifier = Modifier.fillMaxWidth().height(140.dp),
            shape = RoundedCornerShape(22.dp)
        )
        Spacer(Modifier.height(10.dp))
        GroupedContainer(1) { _, shape ->
            GroupedToggleTile("Include device snapshot", shape, includeDetails, { includeDetails = it }, subtitle = "Model, Android version & battery readings")
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Open GitHub Issue", modifier = Modifier.fillMaxWidth(), onClick = {
            val url = Sharing.feedbackUrl(context, repo, topics[topic], message, includeDetails)
            if (!Sharing.openUrl(context, url)) {
                Sharing.copy(context, "feedback", Sharing.feedbackText(context, repo, topics[topic], message, includeDetails))
                repo.showNotice("Copied to clipboard")
            }
        })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton("Share text", { runCatching { Sharing.shareText(context, Sharing.feedbackText(context, repo, topics[topic], message, includeDetails)) } }, Modifier.weight(1f))
            TonalButton("Copy", { Sharing.copy(context, "feedback", Sharing.feedbackText(context, repo, topics[topic], message, includeDetails)); repo.showNotice("Copied") }, Modifier.weight(1f))
        }
    }
    if (showTopics) ChoiceDialog("Topic", topics, topic, { topic = it }, { showTopics = false })
}

@Composable
fun DiagnosticsScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    repo.prefsVersion
    repo.uiVersion
    val context = LocalContext.current
    val prefs = repo.prefs
    val scope = rememberCoroutineScope()
    var bundling by remember { mutableStateOf(false) }
    val text = remember(repo.uiVersion) { repo.buildDiagnostics() }

    SubScreen(title = "Diagnostics", subtitle = "${Build.MODEL} · Android ${Build.VERSION.RELEASE}", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Share file", icon = Icons.Rounded.Share, modifier = Modifier.weight(1f), onClick = {
                runCatching { Sharing.shareFile(context, repo.writeDiagnosticsFile(), "text/plain", "Diagnostics") }
            })
            TonalButton("Copy", icon = Icons.Rounded.ContentCopy, modifier = Modifier.weight(1f), onClick = {
                Sharing.copy(context, "diagnostics", text); repo.showNotice("Copied")
            })
        }
        Spacer(Modifier.height(8.dp))
        TonalButton(
            text = if (bundling) "Creating bundle…" else "Export diagnostics + CSV bundle (.zip)",
            icon = Icons.Rounded.Download,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (bundling) return@TonalButton
                scope.launch {
                    bundling = true
                    val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportDiagnosticsBundleZip(context, repo) } }
                    bundling = false
                    res.onSuccess { zip ->
                        runCatching { Sharing.shareFile(context, zip, "application/zip", "Share diagnostics bundle") }
                    }.onFailure { repo.showNotice("Could not create bundle") }
                }
            }
        )
        SectionLabel("Calibration & info")
        GroupedContainer(4) { i, shape ->
            when (i) {
                0 -> GroupedToggleTile("Raw current in µA", shape, prefs.currentMicro, { prefs.currentMicro = it; repo.bump() }, subtitle = "Divide driver value by 1000")
                1 -> GroupedToggleTile("Flip current sign", shape, prefs.currentInverted, { prefs.currentInverted = it; repo.bump() }, subtitle = "Multiply by −1 if charging reads negative")
                2 -> GroupedActionTile("How it's measured", shape, subtitle = "Health methods & weights", icon = Icons.Rounded.Shield, onClick = { open("how") })
                else -> GroupedActionTile("Phone & device info", shape, subtitle = "${Build.MANUFACTURER} ${Build.MODEL}", icon = Icons.Rounded.Smartphone, onClick = { open("settings_info") })
            }
        }
        SectionLabel("Snapshot")
        AppCard(color = MaterialTheme.colorScheme.surfaceContainerLow, padding = PaddingValues(14.dp)) {
            Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVer = remember { AppUpdater.currentVersion(context) }
    val currentCode = remember { AppUpdater.currentVersionCode(context) }
    val updateState = AppUpdater.updateState

    fun triggerUpdateAction() {
        when (updateState) {
            is UpdateState.Available, is UpdateState.Ready, is UpdateState.Downloading, is UpdateState.Installing -> {
                AppUpdater.showSheet = true
            }
            else -> {
                AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = true)
            }
        }
    }

    SubScreen(title = "About", subtitle = "Battery Health & developer", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveShapeBadge(
                    shape = PolarShape.Cookie,
                    bgColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    fgColor = MaterialTheme.colorScheme.primaryContainer,
                    size = 64.dp,
                    icon = Icons.Rounded.Bolt,
                    iconFraction = 0.5f
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Battery Health",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = displayFontFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Version $currentVer ($currentCode)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Honest, local-first battery health and usage monitor reading Android's fuel gauge and power-supply stats directly on-device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f)
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Kotlin", MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), MaterialTheme.colorScheme.onPrimaryContainer)
                Pill("Compose", MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), MaterialTheme.colorScheme.onPrimaryContainer)
                Pill("Local Data", MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }

        SectionLabel("About the app")
        val updateSubtitle = when (val st = updateState) {
            UpdateState.Idle -> "Tap to check GitHub releases"
            UpdateState.Checking -> "Checking GitHub…"
            is UpdateState.UpToDate -> "You're up to date (v${st.currentVersion})"
            is UpdateState.Available -> "${st.info.tag} available · tap to view changelog"
            is UpdateState.Downloading -> {
                if (st.totalBytes > 0L) {
                    "Downloading ${st.info.tag} · ${(st.progress * 100).roundToInt()}% · ${AppUpdater.formatBytes(st.downloadedBytes)} / ${AppUpdater.formatBytes(st.totalBytes)}"
                } else {
                    val b = AppUpdater.formatBytes(st.downloadedBytes)
                    if (b.isNotEmpty()) "Downloading ${st.info.tag} · $b" else "Downloading ${st.info.tag}…"
                }
            }
            is UpdateState.Ready -> "Ready to install ${st.info.tag} · tap to install"
            is UpdateState.Installing -> "Installing ${st.info.tag}…"
            is UpdateState.Error -> "${st.message} · tap to retry"
        }
        val updateValue = when (updateState) {
            UpdateState.Idle -> "Check"
            UpdateState.Checking -> "…"
            is UpdateState.UpToDate -> "Latest"
            is UpdateState.Available -> "View"
            is UpdateState.Downloading -> null
            is UpdateState.Ready -> "Install"
            is UpdateState.Installing -> null
            is UpdateState.Error -> "Retry"
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val isDownloading = updateState is UpdateState.Downloading
            val isInstalling = updateState is UpdateState.Installing
            GroupedActionTile(
                "Updates",
                shape = groupedItemShape(0, 3, openBottom = isDownloading || isInstalling),
                subtitle = updateSubtitle,
                value = updateValue,
                valueColor = if (updateState is UpdateState.Available || updateState is UpdateState.Ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                icon = Icons.Rounded.SystemUpdate,
                iconBg = if (updateState is UpdateState.Available || updateState is UpdateState.Ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                iconTint = if (updateState is UpdateState.Available || updateState is UpdateState.Ready) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = ::triggerUpdateAction
            )
            androidx.compose.animation.AnimatedVisibility(visible = isDownloading || isInstalling) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(groupedItemShape(0, 3, openTop = true))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                ) {
                    if (updateState is UpdateState.Downloading && updateState.totalBytes > 0L) {
                        val smoothP = smoothDownloadProgress(updateState.progress)
                        LinearWavyProgressIndicator(
                            progress = { smoothP },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer,
                            amplitude = { 0.85f },
                            wavelength = 28.dp
                        )
                    } else {
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    }
                }
            }
            GroupedActionTile(
                "Source code",
                shape = groupedItemShape(1, 3),
                subtitle = "github.com/naveenxd/BatteryHealth",
                icon = Icons.Rounded.Code,
                onClick = { Sharing.openUrl(context, "https://github.com/naveenxd/BatteryHealth") }
            )
            GroupedActionTile(
                "Releases",
                shape = groupedItemShape(2, 3),
                subtitle = "Open GitHub releases page",
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = { Sharing.openUrl(context, "https://github.com/naveenxd/BatteryHealth/releases") }
            )
        }

        SectionLabel("About the developer")
        AppCard(padding = PaddingValues(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveShapeBadge(
                    shape = PolarShape.Sunny,
                    bgColor = MaterialTheme.colorScheme.primary,
                    fgColor = MaterialTheme.colorScheme.onPrimary,
                    size = 56.dp,
                    labelText = "N"
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Naveen.xD",
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = displayFontFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Full Stack & Mobile Developer",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Crafting high-performance web apps, native Android applications, and open-source tools with Vue, Flutter, Go, and Python.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        GroupedContainer(2) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    "Portfolio", shape,
                    subtitle = "nxd.devh.in",
                    icon = Icons.Rounded.Language,
                    onClick = { Sharing.openUrl(context, "https://nxd.devh.in") }
                )
                else -> GroupedActionTile(
                    "GitHub", shape,
                    subtitle = "github.com/naveenxd",
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    onClick = { Sharing.openUrl(context, "https://github.com/naveenxd") }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        GroupedContainer(1) { _, shape ->
            GroupedActionTile(
                "Send feedback", shape,
                subtitle = "Report a bug or suggest a feature",
                icon = Icons.Rounded.Feedback,
                onClick = { open("settings_feedback") }
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Battery data stays on your device. Internet is used only when you check GitHub for updates.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

@Composable
fun PhoneInfoScreen(repo: AppRepo, onBack: () -> Unit) {
    val context = LocalContext.current
    SubScreen(title = "Phone & App Info", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        AppHero {
            Text("BATTERY HEALTH", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp)
            Text("v${AppUpdater.currentVersion(context)} (${AppUpdater.currentVersionCode(context)})", style = MaterialTheme.typography.headlineMedium)
            Text("${context.packageName} · Local data · No ads", style = MaterialTheme.typography.bodySmall)
        }
        SectionLabel("Device")
        val rows = listOf(
            "Manufacturer" to Build.MANUFACTURER,
            "Model" to Build.MODEL,
            "Android" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            "Build" to Build.DISPLAY,
            "Security patch" to Build.VERSION.SECURITY_PATCH,
            "ABIs" to Build.SUPPORTED_ABIS.joinToString(", ")
        )
        GroupedContainer(rows.size) { i, shape ->
            GroupedActionTile(rows[i].first, shape, value = rows[i].second.ifBlank { "—" }, showChevron = false)
        }
    }
}
