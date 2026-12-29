package `in`.xd.batteryHealth

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import xd.batteryHealth.shizuku.IShizukuShellService
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

enum class ShizukuStatus {
    NotInstalled,
    NotRunning,
    PermissionNeeded,
    Ready
}

data class ShizukuFetchResult(
    val checkinText: String,
    val sourceLabel: String,
    val persistedGrant: Boolean,
    val grantWarning: String? = null
)

/**
 * Privileged shell service hosted by Shizuku (`shell` UID 2000 or root UID 0).
 * Keeps zero persistent background daemon and streams dumpsys output over a pipe
 * to avoid Android Binder's ~1 MB transaction size limit.
 */
class ShizukuShellService : IShizukuShellService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun grantAppPermissions(packageName: String): String {
        if (packageName != AdbAccess.PKG) {
            return "Refused: unexpected package $packageName"
        }
        val errors = mutableListOf<String>()
        for (cmd in AdbAccess.grantCommands(packageName)) {
            runCatching {
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                val output = proc.inputStream.bufferedReader().use { it.readText() }.trim()
                val finished = proc.waitFor(10, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroy()
                    errors.add("${cmd.joinToString(" ")}: timed out")
                } else if (proc.exitValue() != 0) {
                    errors.add(output.ifBlank { "${cmd.joinToString(" ")}: exit ${proc.exitValue()}" })
                }
            }.onFailure { err ->
                errors.add("${cmd.joinToString(" ")}: ${err.message ?: "failed"}")
            }
        }
        return if (errors.isEmpty()) "OK" else errors.joinToString("\n")
    }

    override fun dumpBatterystatsToFd(outFd: ParcelFileDescriptor) {
        ParcelFileDescriptor.AutoCloseOutputStream(outFd).use { out ->
            val proc = ProcessBuilder("dumpsys", "batterystats", "--checkin")
                .redirectErrorStream(true)
                .start()
            try {
                proc.inputStream.use { input ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
                val finished = proc.waitFor(20, TimeUnit.SECONDS)
                if (!finished) proc.destroy()
            } finally {
                runCatching { proc.destroy() }
            }
        }
    }
}

object ShizukuAccess {
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 4210
    private const val SHIZUKU_PLAY_URL = "https://play.google.com/store/apps/details?id=$SHIZUKU_PKG"

    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PKG, 0)
        true
    }.getOrDefault(false)

    fun status(context: Context): ShizukuStatus {
        if (!isInstalled(context)) return ShizukuStatus.NotInstalled
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return ShizukuStatus.NotRunning
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return ShizukuStatus.NotRunning
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) ShizukuStatus.Ready else ShizukuStatus.PermissionNeeded
    }

    fun requestPermission(): Boolean = runCatching {
        if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
            Shizuku.requestPermission(REQUEST_CODE)
            true
        } else {
            false
        }
    }.getOrDefault(false)

    fun openShizukuOrInstall(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)
        if (launch != null) {
            runCatching {
                context.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } else {
            Sharing.openUrl(context, SHIZUKU_PLAY_URL)
        }
    }

    private suspend fun <T> withService(
        context: Context,
        block: suspend (IShizukuShellService) -> T
    ): Result<T> {
        val st = status(context)
        if (st != ShizukuStatus.Ready) {
            return Result.failure(
                IllegalStateException(
                    when (st) {
                        ShizukuStatus.NotInstalled -> "Shizuku is not installed."
                        ShizukuStatus.NotRunning -> "Start Shizuku first via Wireless debugging."
                        ShizukuStatus.PermissionNeeded -> "Allow Shizuku access for Battery Health first."
                        ShizukuStatus.Ready -> "Shizuku unavailable."
                    }
                )
            )
        }

        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(false)
            .version(AppUpdater.currentVersionCode(context).toInt().coerceAtLeast(1))

        val connected = CompletableDeferred<IShizukuShellService>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val iface = service?.let { IShizukuShellService.Stub.asInterface(it) }
                if (iface != null) {
                    connected.complete(iface)
                } else {
                    connected.completeExceptionally(IllegalStateException("Could not bind Shizuku helper."))
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!connected.isCompleted) {
                    connected.completeExceptionally(IllegalStateException("Shizuku helper disconnected."))
                }
            }
        }

        return try {
            withContext(Dispatchers.Main.immediate) {
                Shizuku.bindUserService(args, conn)
            }
            val service = withTimeout(15_000L) { connected.await() }
            val value = withContext(Dispatchers.IO) { block(service) }
            Result.success(value)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching { Shizuku.unbindUserService(args, conn, true) }
            }
        }
    }

    private suspend fun readDumpFromService(service: IShizukuShellService): String = coroutineScope {
        val pipe = ParcelFileDescriptor.createPipe()
        val readEnd = pipe[0]
        val writeEnd = pipe[1]
        val reader = async(Dispatchers.IO) {
            ParcelFileDescriptor.AutoCloseInputStream(readEnd).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                service.dumpBatterystatsToFd(writeEnd)
            }
        } finally {
            runCatching { writeEnd.close() }
        }
        val text = reader.await()
        AdbAccess.validateCheckin(text).getOrThrow()
    }

    /**
     * Best-of-both-worlds flow:
     * 1) Grants the 5 ADB permissions once so stats keep working even after Shizuku stops.
     * 2) If a strict ROM blocks `pm grant`, automatically reads `dumpsys batterystats --checkin`
     *    directly through Shizuku over a pipe.
     */
    suspend fun grantAndFetch(context: Context): Result<ShizukuFetchResult> = withService(context) { service ->
        val grantResult = runCatching { service.grantAppPermissions(context.packageName) }.getOrDefault("failed")
        val directCheckin = AdbAccess.fetchCheckin()
        if (directCheckin.isSuccess) {
            ShizukuFetchResult(
                checkinText = directCheckin.getOrThrow(),
                sourceLabel = "Live via ADB",
                persistedGrant = true
            )
        } else {
            val piped = readDumpFromService(service)
            ShizukuFetchResult(
                checkinText = piped,
                sourceLabel = "Live via Shizuku",
                persistedGrant = false,
                grantWarning = grantResult.takeIf { it != "OK" && it.isNotBlank() }
                    ?: directCheckin.exceptionOrNull()?.message
            )
        }
    }

    /** Reads `dumpsys batterystats --checkin` directly through Shizuku without modifying app grants. */
    suspend fun fetchDirect(context: Context): Result<String> = withService(context) { service ->
        readDumpFromService(service)
    }
}
