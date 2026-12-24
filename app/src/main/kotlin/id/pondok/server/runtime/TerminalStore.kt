package id.pondok.server.runtime

import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Keeps PTY sessions alive independently of the Activity. Screen content is never logged. */
object TerminalStore {
    // Opened from the UI thread, closed from the runtime's worker thread.
    private val sessions = ConcurrentHashMap<String, TerminalSession>()
    val activeCount get() = sessions.values.count { it.isRunning }

    suspend fun open(key: String, engine: RuntimeEngine, initialCommand: String?, client: TerminalSessionClient): TerminalSession {
        sessions[key]?.takeIf { it.isRunning }?.let { it.updateTerminalSessionClient(client); return it }
        withContext(Dispatchers.IO) { engine.check() }?.let { error(it) }
        val shell = listOf("/bin/bash", "--login")
        val command = engine.command(shell)
        val env = command.env.map { "${it.key}=${it.value}" }.toTypedArray()
        val executable = if (engine.id == "chroot") "/system/bin/sh" else command.argv.first()
        val args = if (engine.id == "chroot") arrayOf("sh", "-c", "exec su") else command.argv.toTypedArray()
        val session = TerminalSession(executable, "/", args, env, 4000, client)
        sessions[key] = session
        // The emulator starts on first layout; input written earlier is dropped, so the view sends this.
        val boot = engine.stdin(shell, "/root", emptyMap(), null)
        pending[key] = listOfNotNull(boot, initialCommand?.plus("\n"))
        return session
    }

    private val pending = ConcurrentHashMap<String, List<String>>()
    fun takeInitialInput(key: String): List<String> = pending.remove(key).orEmpty()

    fun isRunning(key: String): Boolean = sessions[key]?.isRunning == true

    fun hasRunningScript(): Boolean = sessions.any { (key, session) -> key.startsWith("script-") && session.isRunning }

    /** Ends the session (and whatever it runs) and forgets it, so the next open starts fresh. */
    fun close(key: String) {
        val session = sessions.remove(key) ?: return
        pending.remove(key)
        // pid is 0 until the view starts the process; killing pid 0 would kill the app itself.
        if (session.pid > 0) session.finishIfRunning()
    }

    fun closeAll() {
        // pid is 0 until the view starts the process; killing pid 0 would kill the app itself.
        sessions.values.forEach { if (it.pid > 0) it.finishIfRunning() }
        sessions.clear()
    }
}
