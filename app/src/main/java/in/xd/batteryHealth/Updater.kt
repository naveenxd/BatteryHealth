package `in`.xd.batteryHealth

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

data class ReleaseInfo(
    val tag: String,
    val name: String,
    val notes: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val htmlUrl: String,
    val publishedDate: String = ""
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val currentVersion: String) : UpdateState()
    data class Available(val info: ReleaseInfo) : UpdateState()
    data class Downloading(val info: ReleaseInfo, val progress: Float) : UpdateState()
    data class Ready(val info: ReleaseInfo, val file: File) : UpdateState()
    data class Installing(val info: ReleaseInfo, val file: File) : UpdateState()
    data class Error(val message: String, val info: ReleaseInfo? = null, val file: File? = null) : UpdateState()
}

object AppUpdater {
    private const val LATEST_API = "https://api.github.com/repos/naveenxd/BatteryHealth/releases/latest"
    private const val OPEN_CHECK_DEBOUNCE_MS = 3_000L

    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
    var showSheet by mutableStateOf(false)
    var showWhatsNewSheet by mutableStateOf(false)
    var pendingForceSheet by mutableStateOf(false)
    var lastCheckedInfo: ReleaseInfo? = null
        private set
    private var lastCheckAttemptMs = 0L

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    fun currentVersionCode(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    }.getOrDefault(0L)

    fun formatBytes(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    /** Returns true when [remote] is strictly newer than [local] (semver x.y.z comparison). */
    fun isNewer(local: String, remote: String): Boolean {
        val a = local.removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val b = remote.removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (bv != av) return bv > av
        }
        return false
    }

    /** Checks for updates every time the app opens, notifies once per new tag, and opens the sheet. */
    suspend fun checkOnOpen(context: Context, prefs: Prefs, forceSheet: Boolean = false) {
        if (!prefs.setupDone) return
        val now = System.currentTimeMillis()
        if (updateState is UpdateState.Checking ||
            updateState is UpdateState.Downloading ||
            updateState is UpdateState.Installing
        ) return
        val shouldForce = forceSheet || pendingForceSheet
        if (!shouldForce && now - lastCheckAttemptMs < OPEN_CHECK_DEBOUNCE_MS) return
        pendingForceSheet = false
        lastCheckAttemptMs = now
        prefs.lastUpdateCheckMs = now
        val result = checkForUpdate(context)
        if (result is UpdateState.Available) {
            updateState = result
            lastCheckedInfo = result.info
            if (result.info.tag != prefs.notifiedUpdateTag) {
                prefs.notifiedUpdateTag = result.info.tag
                Notifications.updateAvailable(context, result.info)
            }
            if (shouldForce || result.info.tag != prefs.dismissedUpdateTag) {
                showSheet = true
            }
        } else if (result is UpdateState.UpToDate) {
            updateState = result
        }
    }

    private fun parseReleaseJson(context: Context, body: String): UpdateState {
        val json = JSONObject(body)
        val tag = json.optString("tag_name").trim()
        if (tag.isBlank()) return UpdateState.Error("Release tag missing.")
        val local = currentVersion(context)
        if (!isNewer(local, tag)) {
            return UpdateState.UpToDate(local)
        }
        val assets = json.optJSONArray("assets")
        var chosenName = ""
        var chosenUrl = ""
        var chosenSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                if (!name.endsWith(".apk", ignoreCase = true) || url.isBlank()) continue
                if (chosenUrl.isBlank() || name.contains("arm64", ignoreCase = true)) {
                    chosenName = name
                    chosenUrl = url
                    chosenSize = asset.optLong("size", 0L)
                    if (name.contains("arm64", ignoreCase = true)) break
                }
            }
        }
        if (chosenUrl.isBlank()) {
            return UpdateState.Error("Release $tag has no APK attached yet.")
        }
        val info = ReleaseInfo(
            tag = tag,
            name = json.optString("name").ifBlank { tag },
            notes = json.optString("body").trim(),
            assetName = chosenName.replace(Regex("[^A-Za-z0-9._-]"), "_"),
            downloadUrl = chosenUrl,
            sizeBytes = chosenSize,
            htmlUrl = json.optString("html_url").ifBlank { "https://github.com/naveenxd/BatteryHealth/releases" },
            publishedDate = json.optString("published_at").take(10)
        )
        lastCheckedInfo = info
        return UpdateState.Available(info)
    }

    suspend fun checkForUpdate(context: Context): UpdateState = withContext(Dispatchers.IO) {
        val prefs = AppRepo.get(context).prefs
        runCatching {
            val conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BatteryHealth/${currentVersion(context)}")
                if (prefs.updateEtag.isNotBlank() && prefs.updateCachedJson.isNotBlank()) {
                    setRequestProperty("If-None-Match", prefs.updateEtag)
                }
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && prefs.updateCachedJson.isNotBlank()) {
                conn.disconnect()
                return@withContext parseReleaseJson(context, prefs.updateCachedJson)
            }
            if (code !in 200..299) {
                conn.disconnect()
                return@withContext UpdateState.Error(if (code == 404) "No releases published yet." else "GitHub returned HTTP $code.")
            }
            val etag = conn.getHeaderField("ETag")?.trim().orEmpty()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            if (etag.isNotBlank()) {
                prefs.updateEtag = etag
                prefs.updateCachedJson = body
            }
            parseReleaseJson(context, body)
        }.getOrElse { err ->
            UpdateState.Error(err.localizedMessage ?: "Couldn't reach GitHub.")
        }
    }

    suspend fun downloadApk(
        context: Context,
        info: ReleaseInfo,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, info.assetName.ifBlank { "update.apk" })
        runCatching {
            val conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "BatteryHealth/${currentVersion(context)}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Download failed (HTTP $code).")
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: info.sizeBytes
            conn.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var readTotal = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        readTotal += n
                        if (total > 0L) {
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 40L || readTotal >= total) {
                                lastReport = now
                                val frac = (readTotal.toFloat() / total).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) {
                                    onProgress(frac)
                                }
                            }
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()
            if (target.length() < 100_000L) {
                target.delete()
                throw IllegalStateException("Downloaded APK is incomplete.")
            }
            target
        }.onFailure {
            target.delete()
        }
    }

    /**
     * Installs via PackageInstaller Session API with USER_ACTION_NOT_REQUIRED so Android 12+
     * updates the app directly without a confirmation prompt once this app is the installer of record.
     * Falls back seamlessly to the system prompt (STATUS_PENDING_USER_ACTION) or ACTION_VIEW if required.
     */
    suspend fun installApk(context: Context, info: ReleaseInfo, file: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            return false
        }
        val sessionOk = withContext(Dispatchers.IO) {
            runCatching {
                val pi = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                    setSize(file.length())
                }
                val sessionId = pi.createSession(params)
                pi.openSession(sessionId).use { session ->
                    file.inputStream().use { input ->
                        session.openWrite("base.apk", 0, file.length()).use { out ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                            session.fsync(out)
                        }
                    }
                    val receiverIntent = Intent(context, UpdateInstallReceiver::class.java)
                        .setPackage(context.packageName)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    val sender = PendingIntent.getBroadcast(context, sessionId, receiverIntent, flags).intentSender
                    session.commit(sender)
                }
                true
            }.onFailure { err ->
                AppRepo.get(context).diag("PackageInstaller session failed: ${err.message}")
            }.getOrDefault(false)
        }
        if (sessionOk) {
            withContext(Dispatchers.Main) {
                updateState = UpdateState.Installing(info, file)
            }
            return true
        }
        // Fallback to classic system installer intent
        return withContext(Dispatchers.Main) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }

    fun triggerAction(
        context: Context,
        repo: AppRepo,
        scope: kotlinx.coroutines.CoroutineScope,
        openSheetOnAvailable: Boolean = true
    ) {
        when (val st = updateState) {
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
            is UpdateState.Available -> {
                val info = st.info
                updateState = UpdateState.Downloading(info, 0f)
                scope.launch {
                    val res = downloadApk(context, info) { p ->
                        updateState = UpdateState.Downloading(info, p)
                    }
                    res.onSuccess { file ->
                        updateState = UpdateState.Ready(info, file)
                        val launched = installApk(context, info, file)
                        if (!launched) {
                            updateState = UpdateState.Ready(info, file)
                            repo.showNotice("Allow installing updates, then tap Install now.")
                        }
                    }.onFailure { err ->
                        updateState = UpdateState.Error(err.localizedMessage ?: "Download failed.", info = info)
                    }
                }
            }
            is UpdateState.Ready -> {
                val info = st.info
                val file = st.file
                if (!file.exists()) {
                    updateState = UpdateState.Available(info)
                    triggerAction(context, repo, scope, openSheetOnAvailable)
                    return
                }
                scope.launch {
                    val launched = installApk(context, info, file)
                    if (!launched) {
                        updateState = UpdateState.Ready(info, file)
                        repo.showNotice("Allow installing updates, then tap Install now.")
                    }
                }
            }
            is UpdateState.Error -> {
                if (st.file != null && st.file.exists() && st.info != null) {
                    updateState = UpdateState.Ready(st.info, st.file)
                    triggerAction(context, repo, scope, openSheetOnAvailable)
                } else if (st.info != null) {
                    updateState = UpdateState.Available(st.info)
                    triggerAction(context, repo, scope, openSheetOnAvailable)
                } else {
                    updateState = UpdateState.Checking
                    scope.launch {
                        val result = checkForUpdate(context)
                        updateState = result
                        if (result is UpdateState.Available) {
                            if (result.info.tag != repo.prefs.notifiedUpdateTag) {
                                repo.prefs.notifiedUpdateTag = result.info.tag
                                Notifications.updateAvailable(context, result.info)
                            }
                            if (openSheetOnAvailable) showSheet = true
                        }
                    }
                }
            }
            else -> {
                updateState = UpdateState.Checking
                scope.launch {
                    val result = checkForUpdate(context)
                    updateState = result
                    if (result is UpdateState.Available) {
                        if (result.info.tag != repo.prefs.notifiedUpdateTag) {
                            repo.prefs.notifiedUpdateTag = result.info.tag
                            Notifications.updateAvailable(context, result.info)
                        }
                        if (openSheetOnAvailable) showSheet = true
                    }
                }
            }
        }
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val repo = AppRepo.get(context)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }
                        .onFailure { repo.diag("confirm install launch failed: ${it.message}") }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                AppUpdater.updateState = UpdateState.Idle
                AppUpdater.showSheet = false
                repo.diag("in-app update installed silently")
                repo.showNotice("Updated successfully!")
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                val prev = AppUpdater.updateState
                val info = when (prev) {
                    is UpdateState.Installing -> prev.info
                    is UpdateState.Ready -> prev.info
                    else -> AppUpdater.lastCheckedInfo
                }
                val file = (prev as? UpdateState.Installing)?.file ?: (prev as? UpdateState.Ready)?.file
                AppUpdater.updateState = if (info != null && file != null && file.exists()) {
                    UpdateState.Ready(info, file)
                } else if (info != null) {
                    UpdateState.Available(info)
                } else {
                    UpdateState.Idle
                }
                repo.showNotice("Update cancelled")
            }
            else -> {
                val prev = AppUpdater.updateState
                val info = (prev as? UpdateState.Installing)?.info ?: AppUpdater.lastCheckedInfo
                val file = (prev as? UpdateState.Installing)?.file
                repo.diag("in-app update failed ($status): ${message ?: "unknown"}")
                AppUpdater.updateState = UpdateState.Error(
                    message = message?.takeIf { it.isNotBlank() } ?: "Install failed (code $status).",
                    info = info,
                    file = file?.takeIf { it.exists() }
                )
            }
        }
    }
}

/** Smoothly interpolates download progress updates so wavy progress bars glide instead of jumping. */
@Composable
fun smoothDownloadProgress(target: Float): Float {
    val animated by animateFloatAsState(
        targetValue = target.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
        label = "smooth-dl-progress"
    )
    return animated
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateBottomSheet(repo: AppRepo, onOpenChangelog: (() -> Unit)? = null) {
    val st = AppUpdater.updateState
    val info = when (st) {
        is UpdateState.Available -> st.info
        is UpdateState.Downloading -> st.info
        is UpdateState.Ready -> st.info
        is UpdateState.Installing -> st.info
        is UpdateState.Error -> st.info
        else -> null
    } ?: AppUpdater.lastCheckedInfo ?: return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localVer = remember { AppUpdater.currentVersion(context) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val isBusy = st is UpdateState.Downloading || st is UpdateState.Installing
    val releaseDateText = remember(info.publishedDate) { ChangelogParser.formatReleaseDate(info.publishedDate) }
    val sizeText = remember(info.sizeBytes) { AppUpdater.formatBytes(info.sizeBytes) }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isBusy) AppUpdater.showSheet = false
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveShapeBadge(
                    shape = PolarShape.Cookie,
                    bgColor = MaterialTheme.colorScheme.primaryContainer,
                    fgColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 48.dp,
                    icon = Icons.Rounded.SystemUpdate,
                    iconFraction = 0.48f
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Update available",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = GoogleSansDisplay),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    val meta = listOfNotNull(releaseDateText, sizeText.takeIf { it.isNotEmpty() }).joinToString(" · ")
                    Text(
                        meta.ifBlank { "Ready to download" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .clip(PillShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "v$localVer",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                )
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    info.tag,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(16.dp))

            // Clean single-surface sectioned changelog (matches What's new page)
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "What's new",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                if (onOpenChangelog != null && !isBusy) {
                    SmallTextButton("Full changelog", onClick = {
                        AppUpdater.showSheet = false
                        onOpenChangelog()
                    })
                }
            }
            val parsedSections = remember(info.notes) {
                ChangelogParser.parseReleaseNotes(info.notes)
                    .ifEmpty {
                        listOf(ChangelogSection("Highlights", listOf(ChangelogItem(null, "Bug fixes and improvements."))))
                    }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                ChangelogSectionsView(sections = parsedSections)
            }

            // Smooth animated progress / error status area
            val smoothProgress = smoothDownloadProgress(
                target = if (st is UpdateState.Downloading) st.progress else 0f
            )
            val displayPct = (smoothProgress * 100f).roundToInt().coerceIn(0, 100)
            AnimatedVisibility(visible = st is UpdateState.Downloading || st is UpdateState.Installing) {
                Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    val text = when (st) {
                        is UpdateState.Downloading -> "Downloading update · $displayPct%"
                        is UpdateState.Installing -> "Installing update…"
                        else -> ""
                    }
                    Text(
                        text,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    if (st is UpdateState.Downloading) {
                        LinearWavyProgressIndicator(
                            progress = { smoothProgress },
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
            AnimatedVisibility(visible = st is UpdateState.Error) {
                if (st is UpdateState.Error) {
                    Text(
                        st.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 10.dp, start = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TonalButton(
                    text = "Later",
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                    onClick = { AppUpdater.showSheet = false }
                )
                val primaryLabel = when (st) {
                    is UpdateState.Downloading -> "$displayPct%"
                    is UpdateState.Installing -> "Installing…"
                    is UpdateState.Ready -> "Install now"
                    is UpdateState.Error -> "Retry"
                    else -> "Update now"
                }
                PrimaryButton(
                    text = primaryLabel,
                    enabled = !isBusy,
                    icon = if (st is UpdateState.Ready) Icons.Rounded.SystemUpdate else Icons.Rounded.Download,
                    modifier = Modifier.weight(1.35f),
                    onClick = {
                        AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = true)
                    }
                )
            }
            if (!isBusy) {
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Direct self-update",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    SmallTextButton("Skip this version", onClick = {
                        repo.prefs.dismissedUpdateTag = info.tag
                        AppUpdater.showSheet = false
                    })
                }
            }
        }
    }
}
