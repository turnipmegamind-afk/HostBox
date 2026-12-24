package id.pondok.server.runtime

import id.pondok.server.tr
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.work.*
import id.pondok.server.MainActivity
import id.pondok.server.R
import id.pondok.server.data.PondokDao
import id.pondok.server.data.SettingsStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.koin.android.ext.android.inject
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

class LinuxRuntimeService : LifecycleService() {
    private val controller: Controller by inject()
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("Status server", "Server status"), NotificationManager.IMPORTANCE_LOW))
        }
        promote(tr("Menyiapkan server", "Preparing server"))
        running = true

        lifecycleScope.launch(Dispatchers.IO) {
            for ((label, job) in controller.jobs) {
                controller.message.value = ""
                controller.busy.value = label
                try { job(); controller.message.value = tr("Selesai: $label", "Done: $label") }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { controller.message.value = tr("Gagal: $label. ${e.message}", "Failed: $label. ${e.message}") }
                finally {
                    controller.busy.value = null
                    controller.pendingJobs.decrementAndGet()
                }
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            var idle = 0
            while (isActive) {
                val needed = try { controller.tick() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { controller.message.value = "Supervisor: ${e.message}"; true }
                val busy = controller.pendingJobs.get() > 0 || controller.host.activeCount > 0 || TerminalStore.activeCount > 0
                // Keep the CPU awake while something is expected to run; sleeping workers use an alarm instead.
                setWakeLock(busy || needed)
                val summary = controller.activeSummary()
                manager.notify(NOTIFICATION_ID, notification(if (summary.isEmpty()) tr("Tidak ada layanan yang berjalan", "Nothing is running") else tr("Aktif: $summary", "Running: $summary")))
                idle = if (needed || busy) 0 else idle + 1
                if (idle > 3) { stopSelf(); break }
                delay(3_000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        promote(tr("Server aktif", "Server is running"))
        // Not queued: stopping must not wait behind a long apt or download job.
        if (intent?.action == ACTION_STOP) lifecycleScope.launch(Dispatchers.IO) {
            try { controller.stopEverything() } catch (e: IllegalStateException) { controller.message.value = e.message.orEmpty() }
        }
        // Desired state is persisted, so a restart after process death recovers it.
        return START_STICKY
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        running = false
        setWakeLock(false)
        // Stopping waits for processes to exit, so keep it off the main thread. If a new service
        // instance already took over, leave its freshly started processes alone.
        kotlin.concurrent.thread { if (instance == null) controller.host.stopAll() }
        super.onDestroy()
    }

    private fun setWakeLock(needed: Boolean) {
        if (needed) {
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hostbox:runtime").apply { setReferenceCounted(false) }
            wakeLock = lock
            lock.acquire(10 * 60_000L) // renewed by the supervisor; expires if it hangs
        } else wakeLock?.takeIf { it.isHeld }?.release()
    }

    private fun promote(text: String) = ServiceCompat.startForeground(
        this, NOTIFICATION_ID, notification(text),
        if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
    )

    private fun notification(text: String): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif).setContentTitle("HostBox").setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags))
            .addAction(0, tr("Hentikan semua", "Stop all"), PendingIntent.getService(this, 1, Intent(this, javaClass).setAction(ACTION_STOP), flags))
            .build()
    }

    companion object {
        private const val CHANNEL = "runtime"
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "id.pondok.server.STOP_ALL"
        @Volatile var running = false
            private set
        @Volatile private var instance: LinuxRuntimeService? = null
    }
}

/** Wakes the runtime when a scheduled worker's active window opens. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, LinuxRuntimeService::class.java)) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        WorkManager.getInstance(context).enqueueUniqueWork("boot", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BootWorker>().setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
    }
}

class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        kotlin.concurrent.thread(name = "package-replaced") {
            try {
                runCatching { kotlinx.coroutines.runBlocking { org.koin.core.context.GlobalContext.get().get<Controller>().recover() } }
            } finally { pending.finish() }
        }
    }
}

class BootWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), org.koin.core.component.KoinComponent {
    override suspend fun doWork(): Result {
        val settings: SettingsStore by inject()
        val dao: PondokDao by inject()
        val controller: Controller by inject()
        val enabled = settings.app.first().startOnBoot
        dao.allWorkers().forEach { dao.workerDesired(it.id, enabled && it.startOnBoot) }
        if (!enabled) {
            dao.allWorkers().forEach { dao.workerStatus(it.id, "STOPPED") }
            dao.allServices().forEach { dao.save(it.copy(desired = false)) }
            return Result.success()
        }
        return try { controller.wakeService(); Result.success() } catch (e: IllegalStateException) { Result.retry() }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        if (Build.VERSION.SDK_INT >= 26) applicationContext.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("boot", tr("Memulai", "Starting"), NotificationManager.IMPORTANCE_LOW))
        return ForegroundInfo(2, NotificationCompat.Builder(applicationContext, "boot")
            .setSmallIcon(R.drawable.ic_notif).setContentTitle(tr("Memulai HostBox", "Starting HostBox")).build())
    }
}
