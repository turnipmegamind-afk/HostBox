package id.pondok.core

import java.io.File

/** Finds WhatsApp session folders without following symlinks or touching the script folder itself. */
object WhatsAppSessions {
    private val NAMED = setOf("sesi", "session")

    private fun hasAccount(dir: File, fs: FsOps): Boolean {
        if (fs.readLink(dir) != null || !dir.isDirectory) return false
        val creds = File(dir, "creds.json")
        if (fs.readLink(creds) != null || !creds.isFile) return false
        return runCatching { "\"account\"" in creds.readText() }.getOrDefault(false)
    }

    fun hasSession(root: File, fs: FsOps): Boolean {
        if (fs.readLink(root) != null || !root.isDirectory) return false
        return root.listFiles().orEmpty().any { hasAccount(it, fs) }
    }

    fun sessionDirs(root: File, fs: FsOps): List<File> {
        if (fs.readLink(root) != null || !root.isDirectory) return emptyList()
        return root.listFiles().orEmpty().filter { it.name in NAMED || hasAccount(it, fs) }
    }
}
