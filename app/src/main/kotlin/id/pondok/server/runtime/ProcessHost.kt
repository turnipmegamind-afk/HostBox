package id.pondok.server.runtime

import id.pondok.server.tr
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import id.pondok.core.LogFilter
import id.pondok.core.ProcessTree
import id.pondok.core.HostCommand
import id.pondok.core.Redactor
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** Owns every background Linux process and writes its redacted output to a log file. */
class ProcessHost(private val paths: RuntimePaths) {
    class Handle(val process: Process, val startedAt: Long, val rootMode: Boolean) {
        val uptime get() = SystemClock.elapsedRealtime() - startedAt
        @Volatile var exitCode: Int? = null
    }

    private val running = ConcurrentHashMap<String, Handle>()

    fun log(id: String) = File(paths.logs, "$id.log")
    fun handle(id: String) = running[id]
    fun isAlive(id: String) = running[id]?.let { it.exitCode == null } == true
    val activeCount get() = running.values.count { it.exitCode == null }

    fun start(
        id: String,
        engine: RuntimeEngine,
        script: String,
        cwd: String = "/root",
        env: Map<String, String> = emptyMap(),
        user: String? = null,
        onLine: (String) -> Unit = {},
        onExit: (Int) -> Unit = {},
    ): Handle {
        check(!isAlive(id)) { tr("$id sudah berjalan", "$id is already running") }
        val root = engine.id == "chroot"
        // Under su the child is not reachable by Process.destroy(), so record its process group.
        val pidFile = "/tmp/pondok-$id.pid"
        val body = if (root) "echo \$\$ > $pidFile; $script" else script
        val argv = (if (root) listOf("/usr/bin/setsid", "-w") else emptyList()) + listOf("/bin/bash", "-c", body)
        reap(id) // leftovers from an earlier run would hold the port or the bot session
        val tagged = env + ("PONDOK_JOB" to id)
        val command: HostCommand = engine.command(argv, cwd, tagged, user)
        val builder = ProcessBuilder(command.argv).redirectErrorStream(true)
        if (command.env.isNotEmpty()) builder.environment().apply { clear(); putAll(command.env) }
        val process = builder.start()
        engine.stdin(argv, cwd, tagged, user)?.let { process.outputStream.write(it.toByteArray()); process.outputStream.close() }
        val handle = Handle(process, SystemClock.elapsedRealtime(), root)
        running[id] = handle
        val log = log(id)
        log.appendText("--- mulai " + java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " ---\n")
        thread(name = "log-$id") {
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.filter(LogFilter::keep).forEach { raw ->
                        onLine(raw)
                        if (log.length() > 2_000_000) log.renameTo(File(log.path + ".1"))
                        log.appendText(Redactor.clean(raw) + "\n")
                    }
                }
            } catch (e: java.io.IOException) {
                // stop() closes the pipe while this thread is reading it. Uncaught, that crashed the app.
            }
            val code = process.waitFor()
            // Record how the program ended. 128+N means it was killed by signal N (137 = killed by Android or out of memory).
            runCatching {
                log.appendText("--- " + tr("berhenti dengan kode $code", "stopped with code $code") +
                    (if (code > 128) tr(" (dihentikan sinyal ${code - 128})", " (killed by signal ${code - 128})") else "") + " ---\n")
            }
            handle.exitCode = code
            onExit(code)
        }
        return handle
    }

    /** Blocks until the job is gone; call it off the main thread. */
    fun stop(id: String) {
        val handle = running[id]
        if (handle != null && handle.rootMode && handle.exitCode == null) {
            val pidFile = File(paths.rootfs, "tmp/pondok-$id.pid").path
            ProcessBuilder("su", "-c", "kill -TERM -- -\$(cat '$pidFile') 2>/dev/null").start().waitFor()
        }
        reap(id)
        handle ?: return
        handle.process.destroy()
        val end = SystemClock.elapsedRealtime() + 3_000
        while (handle.exitCode == null && SystemClock.elapsedRealtime() < end) Thread.sleep(50)
    }

    /** Asks the programs to quit, then kills whatever is left, proot included. */
    private fun reap(id: String) {
        fun find() = ProcessTree.select(ProcessTree.scan(File("/proc"), "PONDOK_JOB=$id"), android.os.Process.myPid())
        fun signal(pid: Int, number: Int) = try { Os.kill(pid, number) } catch (e: ErrnoException) { /* already gone */ }
        val first = find()
        if (first.all.isEmpty()) return
        first.others.forEach { signal(it, OsConstants.SIGTERM) }
        val end = SystemClock.elapsedRealtime() + 6_000
        while (find().others.isNotEmpty() && SystemClock.elapsedRealtime() < end) Thread.sleep(200)
        find().all.forEach { signal(it, OsConstants.SIGKILL) }
    }

    val activeIds get() = running.filterValues { it.exitCode == null }.keys.sorted()

    fun oldestUptime(): Long = running.values.filter { it.exitCode == null }.maxOfOrNull { it.uptime } ?: 0L

    /** The most recently written log and its last lines, for the home screen. */
    fun latestLog(lines: Int = 3): Pair<String, String>? {
        val file = paths.logs.listFiles { f -> f.name.endsWith(".log") && f.name !in setOf("sql.log", "crash.log") && f.length() > 0 }
            ?.maxByOrNull { it.lastModified() } ?: return null
        val id = file.name.removeSuffix(".log")
        return id to tail(id, lines)
    }

    fun clearLog(id: String) { log(id).writeText(""); File(log(id).path + ".1").delete() }

    fun stopAll() = running.keys.toList().forEach(::stop)

    /** Blocks until all processes exit or the timeout passes. */
    fun awaitAll(timeoutMs: Long = 10_000): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (activeCount > 0 && SystemClock.elapsedRealtime() < end) Thread.sleep(100)
        return activeCount == 0
    }

    fun tail(id: String, lines: Int = 200): String =
        log(id).takeIf { it.isFile }?.let { file ->
            java.io.RandomAccessFile(file, "r").use { raf ->
                raf.seek(maxOf(0, raf.length() - 64_000))
                val bytes = ByteArray((raf.length() - raf.filePointer).toInt()).also { raf.readFully(it) }
                String(bytes).lines().takeLast(lines).joinToString("\n")
            }
        }.orEmpty()
}
