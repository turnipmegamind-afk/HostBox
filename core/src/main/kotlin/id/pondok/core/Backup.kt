package id.pondok.core

import java.io.File
import java.io.IOException

object BackupRotation {
    private val NAME = Regex("backup-\\d{8}-\\d{6}\\.zip")

    fun fileName(timestamp: String) = "backup-$timestamp.zip"

    /** Deletes the oldest app-created backups beyond [keep]; other files are left alone. */
    fun rotate(directory: File, keep: Int = 7): List<File> {
        require(keep >= 1)
        val old = directory.listFiles { f -> f.isFile && NAME.matches(f.name) }.orEmpty()
            .sortedByDescending { it.name }.drop(keep)
        return old.filter { it.delete() }
    }
}

/**
 * Replaces several directories with staged copies. If any step fails, every
 * directory already swapped is put back.
 */
class RestoreTransaction(
    private val rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) },
    /** Android callers pass a symlink-aware delete. */
    private val delete: (File) -> Unit = { it.deleteRecursively() },
) {

    data class Swap(val staged: File, val target: File)

    fun apply(swaps: List<Swap>) {
        val done = ArrayList<Pair<Swap, File?>>()
        try {
            for (swap in swaps) {
                var previous: File? = null
                if (swap.target.exists()) {
                    previous = File(swap.target.path + ".before-restore")
                    delete(previous)
                    if (!rename(swap.target, previous)) throw IOException("Cannot set aside ${swap.target.name}")
                }
                done.add(swap to previous)
                swap.target.parentFile?.mkdirs()
                if (!rename(swap.staged, swap.target)) throw IOException("Cannot restore ${swap.target.name}")
            }
        } catch (e: Exception) {
            for ((swap, previous) in done.asReversed()) {
                if (previous == null || previous.exists()) {
                    if (swap.target.exists() && !swap.staged.exists()) rename(swap.target, swap.staged)
                    if (previous != null) rename(previous, swap.target)
                }
            }
            throw IOException("Restore rolled back: ${e.message}", e)
        }
        done.forEach { it.second?.let(delete) }
    }
}
