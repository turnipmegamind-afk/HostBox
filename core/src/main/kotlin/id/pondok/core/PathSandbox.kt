package id.pondok.core

import java.io.File

/** Filesystem operations that differ between Android (android.system.Os) and the JVM. */
interface FsOps {
    /** Returns the link target, or null when [file] is not a symlink. */
    fun readLink(file: File): String?
    fun symlink(target: String, link: File)
    fun chmod(file: File, mode: Int)
}

class UnsafePathException(message: String) : SecurityException(message)

/**
 * Resolves guest paths inside [root]. Symlinks are followed the way a chroot would:
 * absolute targets restart at [root]. Any attempt to climb above [root] is rejected.
 */
class PathSandbox(private val root: File, private val fs: FsOps) {

    fun resolve(path: String, followLast: Boolean = true): File {
        if (path.indexOf('\u0000') >= 0) throw UnsafePathException("NUL byte in path")
        val pending = ArrayDeque(path.split('/'))
        val done = ArrayList<String>()
        var hops = 0
        while (pending.isNotEmpty()) {
            val part = pending.removeFirst()
            when (part) {
                "", "." -> Unit
                ".." -> if (done.isEmpty()) throw UnsafePathException("Path escapes root: $path")
                        else done.removeAt(done.lastIndex)
                else -> {
                    done.add(part)
                    val isLast = pending.all { it.isEmpty() || it == "." }
                    val target = if (isLast && !followLast) null else fs.readLink(fileOf(done))
                    if (target != null) {
                        if (++hops > 32) throw UnsafePathException("Symlink loop: $path")
                        done.removeAt(done.lastIndex)
                        if (target.startsWith("/")) done.clear()
                        target.split('/').asReversed().forEach { pending.addFirst(it) }
                    }
                }
            }
        }
        return fileOf(done)
    }

    private fun fileOf(parts: List<String>): File =
        if (parts.isEmpty()) root else File(root, parts.joinToString("/"))

    companion object {
        /** Normalises an archive entry name; rejects absolute paths and "..". */
        fun cleanEntryName(name: String): String {
            if (name.startsWith("/") || name.contains('\\') || name.contains('\u0000')) {
                throw UnsafePathException("Illegal entry name: $name")
            }
            val parts = name.split('/').filter { it.isNotEmpty() && it != "." }
            if (parts.any { it == ".." }) throw UnsafePathException("Traversal in entry: $name")
            return parts.joinToString("/")
        }
    }
}
