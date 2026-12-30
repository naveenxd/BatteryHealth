package `in`.xd.batteryHealth

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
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
    data class Downloading(
        val info: ReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = info.sizeBytes
    ) : UpdateState()
    data class Ready(val info: ReleaseInfo, val file: File) : UpdateState()
    data class Installing(
        val info: ReleaseInfo,
        val file: File,
        val startedAtMs: Long = System.currentTimeMillis()
    ) : UpdateState()
    data class Error(val message: String, val info: ReleaseInfo? = null, val file: File? = null) : UpdateState()
}

internal object UpdaterLogic {
    fun parseContentRangeTotal(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val totalPart = header.substringAfter('/', "").trim()
        return if (totalPart == "*" || totalPart.isEmpty()) -1L else totalPart.toLongOrNull() ?: -1L
    }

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

    /** Returns true if the update sheet should auto-open for [remoteTag] given the user's [skippedTag]. */
    fun shouldAutoShowSheet(
        localVersion: String,
        remoteTag: String,
        skippedTag: String,
        forceSheet: Boolean
    ): Boolean {
        if (!isNewer(localVersion, remoteTag)) return false
        if (forceSheet) return true
        val normRemote = remoteTag.trim().removePrefix("v").removePrefix("V")
        val normSkipped = skippedTag.trim().removePrefix("v").removePrefix("V")
        return normRemote.isNotEmpty() && !normRemote.equals(normSkipped, ignoreCase = true)
    }
}

object AppUpdater {
    private const val LATEST_API = "https://api.github.com/repos/naveenxd/BatteryHealth/releases/latest"
    private const val OPEN_CHECK_DEBOUNCE_MS = 3_000L
    private const val INSTALL_STUCK_TIMEOUT_MS = 10_000L
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val downloadToken = AtomicLong(0L)
    private var activeDownloadJob: Job? = null
    @Volatile
    private var activeConn: HttpURLConnection? = null

    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
    var showSheet by mutableStateOf(false)
    var showWhatsNewSheet by mutableStateOf(false)
    var pendingForceSheet by mutableStateOf(false)
    @Volatile
    var lastCheckedInfo: ReleaseInfo? = null
        private set
    private var lastCheckAttemptMs = 0L

    /** Recovers automatically if the user dismissed the system installer or an OEM ROM dropped the callback. */
    fun onHostResume() {
        val st = updateState
        if (st is UpdateState.Installing && System.currentTimeMillis() - st.startedAtMs >= INSTALL_STUCK_TIMEOUT_MS) {
            updateState = if (st.file.exists()) UpdateState.Ready(st.info, st.file)
            else UpdateState.Available(st.info)
        }
    }

    internal fun parseContentRangeTotal(header: String?): Long =
        UpdaterLogic.parseContentRangeTotal(header)

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    fun currentVersionCode(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    }.getOrDefault(0L)

    fun formatBytes(bytes: Long): String = UpdaterLogic.formatBytes(bytes)

    /** Returns true when [remote] is strictly newer than [local] (semver x.y.z comparison). */
    fun isNewer(local: String, remote: String): Boolean = UpdaterLogic.isNewer(local, remote)

    private fun cachedAvailableInfo(context: Context, prefs: Prefs): ReleaseInfo? {
        val local = currentVersion(context)
        lastCheckedInfo?.takeIf { isNewer(local, it.tag) }?.let { return it }
        if (prefs.updateCachedJson.isBlank()) return null
        val parsed = runCatching { parseReleaseJson(context, prefs.updateCachedJson) }.getOrNull()
        return (parsed as? UpdateState.Available)?.info?.takeIf { isNewer(local, it.tag) }
    }

    private fun presentAvailable(
        context: Context,
        prefs: Prefs,
        info: ReleaseInfo,
        forceSheet: Boolean,
        notify: Boolean
    ) {
        val cur = updateState
        val keepReady = cur is UpdateState.Ready && cur.info.tag == info.tag && cur.file.exists()
        if (!keepReady) {
            updateState = UpdateState.Available(info)
        }
        lastCheckedInfo = info
        if (notify && info.tag != prefs.notifiedUpdateTag) {
            prefs.notifiedUpdateTag = info.tag
            Notifications.updateAvailable(context, info)
        }
        if (UpdaterLogic.shouldAutoShowSheet(currentVersion(context), info.tag, prefs.dismissedUpdateTag, forceSheet)) {
            showSheet = true
        }
    }

    /** Checks for updates every time the app opens, notifies once per new tag, and opens the sheet unless skipped. */
    suspend fun checkOnOpen(context: Context, prefs: Prefs, forceSheet: Boolean = false) {
        if (!prefs.setupDone) return
        val now = System.currentTimeMillis()
        if (updateState is UpdateState.Checking ||
            updateState is UpdateState.Downloading ||
            updateState is UpdateState.Installing
        ) return
        val shouldForce = forceSheet || pendingForceSheet
        if (!shouldForce && now - lastCheckAttemptMs < OPEN_CHECK_DEBOUNCE_MS) {
            cachedAvailableInfo(context, prefs)?.let {
                presentAvailable(context, prefs, it, forceSheet = false, notify = false)
            }
            return
        }
        pendingForceSheet = false
        lastCheckAttemptMs = now
        prefs.lastUpdateCheckMs = now
        when (val result = checkForUpdate(context)) {
            is UpdateState.Available -> presentAvailable(context, prefs, result.info, shouldForce, notify = true)
            is UpdateState.UpToDate -> {
                lastCheckedInfo = null
                updateState = result
            }
            is UpdateState.Error -> {
                cachedAvailableInfo(context, prefs)?.let {
                    presentAvailable(context, prefs, it, shouldForce, notify = false)
                }
            }
            else -> Unit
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
        for (attempt in 0..1) {
            var conn: HttpURLConnection? = null
            val res: UpdateState? = try {
                conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "BatteryHealth/${currentVersion(context)}")
                    if (attempt == 0 && prefs.updateEtag.isNotBlank() && prefs.updateCachedJson.isNotBlank()) {
                        setRequestProperty("If-None-Match", prefs.updateEtag)
                    }
                }
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED && prefs.updateCachedJson.isNotBlank()) {
                    val cached = runCatching { parseReleaseJson(context, prefs.updateCachedJson) }
                        .getOrElse { UpdateState.Error("Cached release info was invalid.") }
                    if (cached is UpdateState.Error && attempt == 0) {
                        prefs.updateEtag = ""
                        prefs.updateCachedJson = ""
                        null // retry fresh without ETag
                    } else {
                        cached
                    }
                } else if (code !in 200..299) {
                    UpdateState.Error(if (code == 404) "No releases published yet." else "GitHub returned HTTP $code.")
                } else {
                    val etag = conn.getHeaderField("ETag")?.trim().orEmpty()
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    if (etag.isNotBlank()) {
                        prefs.updateEtag = etag
                        prefs.updateCachedJson = body
                    }
                    runCatching { parseReleaseJson(context, body) }
                        .getOrElse { UpdateState.Error("Could not parse release response.") }
                }
            } catch (err: Throwable) {
                UpdateState.Error(err.localizedMessage ?: "Couldn't reach GitHub.")
            } finally {
                runCatching { conn?.disconnect() }
            }
            if (res != null) return@withContext res
        }
        UpdateState.Error("Couldn't reach GitHub.")
    }

    fun cancelDownload(context: Context? = null) {
        downloadToken.incrementAndGet()
        val connToClose = activeConn
        activeConn = null
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        if (connToClose != null) {
            appScope.launch(Dispatchers.IO) { runCatching { connToClose.disconnect() } }
        }
        val prev = updateState
        val info = (prev as? UpdateState.Downloading)?.info ?: lastCheckedInfo
        if (context != null) {
            runCatching { File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() } }
        }
        updateState = if (info != null) UpdateState.Available(info) else UpdateState.Idle
    }

    suspend fun downloadApk(
        context: Context,
        info: ReleaseInfo,
        token: Long = downloadToken.get(),
        onProgress: (Float, Long, Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeName = info.assetName.ifBlank { "update.apk" }
        val target = File(dir, safeName)
        val partFile = File(dir, "$safeName.part")
        dir.listFiles()?.forEach { f ->
            if (f != target && f != partFile) f.delete()
        }
        target.delete()
        partFile.delete()

        var expectedTotal = info.sizeBytes
        var lastError: Throwable? = null
        try {
            for (attempt in 0..2) {
                currentCoroutineContext().ensureActive()
                if (token != downloadToken.get()) throw CancellationException("Superseded download")
                val resumeFrom = if (partFile.exists()) partFile.length() else 0L
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 12_000
                        readTimeout = 15_000
                        setRequestProperty("User-Agent", "BatteryHealth/${currentVersion(context)}")
                        setRequestProperty("Accept-Encoding", "identity")
                        setRequestProperty("Connection", "close")
                        if (resumeFrom > 0L) {
                            setRequestProperty("Range", "bytes=$resumeFrom-")
                        }
                    }
                    if (token == downloadToken.get()) activeConn = conn
                    val code = conn.responseCode
                    // HTTP 416: either partFile is already complete, or resume offset is stale -> reset & retry cleanly.
                    if (code == 416 && resumeFrom > 0L) {
                        val totalFromHeader = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                        if (totalFromHeader > 0L) expectedTotal = totalFromHeader
                        if (expectedTotal > 0L && partFile.length() == expectedTotal) {
                            if (!partFile.renameTo(target)) {
                                partFile.copyTo(target, overwrite = true)
                                partFile.delete()
                            }
                            return@withContext Result.success(target)
                        }
                        partFile.delete()
                        throw IOException("Resume offset rejected (HTTP 416); restarting.")
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP $code).")
                    }
                    val isPartial = code == HttpURLConnection.HTTP_PARTIAL && resumeFrom > 0L
                    val respLen = conn.contentLengthLong
                    val rangeTotal = if (isPartial) parseContentRangeTotal(conn.getHeaderField("Content-Range")) else -1L
                    if (isPartial) {
                        when {
                            rangeTotal > 0L -> expectedTotal = rangeTotal
                            respLen > 0L -> expectedTotal = resumeFrom + respLen
                        }
                    } else {
                        if (respLen > 0L) expectedTotal = respLen
                        if (resumeFrom > 0L) partFile.delete()
                    }
                    var readTotal = if (isPartial) resumeFrom else 0L
                    val total = expectedTotal
                    conn.inputStream.use { input ->
                        FileOutputStream(partFile, isPartial).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var lastReport = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                if (token != downloadToken.get()) throw CancellationException("Superseded download")
                                val n = input.read(buf)
                                if (n < 0) break
                                if (n == 0) continue
                                output.write(buf, 0, n)
                                readTotal += n
                                val now = System.currentTimeMillis()
                                val reachedEnd = total > 0L && readTotal >= total
                                if (now - lastReport >= 80L || reachedEnd) {
                                    lastReport = now
                                    val frac = if (total > 0L) (readTotal.toFloat() / total).coerceIn(0f, 1f) else 0f
                                    val snapBytes = readTotal
                                    val snapTotal = total
                                    mainHandler.post {
                                        if (token == downloadToken.get()) {
                                            onProgress(frac, snapBytes, snapTotal)
                                        }
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                    val downloaded = partFile.length()
                    if (downloaded < 100_000L || (expectedTotal > 0L && downloaded != expectedTotal)) {
                        if (expectedTotal > 0L && downloaded > expectedTotal) partFile.delete()
                        throw IOException("Incomplete download (${formatBytes(downloaded)} / ${formatBytes(expectedTotal)}).")
                    }
                    if (!partFile.renameTo(target)) {
                        partFile.copyTo(target, overwrite = true)
                        partFile.delete()
                    }
                    return@withContext Result.success(target)
                } catch (ce: CancellationException) {
                    if (token == downloadToken.get()) {
                        partFile.delete()
                        target.delete()
                    }
                    throw ce
                } catch (err: Throwable) {
                    lastError = err
                    if (attempt < 2 && token == downloadToken.get()) {
                        delay(700L * (attempt + 1))
                    }
                } finally {
                    if (activeConn === conn) activeConn = null
                    runCatching { conn?.disconnect() }
                }
            }
            if (token == downloadToken.get()) {
                partFile.delete()
                target.delete()
            }
            Result.failure(lastError ?: IOException("Download stalled. Please retry."))
        } catch (ce: CancellationException) {
            throw ce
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
            var sessionId = -1
            val pi = context.packageManager.packageInstaller
            runCatching {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                    setSize(file.length())
                }
                sessionId = pi.createSession(params)
                pi.openSession(sessionId).use { session ->
                    file.inputStream().use { input ->
                        session.openWrite("base.apk", 0, file.length()).use { out ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                            session.fsync(out)
                        }
                    }
                    val receiverIntent = Intent(context, UpdateInstallReceiver::class.java)
                        .setPackage(context.packageName)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val sender = PendingIntent.getBroadcast(context, sessionId, receiverIntent, flags).intentSender
                    session.commit(sender)
                }
                true
            }.onFailure { err ->
                if (sessionId > 0) runCatching { pi.abandonSession(sessionId) }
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
        @Suppress("UNUSED_PARAMETER") scope: kotlinx.coroutines.CoroutineScope,
        openSheetOnAvailable: Boolean = true
    ) {
        val appContext = context.applicationContext
        when (val st = updateState) {
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
            is UpdateState.Available -> {
                val info = st.info
                val token = downloadToken.incrementAndGet()
                updateState = UpdateState.Downloading(info, 0f, 0L, info.sizeBytes)
                activeDownloadJob?.cancel()
                activeDownloadJob = appScope.launch {
                    try {
                        val res = downloadApk(appContext, info, token) { p, done, total ->
                            if (token == downloadToken.get() && updateState is UpdateState.Downloading) {
                                updateState = UpdateState.Downloading(info, p, done, total)
                            }
                        }
                        if (token != downloadToken.get()) return@launch
                        res.onSuccess { file ->
                            updateState = UpdateState.Ready(info, file)
                            val launched = installApk(appContext, info, file)
                            if (!launched) {
                                updateState = UpdateState.Ready(info, file)
                                repo.showNotice("Allow installing updates, then tap Install now.")
                            }
                        }.onFailure { err ->
                            updateState = UpdateState.Error(err.localizedMessage ?: "Download failed.", info = info)
                        }
                    } catch (_: CancellationException) {
                        if (token == downloadToken.get() && updateState is UpdateState.Downloading) {
                            updateState = UpdateState.Available(info)
                        }
                    } finally {
                        if (token == downloadToken.get()) activeDownloadJob = null
                    }
                }
            }
            is UpdateState.Ready -> {
                val info = st.info
                val file = st.file
                if (!file.exists()) {
                    updateState = UpdateState.Available(info)
                    triggerAction(appContext, repo, appScope, openSheetOnAvailable)
                    return
                }
                appScope.launch {
                    val launched = installApk(appContext, info, file)
                    if (!launched) {
                        updateState = UpdateState.Ready(info, file)
                        repo.showNotice("Allow installing updates, then tap Install now.")
                    }
                }
            }
            is UpdateState.Error -> {
                if (st.file != null && st.file.exists() && st.info != null) {
                    updateState = UpdateState.Ready(st.info, st.file)
                    triggerAction(appContext, repo, appScope, openSheetOnAvailable)
                } else if (st.info != null) {
                    updateState = UpdateState.Available(st.info)
                    triggerAction(appContext, repo, appScope, openSheetOnAvailable)
                } else {
                    updateState = UpdateState.Checking
                    appScope.launch {
                        val result = checkForUpdate(appContext)
                        updateState = result
                        if (result is UpdateState.Available) {
                            if (result.info.tag != repo.prefs.notifiedUpdateTag) {
                                repo.prefs.notifiedUpdateTag = result.info.tag
                                Notifications.updateAvailable(appContext, result.info)
                            }
                            if (openSheetOnAvailable) showSheet = true
                        }
                    }
                }
            }
            else -> {
                updateState = UpdateState.Checking
                appScope.launch {
                    val result = checkForUpdate(appContext)
                    updateState = result
                    if (result is UpdateState.Available) {
                        if (result.info.tag != repo.prefs.notifiedUpdateTag) {
                            repo.prefs.notifiedUpdateTag = result.info.tag
                            Notifications.updateAvailable(appContext, result.info)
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
    val releaseDateShort = remember(info.publishedDate) {
        ChangelogParser.formatReleaseDate(info.publishedDate)?.removePrefix("Released ")
            ?.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }
    val sizeText = remember(info.sizeBytes) { AppUpdater.formatBytes(info.sizeBytes) }
    val sem = batteryColors
    val scheme = MaterialTheme.colorScheme
    val ctaBg = sem.charging
    val ctaFg = if (ctaBg.luminance() > 0.45f) Color(0xFF002116) else Color.White

    val installStuck = st is UpdateState.Installing &&
        System.currentTimeMillis() - st.startedAtMs >= 10_000L

    ModalBottomSheet(
        onDismissRequest = {
            if (st !is UpdateState.Installing) {
                AppUpdater.showSheet = false
            } else if (installStuck) {
                AppUpdater.updateState = if (st.file.exists()) UpdateState.Ready(st.info, st.file)
                else UpdateState.Available(st.info)
                AppUpdater.showSheet = false
            }
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = scheme.surfaceContainerLow,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = scheme.onSurfaceVariant.copy(alpha = 0.35f))
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            // Emerald tonal hero card — matches the Home hero identity even on monochrome wallpapers.
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                sem.healthyContainer,
                                sem.healthyContainer.copy(alpha = 0.82f)
                            )
                        )
                    )
            ) {
                Canvas(Modifier.matchParentSize()) {
                    drawCircle(
                        color = sem.charging.copy(alpha = 0.14f),
                        radius = size.height * 0.92f,
                        center = Offset(size.width * 0.96f, size.height * 0.16f)
                    )
                    drawCircle(
                        color = sem.onHealthyContainer.copy(alpha = 0.05f),
                        radius = size.height * 0.55f,
                        center = Offset(size.width * 0.08f, size.height * 1.15f)
                    )
                }
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Pill(
                            text = when (st) {
                                is UpdateState.Ready -> "READY TO INSTALL"
                                is UpdateState.Downloading -> "DOWNLOADING"
                                is UpdateState.Installing -> "INSTALLING"
                                else -> "NEW UPDATE"
                            },
                            container = sem.onHealthyContainer.copy(alpha = 0.12f),
                            content = sem.onHealthyContainer,
                            leadingDot = sem.charging,
                            dotActive = isBusy
                        )
                        val metaBadge = listOfNotNull(sizeText.takeIf { it.isNotEmpty() }, releaseDateShort)
                            .joinToString(" · ")
                        if (metaBadge.isNotBlank()) {
                            Text(
                                metaBadge,
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                fontWeight = FontWeight.Medium,
                                color = sem.onHealthyContainer.copy(alpha = 0.78f)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                info.tag,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFamily = displayFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 36.sp,
                                    lineHeight = 40.sp
                                ).tabular(),
                                color = sem.onHealthyContainer
                            )
                            Text(
                                "Updating from v$localVer",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = sem.onHealthyContainer.copy(alpha = 0.78f)
                            )
                        }
                        ExpressiveShapeBadge(
                            shape = PolarShape.Cookie,
                            bgColor = sem.charging.copy(alpha = 0.24f),
                            fgColor = sem.onHealthyContainer,
                            size = 56.dp,
                            icon = Icons.Rounded.SystemUpdate,
                            iconFraction = 0.48f
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Highlights",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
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
            ChangelogHighlightsList(sections = parsedSections, maxHeight = 264.dp)

            val smoothProgress = smoothDownloadProgress(
                target = if (st is UpdateState.Downloading) st.progress else 0f
            )
            val displayPct = (smoothProgress * 100f).roundToInt().coerceIn(0, 100)
            AnimatedVisibility(visible = st is UpdateState.Downloading || st is UpdateState.Installing) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(sem.healthyContainer.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when (st) {
                                is UpdateState.Installing -> "Installing update…"
                                is UpdateState.Downloading -> if (st.totalBytes > 0L) "Downloading · $displayPct%" else "Downloading…"
                                else -> ""
                            },
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            fontWeight = FontWeight.Bold,
                            color = sem.onHealthyContainer
                        )
                        if (st is UpdateState.Downloading) {
                            val bytesLabel = if (st.totalBytes > 0L) {
                                "${AppUpdater.formatBytes(st.downloadedBytes)} / ${AppUpdater.formatBytes(st.totalBytes)}"
                            } else {
                                AppUpdater.formatBytes(st.downloadedBytes)
                            }
                            if (bytesLabel.isNotEmpty()) {
                                Text(
                                    bytesLabel,
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = sem.onHealthyContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (st is UpdateState.Downloading && st.totalBytes > 0L) {
                        LinearWavyProgressIndicator(
                            progress = { smoothProgress },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = sem.charging,
                            trackColor = sem.onHealthyContainer.copy(alpha = 0.16f),
                            amplitude = { 0.85f },
                            wavelength = 28.dp
                        )
                    } else {
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = sem.charging,
                            trackColor = sem.onHealthyContainer.copy(alpha = 0.16f)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = st is UpdateState.Error) {
                if (st is UpdateState.Error) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(sem.criticalContainer)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            st.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.onCriticalContainer
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (st is UpdateState.Downloading) {
                TonalButton(
                    text = "Cancel download",
                    enabled = true,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    onClick = { AppUpdater.cancelDownload(context) }
                )
            } else {
                val primaryLabel = when (st) {
                    is UpdateState.Installing -> "Installing…"
                    is UpdateState.Ready -> "Install ${info.tag}"
                    is UpdateState.Error -> "Retry download"
                    else -> "Update to ${info.tag}"
                }
                Button(
                    onClick = {
                        AppUpdater.triggerAction(context, repo, scope, openSheetOnAvailable = true)
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ctaBg,
                        contentColor = ctaFg,
                        disabledContainerColor = scheme.surfaceContainerHigh,
                        disabledContentColor = scheme.onSurfaceVariant
                    )
                ) {
                    Text(primaryLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }

            if (!isBusy) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 6.dp, bottomEnd = 6.dp))
                            .background(scheme.surfaceContainerHigh)
                            .clickable { AppUpdater.showSheet = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Later",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp))
                            .background(scheme.surfaceContainerHigh)
                            .clickable {
                                repo.prefs.dismissedUpdateTag = info.tag
                                AppUpdater.showSheet = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Skip ${info.tag}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
