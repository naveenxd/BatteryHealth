package `in`.xd.batteryHealth

import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.core.content.ContextCompat

class MonitorService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var lastScreenState: Boolean? = null
    private var lastNotifKey: String = ""

    private val ticker = object : Runnable {
        override fun run() {
            try {
                val repo = AppRepo.get(applicationContext)
                repo.tick()
                repo.prefs.putLong("last_monitor_heartbeat_ms", System.currentTimeMillis())
                pushNotificationIfChanged(repo, force = false)
            } catch (t: Throwable) {
                AppRepo.get(applicationContext).diag("monitor tick error: ${t.message}")
            }
            val repo = AppRepo.get(applicationContext)
            val delayMs = if (repo.snapshot.charging || lastScreenState == true) 5_000L else 30_000L
            handler.postDelayed(this, delayMs)
        }
    }

    private fun isDisplayInteractive(): Boolean = isScreenInteractive(this)

    private fun handleScreenChange(isOn: Boolean) {
        if (lastScreenState == isOn) return
        lastScreenState = isOn
        val repo = AppRepo.get(applicationContext)
        repo.onScreenChanged(isOn)
        pushNotificationIfChanged(repo, force = true)
    }

    private fun pushNotificationIfChanged(repo: AppRepo, force: Boolean) {
        val snap = repo.snapshot
        val prefs = repo.prefs
        if (prefs.hideNotif == 2) {
            if (lastNotifKey != "hidden") {
                lastNotifKey = "hidden"
                Notifications.showMonitor(applicationContext, repo, snap, prefs)
            }
            return
        }
        // Skip noisy background updates while screen is off and not charging (like original MonitorService)
        if (!force && !snap.charging && !snap.full && lastScreenState == false && lastNotifKey.isNotEmpty()) {
            return
        }
        val copy = Notifications.buildMonitorCopy(applicationContext, repo, snap, prefs)
        val key = "${prefs.hideNotif}|${snap.level}|${copy.title}|${copy.text}"
        if (force || key != lastNotifKey) {
            lastNotifKey = key
            Notifications.showMonitor(applicationContext, repo, snap, prefs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        val repo = AppRepo.get(applicationContext)
        lastScreenState = isDisplayInteractive()
        startForeground(Notifications.ID_MONITOR, Notifications.monitorNotification(this, repo, repo.snapshot, repo.prefs))
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> handleScreenChange(true)
                    Intent.ACTION_SCREEN_OFF -> handleScreenChange(false)
                    else -> {
                        handler.removeCallbacks(ticker)
                        handler.post(ticker)
                    }
                }
            }
        }
        receiver = r
        ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    handleScreenChange(isDisplayInteractive())
                }
            }
        }
        displayListener = listener
        dm?.registerDisplayListener(listener, handler)

        handler.post(ticker)
        repo.prefs.putLong("last_monitor_heartbeat_ms", System.currentTimeMillis())
        repo.recordMonitorEvent("start", "service created")
        repo.diag("monitor service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val repo = AppRepo.get(applicationContext)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_REFRESH) {
            lastNotifKey = ""
        }
        pushNotificationIfChanged(repo, force = true)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        receiver?.let { runCatching { unregisterReceiver(it) } }
        receiver = null
        displayListener?.let { dl ->
            runCatching { (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.unregisterDisplayListener(dl) }
        }
        displayListener = null
        val repo = AppRepo.get(applicationContext)
        repo.recordMonitorEvent("stop", "service destroyed")
        repo.diag("monitor service stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "in.xd.batteryHealth.STOP_MONITOR"
        const val ACTION_REFRESH = "in.xd.batteryHealth.REFRESH_MONITOR"
    }
}

class MonitorJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val repo = AppRepo.get(applicationContext)
        val nowMs = System.currentTimeMillis()
        if (repo.prefs.monitor) {
            val lastHb = repo.prefs.getLong("last_monitor_heartbeat_ms", 0L)
            if (lastHb > 0L && nowMs - lastHb > 25L * 60_000L) {
                repo.recordMonitorEvent("system_kill", "gap=${(nowMs - lastHb) / 60_000L}m", ts = lastHb + 60_000L)
                repo.diag("detected monitor gap (${(nowMs - lastHb) / 60_000L}m) — restarting")
            }
        }
        repo.tick()
        if (repo.prefs.monitor) startMonitor(applicationContext)
        // 5. Update check every 12h when internet is validated (ETag-cached, notifies once per tag).
        val bgNow = System.currentTimeMillis()
        val shouldCheckUpdate = repo.prefs.setupDone &&
            bgNow - repo.prefs.lastBgUpdateCheckMs >= BG_UPDATE_INTERVAL_MS &&
            hasValidatedInternet(applicationContext)
        if (!shouldCheckUpdate) {
            jobFinished(params, false)
            return false
        }
        repo.prefs.lastBgUpdateCheckMs = bgNow
        val ctx = applicationContext
        Thread {
            try {
                val res = kotlinx.coroutines.runBlocking { AppUpdater.checkForUpdate(ctx) }
                if (res is UpdateState.Available && res.info.tag != repo.prefs.notifiedUpdateTag) {
                    repo.prefs.notifiedUpdateTag = res.info.tag
                    Notifications.updateAvailable(ctx, res.info)
                    repo.diag("bg update check found ${res.info.tag}")
                }
            } catch (t: Throwable) {
                repo.diag("bg update check failed: ${t.message}")
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    private fun hasValidatedInternet(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    override fun onStopJob(params: JobParameters?): Boolean = true

    companion object {
        const val JOB_PERIODIC = 4201
        const val JOB_CHARGING = 4202
        private const val BG_UPDATE_INTERVAL_MS = 12L * 3_600_000L

        fun schedule(context: Context) {
            val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            val component = ComponentName(context, MonitorJob::class.java)
            val periodic = JobInfo.Builder(JOB_PERIODIC, component)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build()
            val charging = JobInfo.Builder(JOB_CHARGING, component)
                .setPeriodic(15 * 60 * 1000L)
                .setRequiresCharging(true)
                .setPersisted(true)
                .build()
            runCatching { js.schedule(periodic) }
            runCatching { js.schedule(charging) }
        }

        fun cancel(context: Context) {
            val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            js.cancel(JOB_PERIODIC)
            js.cancel(JOB_CHARGING)
        }

        fun startMonitor(context: Context) {
            val i = Intent(context, MonitorService::class.java)
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun refreshMonitor(context: Context) {
            val i = Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_REFRESH)
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun stopMonitor(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context?.applicationContext ?: return
        val prefs = Prefs(ctx)
        if (prefs.monitor) {
            AppRepo.get(ctx).recordMonitorEvent("boot", intent?.action ?: "boot")
            MonitorJob.schedule(ctx)
            MonitorJob.startMonitor(ctx)
        }
    }
}

internal fun isScreenInteractive(context: Context): Boolean = try {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    if (!pm.isInteractive) false
    else {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
        d == null || d.state != Display.STATE_OFF
    }
} catch (_: Throwable) { true }
