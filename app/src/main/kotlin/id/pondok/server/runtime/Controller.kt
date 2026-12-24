package id.pondok.server.runtime

import id.pondok.server.tr
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.pondok.core.*
import id.pondok.server.Lang
import id.pondok.server.MainActivity
import id.pondok.server.R
import id.pondok.server.UiPrefs
import id.pondok.server.data.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Orchestrates processes. Long work is queued here and executed by LinuxRuntimeService. */
class Controller(
    private val context: Context,
    private val dao: PondokDao,
    private val paths: RuntimePaths,
    private val engines: EngineProvider,
    val host: ProcessHost,
    private val secrets: SecretStore,
) {
    private val settings = SettingsStore(context)
    val jobs = Channel<Pair<String, suspend () -> Unit>>(Channel.UNLIMITED)
    val pendingJobs = AtomicInteger()
    val message = MutableStateFlow("")
    /** Label of the job being executed, or null when idle. */
    val busy = MutableStateFlow<String?>(null)
    val pairingCode = MutableStateFlow<String?>(null)
    /** True once the current pairing attempt has connected; used to tell a clean stop from a failure. */
    val pairingSuccess = MutableStateFlow(false)
    /** apt download or unpack progress, shown as a bar. */
    val apt = MutableStateFlow<AptProgress.Progress?>(null)
    val aptVerb = MutableStateFlow(tr("Memasang", "Installing"))
    val pairingStatus = MutableStateFlow("")
    val health = MutableStateFlow<Map<String, Health>>(emptyMap())
    val tunnelUrl = MutableStateFlow<String?>(null)
    private val status = ConcurrentHashMap<String, WorkerStatus>()
    private val retryAt = ConcurrentHashMap<String, Long>()
    private val mutex = Mutex()
    private val pairGen = AtomicInteger(0)
    private val tunnelGen = AtomicInteger(0)
    private val wakeAlarmAt = AtomicLong(0)
    /** Set only while a backup pauses bots; desired state in the database is untouched. */
    @Volatile private var workersPaused = false

    fun submit(label: String, job: suspend () -> Unit) {
        pendingJobs.incrementAndGet()
        jobs.trySend(label to job)
        wakeService()
    }

    fun wakeService() = ContextCompat.startForegroundService(context, Intent(context, LinuxRuntimeService::class.java))

    /** Corrects stale DB statuses after process death and wakes the service if work is desired. */
    suspend fun recover() {
        for (worker in dao.allWorkers()) {
            if (!worker.desired && worker.status != "FAILED" && worker.status != "STOPPED" && !host.isAlive("worker-${worker.id}")) {
                dao.workerStatus(worker.id, "STOPPED")
            }
        }
        if (dao.allWorkers().any { it.desired } || dao.allServices().any { it.desired }) wakeService()
    }

    /** Stops live bots for a short task, without touching desired state, then lets them restart. */
    suspend fun <T> withWorkersPaused(block: suspend () -> T): T = mutex.withLock {
        check(!host.isAlive("pair")) { tr("Hentikan proses pairing sebelum membuat cadangan", "Stop the pairing process before making a backup") }
        check(!TerminalStore.hasRunningScript()) { tr("Tutup terminal script yang masih berjalan sebelum membuat cadangan", "Close running script terminals before making a backup") }
        workersPaused = true
        try {
            val live = host.activeIds.filter { it.startsWith("worker-") }
            live.forEach { host.stop(it) }
            check(live.none { host.isAlive(it) }) { tr("Program latar belum berhenti; cadangan dibatalkan", "A background program did not stop; backup cancelled") }
            for (id in live) {
                status.remove(id)
                id.removePrefix("worker-").toLongOrNull()?.let { dao.workerStatus(it, "STOPPED") }
            }
            block()
        } finally {
            workersPaused = false
        }
    }

    suspend fun setWorker(id: Long, run: Boolean) = mutex.withLock {
        dao.workerDesired(id, run)
        status.remove("worker-$id")
        val worker = dao.worker(id)
        if (run && worker != null && usesSavedTelegramToken(worker)) {
            for (other in dao.allWorkers()) {
                if (other.id == id || !usesSavedTelegramToken(other)) continue
                status.remove("worker-${other.id}")
                if (other.directory.startsWith("/root/scripts/")) TerminalStore.close("script-${other.name}")
                host.stop("worker-${other.id}")
                dao.workerDesired(other.id, false)
                dao.workerStatus(other.id, "STOPPED")
                dao.audit(AuditEvent(time = System.currentTimeMillis(), action = "worker ${other.id} stop"))
            }
        }
        // A script running in the pairing terminal keeps its own session; close it so the worker
        // never runs next to a duplicate copy of the same bot.
        if (worker != null && worker.directory.startsWith("/root/scripts/")) TerminalStore.close("script-${worker.name}")
        if (!run) { host.stop("worker-$id"); dao.workerStatus(id, "STOPPED") }
        // A bot that was just paired is still running as the pairing process; stop it so the
        // worker takes over instead of two copies sharing one session.
        if (run && host.isAlive("pair")) stopPair()
        dao.audit(AuditEvent(time = System.currentTimeMillis(), action = "worker $id ${if (run) "start" else "stop"}"))
        wakeService()
    }

    suspend fun setService(kind: ServiceKind, run: Boolean) = mutex.withLock {
        // nginx needs the PHP socket.
        val kinds = if (kind == ServiceKind.NGINX && run) listOf(ServiceKind.PHP_FPM, kind) else listOf(kind)
        for (item in kinds) {
            if (run) check(isServiceInstalled(item)) { tr("${item.label} belum terpasang", "${item.label} is not installed") }
            dao.save(ServiceState(item.name, run))
            status.remove("svc-${item.name}")
            if (!run) host.stop("svc-${item.name}")
        }
        wakeService()
    }

    fun isServiceInstalled(kind: ServiceKind): Boolean {
        if (!paths.installed) return false
        val pattern = kind.binary.split('/').filter { it.isNotEmpty() }
        var found = listOf(paths.rootfs)
        for (part in pattern) {
            found = found.flatMap { dir ->
                if ('*' !in part) listOf(java.io.File(dir, part)).filter { it.exists() }
                else dir.listFiles().orEmpty().filter { Regex(part.replace("*", ".*")).matches(it.name) }
            }
        }
        return found.isNotEmpty()
    }

    /** One supervision pass. Returns false when nothing needs the service anymore. */
    suspend fun tick(): Boolean = mutex.withLock {
        val config = engines.current()
        val lan = settings.runtimeNow().lanAccess
        val result = HashMap<String, Health>()
        var wanted = false
        var nextWake = Long.MAX_VALUE
        for (state in dao.allServices()) {
            val kind = runCatching { ServiceKind.valueOf(state.kind) }.getOrNull() ?: continue
            val id = "svc-${kind.name}"
            if (state.desired) {
                if (status[id]?.state != WorkerState.FAILED) wanted = true
                val user = if (kind == ServiceKind.POSTGRESQL) "postgres" else null
                supervise(id, true) { onExit -> host.start(id, config, kind.startScript(lan), user = user, onExit = onExit) }
            }
            val handle = host.handle(id)
            result[kind.name] = HealthCheck.evaluate(state.desired, host.isAlive(id), kind.port == 0 && host.isAlive(id) || kind.port > 0 && portOpen(kind.port), handle?.uptime ?: 0)
        }
        val schedules = dao.allSchedules().filter { it.enabled }.associateBy { it.workerId }
        val now = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        for (worker in dao.allWorkers()) {
            if (workersPaused) continue
            val id = "worker-${worker.id}"
            val schedule = schedules[worker.id]
            val awake = schedule?.let { runCatching { ActiveWindow(it.wakeMinute, it.sleepMinute).isActive(now) }.getOrDefault(true) } ?: true
            if (worker.desired && awake) {
                if (status[id]?.state != WorkerState.FAILED) wanted = true
                supervise(id, worker.autoRestart) { onExit ->
                    val env = Validate.parseEnv(worker.environment) + botSecrets(worker)
                    host.start(id, config, worker.command, worker.directory, env, onExit = onExit)
                }
            } else if (host.isAlive(id)) {
                status.remove(id)
                host.stop(id)
            }
            // Sleeping workers let the service idle; an alarm wakes it when the window opens.
            // Without exact-alarm access the alarm may be deferred in Doze, so keep the service alive.
            if (worker.desired && !awake) {
                schedule?.let { nextWake = minOf(nextWake, nextWakeMillis(it.wakeMinute)) }
                if (!canExactAlarm()) wanted = true
            }
            val text = when {
                worker.desired && !awake -> "SLEEPING"
                else -> status[id]?.state?.name ?: "STOPPED"
            }
            if (text != worker.status) {
                dao.workerStatus(worker.id, text)
                dao.log(WorkerLog(workerId = worker.id, time = System.currentTimeMillis(), event = text))
            }
        }
        scheduleWake(if (nextWake == Long.MAX_VALUE) 0L else nextWake)
        health.value = result
        wanted || host.activeCount > 0 || TerminalStore.activeCount > 0
    }

    private suspend fun supervise(id: String, autoRestart: Boolean, spawn: suspend ((Int) -> Unit) -> Unit) {
        val machine = WorkerStateMachine(autoRestart)
        var current = status[id] ?: WorkerStatus()
        val wasFailed = current.state == WorkerState.FAILED
        val handle = host.handle(id)
        if (current.state == WorkerState.RUNNING && handle?.exitCode != null) {
            current = machine.next(current, WorkerEvent.Exited(handle.exitCode!!, handle.uptime, !isOnline()))
            retryAt[id] = SystemClock.elapsedRealtime() + current.retryDelayMs
        }
        current = when (current.state) {
            WorkerState.STOPPED -> if (status.containsKey(id)) current else machine.next(current, WorkerEvent.Start)
            WorkerState.BACKOFF -> if (SystemClock.elapsedRealtime() >= (retryAt[id] ?: 0)) machine.next(current, WorkerEvent.RetryDue) else current
            else -> current
        }
        if (current.state == WorkerState.STARTING) {
            current = try {
                if (!host.isAlive(id)) spawn { _ -> }
                machine.next(current, WorkerEvent.Spawned)
            } catch (e: Exception) {
                message.value = "$id: ${e.message}"
                val failures = current.failures + 1
                if (autoRestart && failures <= 8) {
                    val delay = minOf(300_000L, 2_000L shl minOf(failures - 1, 16))
                    retryAt[id] = SystemClock.elapsedRealtime() + delay
                    WorkerStatus(WorkerState.BACKOFF, failures, delay)
                } else WorkerStatus(WorkerState.FAILED, failures)
            }
        }
        status[id] = current
        if (!wasFailed && current.state == WorkerState.FAILED) {
            id.removePrefix("worker-").toLongOrNull()?.takeIf { id.startsWith("worker-") }
                ?.let { dao.worker(it) }?.let { notifyWorkerFailed(it) }
        }
        // A program that finished (auto-restart off) or gave up after repeated failures is no
        // longer desired, so the UI toggle turns off and the service can idle.
        if (current.state == WorkerState.STOPPED || current.state == WorkerState.FAILED) {
            if (id.startsWith("worker-")) id.removePrefix("worker-").toLongOrNull()?.let { dao.workerDesired(it, false) }
        }
    }

    private fun isOnline(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun notifyWorkerFailed(worker: Worker) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(NotificationChannel(
                    "worker-failed", tr("Bot gagal", "Bot failed"), NotificationManager.IMPORTANCE_DEFAULT,
                ))
            }
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, "worker-failed")
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(tr("Bot gagal dijalankan", "Bot failed to run"))
                .setContentText(tr(
                    "${worker.name} berhenti setelah gagal berulang kali. Ketuk untuk membuka HostBox.",
                    "${worker.name} stopped after failing repeatedly. Tap to open HostBox.",
                ))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            manager.notify("worker-failed", worker.id.toInt(), notification)
        }
    }

    private fun nextWakeMillis(minuteOfDay: Int): Long {
        val cal = Calendar.getInstance()
        val nowMinute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        var diff = minuteOfDay - nowMinute
        if (diff <= 0) diff += 1440
        return System.currentTimeMillis() + diff * 60_000L - (cal.get(Calendar.SECOND) * 1000L + cal.get(Calendar.MILLISECOND))
    }

    private fun canExactAlarm(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return false
        return runCatching { alarm.canScheduleExactAlarms() }.getOrDefault(false)
    }

    private fun scheduleWake(atMs: Long) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(context, 42, Intent(context, WakeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (atMs <= 0) {
            if (wakeAlarmAt.getAndSet(0) != 0L) runCatching { alarm.cancel(pending) }
            return
        }
        wakeAlarmAt.set(atMs)
        runCatching {
            if (canExactAlarm()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pending)
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pending)
        }.onFailure { wakeAlarmAt.set(0) }
    }

    /** Bot bawaan Telegram, atau script terpilih yang tidak membawa BOT_TOKEN sendiri. */
    fun usesSavedTelegramToken(worker: Worker): Boolean {
        val envFile = runCatching { paths.guest("${worker.directory}/.env").readText() }.getOrDefault("")
        return BotTokens.usesSavedTelegramToken(worker.directory, worker.id, UiPrefs.tgProfileId, worker.environment, envFile)
    }

    private fun botSecrets(worker: Worker): Map<String, String> = when {
        usesSavedTelegramToken(worker) ->
            listOfNotNull(secrets.get("telegram_token")?.let { "BOT_TOKEN" to it }).toMap()
        worker.directory == "/root/bots/whatsapp" ->
            listOfNotNull(secrets.get("wa_owner")?.let { "OWNER_NUMBER" to it }).toMap()
        worker.directory == ScriptManager.ADMINER_DIR -> mapOf("ADMINER_KEY" to adminerKey())
        else -> emptyMap()
    }

    /** Shared secret between the app and Adminer, created once and kept in the Keystore-backed store. */
    private fun adminerKey(): String = secrets.get("adminer_key") ?: ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }.also { secrets.put("adminer_key", it) }

    /**
     * A one-time sign-in link for Adminer: HMAC-SHA256 over "time:engine", valid for two minutes.
     * Anyone else on the phone can reach the port, but without the key they only get the login form.
     */
    fun adminerLink(postgres: Boolean): String {
        val engine = if (postgres) "postgresql" else "mariadb"
        val time = System.currentTimeMillis() / 1000
        val mac = javax.crypto.Mac.getInstance("HmacSHA256").apply {
            init(javax.crypto.spec.SecretKeySpec(adminerKey().toByteArray(), "HmacSHA256"))
        }
        val signature = mac.doFinal("$time:$engine".toByteArray()).joinToString("") { "%02x".format(it) }
        return "http://127.0.0.1:${ScriptManager.ADMINER_PORT}/#engine=$engine&t=$time&s=$signature&lang=${if (Lang.english) "en" else "id"}"
    }

    private fun portOpen(port: Int) = try {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500); true }
    } catch (e: java.io.IOException) { false }

    suspend fun stopEverything(): Unit = mutex.withLock {
        pairGen.incrementAndGet()
        tunnelGen.incrementAndGet()
        pairingCode.value = null
        pairingStatus.value = ""
        pairingSuccess.value = false
        tunnelUrl.value = null
        scheduleWake(0)
        // Drop queued jobs; the running one (if any) finishes or is stopped by the caller.
        while (jobs.tryReceive().isSuccess) pendingJobs.decrementAndGet()
        dao.allServices().forEach { dao.save(it.copy(desired = false)) }
        dao.allWorkers().forEach { dao.workerDesired(it.id, false); dao.workerStatus(it.id, "STOPPED") }
        status.clear()
        host.stopAll()
        TerminalStore.closeAll()
        check(host.awaitAll()) { tr("Masih ada proses yang belum berhenti", "Some processes have not stopped yet") }
        tunnelUrl.value = null
        val engine = engines.current()
        // Unmounting needs root. Without root there is nothing mounted by us to undo,
        // so a failure here must not block switching the mode off.
        if (engine is ChrootRuntime) {
            runCatching {
                val process = ProcessBuilder("su", "-c", ChrootCommand.unmountScript(paths.rootfs.path))
                    .redirectErrorStream(true).start()
                process.inputStream.bufferedReader().readText()
                process.waitFor()
            }
        }
    }

    /** Runs a finite command and returns when it exits successfully. */
    suspend fun run(id: String, script: String, cwd: String = "/root", env: Map<String, String> = emptyMap(), user: String? = null, onLine: (String) -> Unit = {}) {
        val engine = engines.current()
        engine.check()?.let { error(it) }
        check(paths.installed) { tr("Debian belum terpasang", "Debian is not installed") }
        val handle = host.start(id, engine, script, cwd, env, user, onLine)
        while (handle.exitCode == null) kotlinx.coroutines.delay(200)
        check(handle.exitCode == 0) { tr("Perintah gagal (kode ${handle.exitCode}). Periksa log $id.", "Command failed (code ${handle.exitCode}). Check the $id log.") }
    }

    fun installPreset(preset: Preset) = submit(tr("Memasang ${preset.title}", "Installing ${preset.title}")) { installPresetNow(preset) }

    suspend fun installPresetNow(preset: Preset) {
        var lastError: Exception? = null
        for (attempt in 1..3) {
            try {
                try {
                    run("apt", preset.installScript()) { line -> AptProgress.parse(line)?.let { apt.value = it } }
                } finally { apt.value = null }
                val version = StringBuilder()
                run("dpkg-query", "dpkg-query -W -f='\${Version}' " + preset.packages.first()) { version.append(it) }
                var kilobytes = 0L
                runCatching { run("dpkg-query", preset.sizeScript()) { line -> line.trim().toLongOrNull()?.let { kilobytes = it } } }
                val size = if (kilobytes > 0) " · sekitar ${kilobytes / 1024} MB" else ""
                dao.save(PackageState(preset.name, version.toString().trim() + size, "INSTALLED"))
                return
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e
            }
        }
        dao.save(PackageState(preset.name, "", "FAILED"))
        throw lastError!!
    }

    fun removePreset(preset: Preset) = submit(tr("Menghapus ${preset.title}", "Removing ${preset.title}")) {
        aptVerb.value = tr("Menghapus", "Removing")
        val services = when (preset) {
            Preset.WEB -> listOf(ServiceKind.NGINX, ServiceKind.PHP_FPM)
            Preset.MARIADB -> listOf(ServiceKind.MARIADB)
            Preset.POSTGRESQL -> listOf(ServiceKind.POSTGRESQL)
            Preset.SSH -> listOf(ServiceKind.SSHD)
            else -> emptyList()
        }
        services.forEach { setService(it, false) }
        try {
            run("apt", preset.removeScript()) { line -> AptProgress.parse(line)?.let { apt.value = it } }
        } finally { apt.value = null; aptVerb.value = tr("Memasang", "Installing") }
        dao.save(PackageState(preset.name, "", ""))
    }

    /** Names of what is running, for the notification. */
    suspend fun activeSummary(): String {
        val workers = dao.allWorkers().associate { "worker-${it.id}" to it.name }
        return host.activeIds.map { id ->
            workers[id] ?: when {
                id.startsWith("svc-") -> runCatching { ServiceKind.valueOf(id.removePrefix("svc-")).label }.getOrDefault(id)
                id == "tunnel" -> "tautan publik"
                id == "pair" -> "pairing"
                else -> "pemasangan"
            }
        }.distinct().joinToString(", ")
    }

    fun npmInstall(worker: Worker) = submit(tr("Memasang komponen ${worker.name}", "Installing components for ${worker.name}")) { npmInstallNow(worker) }

    /**
     * Each attempt starts from an empty cache and one connection at a time: parallel cache
     * renames have failed with ENOENT under proot.
     */
    suspend fun npmInstallNow(worker: Worker) {
        // Never replace node_modules under a running process.
        setWorker(worker.id, false)
        run(
            "npm-${worker.id}",
            """
                rm -rf node_modules.bak package-lock.json.bak
                if [ -e node_modules ] || [ -L node_modules ]; then mv node_modules node_modules.bak || exit ${'$'}?; fi
                if [ -e package-lock.json ] || [ -L package-lock.json ]; then mv package-lock.json package-lock.json.bak || exit ${'$'}?; fi
                code=1
                for i in 1 2 3; do
                  rm -rf node_modules package-lock.json /tmp/npm-cache
                  npm install --omit=dev --no-audit --no-fund --maxsockets=1 --cache /tmp/npm-cache
                  code=${'$'}?
                  if [ "${'$'}code" -eq 0 ]; then
                    rm -rf node_modules.bak package-lock.json.bak
                    exit 0
                  fi
                  if [ "${'$'}i" -lt 3 ]; then sleep 5; fi
                done
                rm -rf node_modules package-lock.json /tmp/npm-cache
                if [ -e node_modules.bak ] || [ -L node_modules.bak ]; then mv node_modules.bak node_modules || exit ${'$'}?; fi
                if [ -e package-lock.json.bak ] || [ -L package-lock.json.bak ]; then mv package-lock.json.bak package-lock.json || exit ${'$'}?; fi
                exit "${'$'}code"
            """.trimIndent(),
            worker.directory,
            env = mapOf("PONDOK_L2S" to "0"),
        )
    }

    /**
     * Requests a WhatsApp pairing code without showing a terminal. The number travels in the
     * environment and the code is redacted from the log.
     */
    suspend fun startPairing(number: String) {
        require(number.matches(Regex("\\d{10,15}"))) { tr("Masukkan nomor lengkap diawali kode negara (62), tanpa spasi", "Enter the full number starting with the country code (e.g. 62), no spaces") }
        stopPair()
        val gen = pairGen.incrementAndGet()
        pairingCode.value = null
        pairingSuccess.value = false
        pairingStatus.value = tr("Meminta kode…", "Requesting code…")
        val engine = engines.current()
        engine.check()?.let { error(it) }
        host.start("pair", engine, "exec node index.js --pair", "/root/bots/whatsapp", mapOf("PAIR_NUMBER" to number),
            onLine = onLine@{ line ->
                if (gen != pairGen.get()) return@onLine
                if (line.startsWith("Pairing code: ")) {
                    pairingCode.value = line.removePrefix("Pairing code: ").trim()
                    pairingStatus.value = tr("Masukkan kode ini di WhatsApp", "Enter this code in WhatsApp")
                } else if (line.startsWith("PAIRED")) {
                    pairingSuccess.value = true
                    pairingCode.value = null
                    pairingStatus.value = tr("Berhasil tersambung", "Connected successfully")
                }
            },
            onExit = onExit@{ code ->
                if (gen != pairGen.get()) return@onExit
                pairingCode.value = null
                if (!pairingSuccess.value) pairingStatus.value = tr("Gagal atau kode kedaluwarsa. Silakan minta kode baru.", "Failed or the code expired. Please request a new code.")
            })
        wakeService()
    }

    /**
     * Pairs an imported script without a terminal: its command runs with the number already on
     * stdin, and the pairing code it prints is picked up from the output. Scripts that were
     * paired earlier keep their session folder, so this is only needed the first time.
     */
    suspend fun startProfilePairing(worker: Worker, number: String) {
        require(number.matches(Regex("\\d{10,15}"))) { tr("Masukkan nomor lengkap diawali kode negara (62), tanpa spasi", "Enter the full number starting with the country code (e.g. 62), no spaces") }
        stopPair()
        val gen = pairGen.incrementAndGet()
        pairingCode.value = null
        pairingSuccess.value = false
        pairingStatus.value = tr("Meminta kode…", "Requesting code…")
        val engine = engines.current()
        engine.check()?.let { error(it) }
        val env = Validate.parseEnv(worker.environment) + botSecrets(worker) + ("PAIR_NUMBER" to number)
        // The number is piped to stdin so scripts that ask for it with readline work without a TTY.
        val command = "printf '%s\\n' \"\$PAIR_NUMBER\" | " + worker.command
        host.start("pair", engine, command, worker.directory, env,
            onLine = onLine@{ line ->
                if (gen != pairGen.get()) return@onLine
                val code = pairingCodePattern.find(line)?.groupValues?.getOrNull(1)
                if (code != null) {
                    pairingCode.value = code.uppercase()
                    pairingStatus.value = tr("Masukkan kode ini di WhatsApp", "Enter this code in WhatsApp")
                } else if (pairedPattern.containsMatchIn(line)) {
                    pairingSuccess.value = true
                    pairingCode.value = null
                    pairingStatus.value = tr("Berhasil tersambung", "Connected successfully")
                }
            },
            onExit = onExit@{ code ->
                if (gen != pairGen.get()) return@onExit
                pairingCode.value = null
                if (!pairingSuccess.value) pairingStatus.value = tr("Gagal atau kode kedaluwarsa. Silakan minta kode baru.", "Failed or the code expired. Please request a new code.")
            })
        wakeService()
    }

    /** Stops the pairing process (built-in or profile) and waits for it to be gone. */
    suspend fun stopPair() {
        pairGen.incrementAndGet()
        pairingCode.value = null
        host.stop("pair")
    }

    private val pairingCodePattern = Regex("(?i)(?:pairing\\s*code|kode\\s*pairing)\\s*[:=]?\\s*([A-Za-z0-9][A-Za-z0-9-]{3,})")
    private val pairedPattern = Regex("(?i)(bot terhubung|berhasil tersambung|connection open|paired successfully|successfully paired|pairing successful)")

    /** SQL travels in the environment so it never appears in argv or logs. */
    suspend fun sql(postgres: Boolean, database: String?, statement: String): String {
        database?.let { require(Validate.isDatabaseName(it) || it == "postgres") { tr("Nama database tidak valid", "Invalid database name") } }
        val output = StringBuilder()
        val script = if (postgres) "printf '%s' \"\$PONDOK_SQL\" | psql -h /tmp -v ON_ERROR_STOP=1 -At -d ${database ?: "postgres"}"
        else "printf '%s' \"\$PONDOK_SQL\" | mariadb --socket=/run/mysqld/mysqld.sock -N ${database.orEmpty()}"
        try {
            run("sql", script, env = mapOf("PONDOK_SQL" to statement), user = if (postgres) "postgres" else null) { output.appendLine(it) }
        } catch (e: IllegalStateException) {
            val reason = output.lines().filter { LogFilter.keep(it) && it.isNotBlank() }.takeLast(6).joinToString("\n")
            throw IllegalStateException(Redactor.clean(reason).ifBlank { tr("Layanan database belum berjalan atau menolak akses.", "The database service isn't running or refused access.") })
        } finally {
            host.log("sql").delete() // query results may contain user data
        }
        return output.toString()
    }

    suspend fun createProject(name: String, port: Int) {
        val lan = settings.runtimeNow().lanAccess
        val config = Nginx.site(name, port, lan)
        require(ServiceKind.values().none { it.port == port } && port != ScriptManager.ADMINER_PORT) { tr("Port sudah digunakan oleh layanan bawaan", "This port is used by a built-in service") }
        require(dao.projects().first().none { it.port == port && it.name != name }) { tr("Port sudah dipakai proyek lain", "This port is already used by another project") }
        paths.guest("/var/www/$name").mkdirs()
        val index = paths.guest("/var/www/$name/index.php")
        if (!index.exists()) index.writeText("<?php echo 'Proyek $name aktif';\n")
        paths.guest("/etc/nginx/pondok").mkdirs()
        paths.guest("/etc/nginx/pondok/$name.conf").writeText(config)
        dao.save(Project(name, port))
        restartNginx()
    }

    suspend fun setProject(project: Project, enabled: Boolean) {
        val file = paths.guest("/etc/nginx/pondok/${project.name}.conf")
        if (enabled) file.writeText(Nginx.site(project.name, project.port, settings.runtimeNow().lanAccess)) else file.delete()
        dao.save(project.copy(enabled = enabled))
        restartNginx()
    }

    suspend fun deleteProject(project: Project, deleteFiles: Boolean) {
        require(Validate.isName(project.name))
        paths.guest("/etc/nginx/pondok/${project.name}.conf").delete()
        if (deleteFiles) paths.guest("/var/www/${project.name}").deleteRecursivelySafe()
        dao.deleteProject(project.name)
        restartNginx()
    }

    private fun restartNginx() {
        val id = "svc-NGINX"
        if (host.isAlive(id)) { host.stop(id); status.remove(id) }
    }

    fun installTunnel() = submit(tr("Memasang cloudflared", "Installing cloudflared")) {
        aptVerb.value = tr("Memasang", "Installing")
        try {
            run("apt", """
                set -e
                export DEBIAN_FRONTEND=noninteractive
                apt-get -o APT::Status-Fd=1 update && apt-get -o APT::Status-Fd=1 install -y ca-certificates curl
                mkdir -p /usr/share/keyrings
                curl -fsSL https://pkg.cloudflare.com/cloudflare-main.gpg -o /usr/share/keyrings/cloudflare-main.gpg
                echo 'deb [signed-by=/usr/share/keyrings/cloudflare-main.gpg] https://pkg.cloudflare.com/cloudflared any main' > /etc/apt/sources.list.d/cloudflared.list
                apt-get -o APT::Status-Fd=1 update && apt-get -o APT::Status-Fd=1 install -y cloudflared
            """.trimIndent()) { line -> AptProgress.parse(line)?.let { apt.value = it } }
        } finally { apt.value = null }
        recordTunnelVersion()
    }

    /** Stores "version · size" so the screen can show what is installed. */
    suspend fun recordTunnelVersion() {
        val out = StringBuilder()
        run("dpkg-query", "dpkg-query -W -f='\${Version} \${Installed-Size}' cloudflared") { out.append(it) }
        val (version, kb) = out.toString().trim().split(' ').let { it.first() to (it.getOrNull(1)?.toLongOrNull() ?: 0) }
        dao.save(PackageState("TUNNEL", "$version" + if (kb > 0) " · sekitar ${kb / 1024} MB" else "", "INSTALLED"))
    }

    fun removeTunnel() = submit(tr("Menghapus cloudflared", "Removing cloudflared")) {
        stopTunnel()
        aptVerb.value = tr("Menghapus", "Removing")
        try {
            run("apt", "export DEBIAN_FRONTEND=noninteractive; apt-get -o APT::Status-Fd=1 remove -y cloudflared; rm -f /etc/apt/sources.list.d/cloudflared.list") { line ->
                AptProgress.parse(line)?.let { apt.value = it }
            }
        } finally { apt.value = null; aptVerb.value = tr("Memasang", "Installing") }
        dao.save(PackageState("TUNNEL", "", ""))
    }

    /** Only web project ports may be published; shells, files and databases never are. */
    suspend fun startTunnel(port: Int, named: Boolean) {
        val allowed = setOf(8080) + allowedProjectPorts()
        require(named || port in allowed) { tr("Hanya port proyek web yang dapat dipublikasikan", "Only web projects can be published") }
        stopTunnel()
        val gen = tunnelGen.incrementAndGet()
        val env = if (named) mapOf("TUNNEL_TOKEN" to (secrets.get("tunnel_token") ?: error(tr("Token belum disimpan", "No token saved yet")))) else emptyMap()
        val command = if (named) "exec cloudflared tunnel --no-autoupdate run"
        else "exec cloudflared tunnel --no-autoupdate --url http://127.0.0.1:$port"
        host.start("tunnel", engines.current(), command, env = env,
            onLine = onLine@{ line ->
                if (gen != tunnelGen.get()) return@onLine
                Validate.findTunnelUrl(line)?.let { tunnelUrl.value = it }
            },
            onExit = onExit@{ code ->
                if (gen != tunnelGen.get()) return@onExit
                tunnelUrl.value = null
                if (code != 0) message.value = tr("Tunnel gagal dijalankan (kode $code). Periksa log tunnel.", "The tunnel failed to start (code $code). Check the tunnel log.")
            })
        wakeService()
    }

    private suspend fun allowedProjectPorts(): Set<Int> = dao.projects().first().filter { it.enabled }.map { it.port }.toSet()

    fun stopTunnel() { tunnelGen.incrementAndGet(); host.stop("tunnel"); tunnelUrl.value = null }
}
