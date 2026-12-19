package id.pondok.core

import java.io.File

/**
 * Finds every live process that belongs to one job. proot ignores SIGTERM, so ending the
 * proot process alone leaves the programs inside running.
 */
object ProcessTree {
    data class Info(val pid: Int, val parent: Int, val tracer: Int, val marked: Boolean)
    /** [tracers] are the proot processes; [others] are the programs running under them. */
    data class Members(val tracers: Set<Int>, val others: Set<Int>) {
        val all get() = tracers + others
    }

    /** Marked processes plus everything they started or trace, even if reparented. */
    fun select(processes: List<Info>, self: Int): Members {
        val found = processes.filter { it.marked && it.pid != self }.map { it.pid }.toHashSet()
        do {
            val more = processes.filter { it.pid != self && it.pid !in found && (it.parent in found || it.tracer in found) }
            more.forEach { found.add(it.pid) }
        } while (more.isNotEmpty())
        val tracers = processes.filter { it.pid in found }.map { it.tracer }.filter { it in found }.toSet()
        return Members(tracers, found - tracers)
    }

    fun scan(proc: File, marker: String): List<Info> = proc.list().orEmpty().mapNotNull { name ->
        val pid = name.toIntOrNull() ?: return@mapNotNull null
        try {
            val status = File(proc, "$name/status").readLines().associate { it.substringBefore(':') to it.substringAfter(':').trim() }
            if (status["State"]?.startsWith("Z") == true) return@mapNotNull null
            // Other apps' files are unreadable, which simply leaves them unmarked.
            val marked = runCatching { marker in File(proc, "$name/environ").readText().split('\u0000') }.getOrDefault(false)
            Info(pid, status["PPid"]?.toInt() ?: 0, status["TracerPid"]?.toInt() ?: 0, marked)
        } catch (e: java.io.IOException) {
            null
        }
    }
}

/** Drops lines that are noise to the user. */
object LogFilter {
    private val noise = listOf(
        Regex("^proot (warning|info):.*"),
        // Produced by the app's own port health checks.
        Regex(".*Aborted connection .*user: 'unauthenticated'.*"),
        Regex("^Connection closed by 127\\.0\\.0\\.1 port \\d+.*"),
    )
    fun keep(line: String) = noise.none { it.matches(line) }
}

object Names {
    /** "foto.jpg" becomes "foto (2).jpg" until [taken] says the name is free. */
    fun free(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var number = 2
        while (taken("$base ($number)$extension")) number++
        return "$base ($number)$extension"
    }
}
