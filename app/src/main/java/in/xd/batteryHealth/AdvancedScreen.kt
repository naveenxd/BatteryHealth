package `in`.xd.batteryHealth

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdvancedScreen(repo: AppRepo, onBack: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stats = repo.advancedStats
    val usage = UsageReader.hasAccess(context)
    var dumpOk by remember { mutableStateOf<Boolean?>(null) }
    var checking by remember { mutableStateOf(false) }
    var fileBusy by remember { mutableStateOf(false) }
    var nonce by remember { mutableIntStateOf(0) }
    var requestVersion by remember { mutableIntStateOf(0) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        requestVersion++
        scope.launch {
            fileBusy = true
            val result = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("Empty") }
            }
            fileBusy = false
            result.onSuccess { repo.showNotice(repo.parseAdvanced(it, "Imported file")) }
                .onFailure { repo.showNotice("Pick a valid batterystats checkin file.") }
        }
    }

    LaunchedEffect(nonce) {
        if (checking) return@LaunchedEffect
        val version = ++requestVersion
        checking = true
        val res = withContext(Dispatchers.IO) { AdbAccess.fetchCheckin() }
        checking = false
        if (version != requestVersion) return@LaunchedEffect
        res.onSuccess {
            dumpOk = true
            val msg = repo.parseAdvanced(it, "Live via ADB")
            if (nonce > 0) repo.showNotice(msg)
        }.onFailure {
            dumpOk = false
            if (nonce > 0) repo.showNotice(it.message ?: AdbAccess.DEFAULT_DENIAL)
        }
    }

    SubScreen(title = "Advanced Mode", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        val liveOn = dumpOk == true
        AppHero(
            container = if (liveOn) batteryColors.healthyContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (liveOn) batteryColors.onHealthyContainer else MaterialTheme.colorScheme.onSurface
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when { liveOn -> "ON · LIVE"; stats != null -> "IMPORTED"; else -> "OPTIONAL" },
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.weight(1f)
                )
                if (checking) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                } else {
                    Pill(if (liveOn) "Active" else if (stats != null) "Loaded" else "Off")
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    liveOn -> "Reading live battery stats"
                    stats != null -> "${stats.apps.size} apps from ${stats.source}"
                    else -> "Per-app drain & wakelocks"
                },
                style = MaterialTheme.typography.headlineSmall
            )
            Text("Everything stays strictly on your phone.", style = MaterialTheme.typography.bodySmall)
            if (stats != null) {
                Spacer(Modifier.height(10.dp))
                TonalButton("Open Top Battery Use", { open("battery_use") }, Modifier.fillMaxWidth())
            }
        }

        SectionLabel("One-time ADB permission")
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.Terminal)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Grant once via computer", style = MaterialTheme.typography.titleSmall)
                    Text("No root or persistent server needed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            CommandBlock(AdbAccess.COMMAND)
            Spacer(Modifier.height(8.dp))
            Text(
                "Tip: On realme / OPPO / OnePlus, enable \"Disable permission monitoring\" in Developer options first. On Xiaomi / HyperOS, enable \"USB debugging (Security settings)\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                if (checking) "Checking…" else if (liveOn) "Refresh live stats" else "Check access",
                enabled = !checking,
                modifier = Modifier.fillMaxWidth(),
                onClick = { nonce++ }
            )
        }

        SectionLabel("Import stats file")
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.Download)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("battery-stats.txt", style = MaterialTheme.typography.titleSmall)
                    Text("Save dumpsys output and pick it here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            CommandBlock("adb shell dumpsys batterystats --checkin > battery-stats.txt")
            Spacer(Modifier.height(10.dp))
            TonalButton(if (fileBusy) "Reading…" else "Choose stats file", enabled = !fileBusy, modifier = Modifier.fillMaxWidth(), onClick = {
                runCatching { filePicker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
            })
        }

        SectionLabel("Screen time")
        GroupedContainer(1) { _, shape ->
            GroupedActionTile(
                "Usage access", shape,
                subtitle = if (usage) "Exact per-app screen time active" else "Tap to enable",
                value = if (usage) "On" else "Off",
                icon = Icons.Rounded.Schedule,
                onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            )
        }
        Spacer(Modifier.height(8.dp))
        GroupedContainer(1) { _, shape ->
            GroupedActionTile("Local data only", shape, subtitle = "No accounts or telemetry. Internet only for GitHub update checks.", icon = Icons.Rounded.Shield, showChevron = false)
        }
    }
}

@Composable
private fun CommandBlock(text: String) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(12.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.horizontalScroll(rememberScrollState())
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SmallTextButton("Copy", onClick = { Sharing.copy(ctx, "adb", text) })
        }
    }
}
