package `in`.xd.batteryHealth

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun MaintenanceScreen(repo: AppRepo, onBack: () -> Unit) {
    repo.prefsVersion
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = repo.prefs
    var pending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showResetAll by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<JSONObject, BackupSummary>?>(null) }
    var dataBusy by remember { mutableStateOf(false) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dataBusy = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val json = BackupManager.exportJson(context, repo)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open file for writing.")
                }
            }
            dataBusy = false
            res.onSuccess {
                prefs.lastBackupMs = System.currentTimeMillis()
                repo.notifyPrefs()
                repo.showNotice("Backup saved")
            }
                .onFailure { repo.showNotice(it.message ?: "Could not save backup") }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dataBusy = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Could not read file.")
                    BackupManager.inspectJson(text).getOrThrow()
                }
            }
            dataBusy = false
            res.onSuccess { pendingRestore = it }
                .onFailure { repo.showNotice(it.message ?: "Invalid backup file") }
        }
    }

    val actions: List<Triple<String, String, () -> Unit>> = listOf(
        Triple("Clear full-charge readings", "${repo.readings.size} saved") { prefs.readings = ""; repo.reloadFromPrefs(); repo.showNotice("Readings cleared") },
        Triple("Clear charge sessions", "${repo.sessions.size} saved") { repo.clearSessionsOnly(); repo.showNotice("Sessions cleared") },
        Triple("Clear discharge history", "${repo.discharges.size} saved") {
            prefs.discharges = "[]"; prefs.activeDischarge = null; prefs.lastDischarge = null
            prefs.dischargePoints = "[]"; prefs.lastDischargePoints = "[]"; prefs.timelinePoints = "[]"
            repo.reloadFromPrefs(); repo.showNotice("History cleared")
        },
        Triple("Clear test results", "${repo.capResults.size + repo.lifeResults.size} saved") {
            prefs.capResults = "[]"; prefs.capRun = null; prefs.lifeResults = "[]"; prefs.lifeStart = 0L; prefs.brightSaved = false
            repo.reloadFromPrefs(); repo.showNotice("Tests cleared")
        },
        Triple("Clear overnight data", Calc.plural(repo.nights.size, "night")) {
            prefs.nights = "[]"; prefs.nightCand = null; prefs.drainStart = 0L
            repo.reloadFromPrefs(); repo.showNotice("Overnight cleared")
        },
        Triple("Clear share cache", "Temp images & logs") {
            java.io.File(context.cacheDir, "share").listFiles()?.forEach { it.delete() }
            prefs.diagLog = ""; repo.showNotice("Cache cleared")
        }
    )

    SubScreen(title = "Maintenance & Data", subtitle = "Backup, export CSV & reset", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        SectionLabel("Backup & export")
        GroupedContainer(6) { i, shape ->
            when (i) {
                0 -> GroupedActionTile(
                    title = "Save JSON backup",
                    shape = shape,
                    subtitle = if (prefs.lastBackupMs > 0L) "Last saved ${Calc.fmtRelativeDayTime(prefs.lastBackupMs)}"
                    else "Never backed up · logs, readings & prefs",
                    value = if (dataBusy) "Busy…" else "Save",
                    icon = Icons.Rounded.Save,
                    onClick = {
                        if (!dataBusy) runCatching { saveBackupLauncher.launch(BackupManager.defaultBackupFilename()) }
                    }
                )
                1 -> GroupedActionTile(
                    title = "Restore JSON backup",
                    shape = shape,
                    subtitle = "Replaces saved logs with a backup file",
                    value = "Open",
                    icon = Icons.Rounded.Download,
                    onClick = {
                        if (!dataBusy) runCatching { openBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }
                    }
                )
                2 -> GroupedActionTile(
                    title = "Export charges CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.sessions.size, "saved charge")} with tags & power",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.sessions.isEmpty()) {
                            repo.showNotice("No charge sessions to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportSessionsCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export charge sessions") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
                3 -> GroupedActionTile(
                    title = "Export discharges CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.discharges.size, "saved discharge")} & drain rates",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.discharges.isEmpty()) {
                            repo.showNotice("No discharge sessions to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportDischargesCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export discharge history") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
                4 -> GroupedActionTile(
                    title = "Export overnight CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.nights.size, "saved night")} & deep sleep",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.nights.isEmpty()) {
                            repo.showNotice("No overnight records to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportNightsCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export overnight drain") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
                else -> GroupedActionTile(
                    title = "Export readings CSV",
                    shape = shape,
                    subtitle = "${Calc.plural(repo.readings.size, "saved full-charge reading")}",
                    value = "Share",
                    icon = Icons.Rounded.TableChart,
                    onClick = {
                        if (repo.readings.isEmpty()) {
                            repo.showNotice("No full-charge readings to export yet")
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { BackupManager.exportReadingsCsv(context, repo) } }
                                res.onSuccess { file ->
                                    runCatching { Sharing.shareFile(context, file, "text/csv", "Export health readings") }
                                }.onFailure { repo.showNotice("Could not create CSV") }
                            }
                        }
                    }
                )
            }
        }
        SectionLabel("Cleanup & reset")
        GroupedContainer(actions.size + 2) { i, shape ->
            when {
                i < actions.size -> {
                    val (t, s, a) = actions[i]
                    GroupedActionTile(t, shape, subtitle = s, onClick = { pending = t to a })
                }
                i == actions.size -> GroupedActionTile("Run setup again", shape, subtitle = "Replays welcome flow; keeps data", onClick = { prefs.setupDone = false; prefs.setupStep = 0; repo.notifyPrefs() })
                else -> GroupedActionTile("Reset all data", shape, subtitle = "Wipes history, readings & alerts", valueColor = MaterialTheme.colorScheme.error, onClick = { showResetAll = true })
            }
        }
    }
    if (pendingRestore != null) {
        val (root, summary) = pendingRestore!!
        val whenLabel = if (summary.exportedAt > 0L) " from ${Calc.fmtDateTime(summary.exportedAt)}" else ""
        AlertDialog(
            onDismissRequest = { pendingRestore = null }, shape = RoundedCornerShape(32.dp),
            title = { Text("Restore backup?") },
            text = { Text("Restores ${summary.shortLabel()}$whenLabel. Current saved logs will be replaced.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        dataBusy = true
                        val res = BackupManager.restoreJson(context, repo, root)
                        dataBusy = false
                        res.onSuccess { repo.showNotice("Restored ${it.shortLabel()}") }
                            .onFailure { repo.showNotice(it.message ?: "Restore failed") }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pending = null }, shape = RoundedCornerShape(32.dp),
            title = { Text(pending!!.first) }, text = { Text("This cannot be undone.") },
            confirmButton = { TextButton(onClick = { val a = pending!!.second; pending = null; a() }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
        )
    }
    if (showResetAll) {
        AlertDialog(
            onDismissRequest = { showResetAll = false }, shape = RoundedCornerShape(32.dp),
            title = { Text("Reset all data?") }, text = { Text("Clears all logged sessions, readings, tests and alerts.") },
            confirmButton = { TextButton(onClick = { repo.resetAllData(false); showResetAll = false; repo.showNotice("All data reset") }) { Text("Reset", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { showResetAll = false }) { Text("Cancel") } }
        )
    }
}
