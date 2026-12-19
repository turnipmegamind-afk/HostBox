package id.pondok.server.runtime

import id.pondok.server.tr
import id.pondok.core.Names
import id.pondok.core.PathSandbox
import id.pondok.core.SourceNode
import id.pondok.core.TreeImport
import java.io.File
import java.io.InputStream
import java.io.OutputStream

data class Entry(val path: String, val name: String, val directory: Boolean, val link: Boolean, val bytes: Long)

/** All paths are guest paths ("/root/x"); nothing outside the rootfs is reachable. */
class FileManager(private val paths: RuntimePaths) {
    private fun box() = PathSandbox(paths.rootfs, AndroidFs)
    private fun follow(path: String) = box().resolve(path)
    /** The entry itself, so that deleting or renaming a link never touches its target. */
    private fun entry(path: String): File = box().resolve(path, followLast = false).also {
        require(it != paths.rootfs) { tr("Folder root tidak boleh diubah", "The root folder can't be changed") }
    }
    private fun child(dir: String, name: String): String {
        require(name.isNotBlank() && '/' !in name && name != "." && name != "..") { tr("Nama tidak valid", "Invalid name") }
        return dir.trimEnd('/') + "/" + name
    }

    fun list(dir: String): List<Entry> = follow(dir).listFiles().orEmpty().map {
        val link = AndroidFs.readLink(it) != null
        Entry(dir.trimEnd('/') + "/" + it.name, it.name, it.isDirectory, link, if (it.isFile) it.length() else 0)
    }.sortedWith(compareByDescending<Entry> { it.directory }.thenBy { it.name })

    fun read(path: String): String {
        val file = follow(path)
        require(file.isFile && file.length() <= 512 * 1024) { tr("Hanya berkas teks hingga 512 KB yang dapat dibuka", "Only text files up to 512 KB can be opened") }
        return file.readText().also { require('\u0000' !in it) { tr("Berkas biner tidak dapat dibuka", "Binary files can't be opened") } }
    }
    fun write(path: String, text: String) = follow(path).writeText(text)
    fun createDirectory(dir: String, name: String) { follow(child(dir, name)).mkdirs() }
    fun createFile(dir: String, name: String): String {
        val path = child(dir, name)
        require(entry(path).createNewFile()) { tr("Berkas sudah ada", "The file already exists") }
        return path
    }
    /** Copies a picked folder into [dir], adding a number when the name is taken. */
    fun importFolder(dir: String, source: SourceNode): Int {
        val base = source.name.ifBlank { "folder" }
        var target = entry(child(dir, base))
        var number = 2
        while (target.exists()) target = entry(child(dir, "$base-${number++}"))
        return TreeImport.copy(source, target, AndroidFs)
    }
    fun delete(path: String) = entry(path).deleteRecursivelySafe()
    fun rename(path: String, newName: String) {
        val target = entry(child(path.substringBeforeLast('/'), newName))
        require(!target.exists()) { tr("Nama sudah digunakan", "That name is already in use") }
        require(entry(path).renameTo(target)) { tr("Gagal mengganti nama", "Could not rename") }
    }
    enum class Conflict { REPLACE, SKIP, KEEP_BOTH }

    /** Copies or moves several entries into [toDir]. */
    fun paste(sources: List<String>, toDir: String, move: Boolean, conflict: Conflict) {
        for (path in sources) {
            val source = entry(path)
            var name = path.substringAfterLast('/')
            var target = entry(child(toDir, name))
            val same = target.canonicalPath == source.canonicalPath
            require(!target.canonicalPath.startsWith(source.canonicalPath + "/")) { tr("Folder tidak dapat dimasukkan ke dalam dirinya sendiri", "A folder can't be placed inside itself") }
            if (same && (move || conflict != Conflict.KEEP_BOTH)) continue
            var aside: File? = null
            if (target.exists() || AndroidFs.readLink(target) != null) when (conflict) {
                Conflict.SKIP -> continue
                Conflict.KEEP_BOTH -> {
                    name = Names.free(name) { entry(child(toDir, it)).exists() }
                    target = entry(child(toDir, name))
                }
                Conflict.REPLACE -> {
                    require(!source.canonicalPath.startsWith(target.canonicalPath + "/")) { tr("Berkas sumber berada di dalam folder tujuan", "The source is inside the destination") }
                    // Set the old one aside until the new one is in place.
                    aside = File(target.path + ".lama-tmp").also { it.deleteRecursivelySafe(); require(target.renameTo(it)) { tr("Gagal menimpa $name", "Could not replace $name") } }
                }
            }
            try {
                if (move) require(source.renameTo(target)) { tr("Gagal memindahkan $name", "Could not move $name") } else copyTree(source, target)
            } catch (e: Exception) {
                aside?.let { target.deleteRecursivelySafe(); it.renameTo(target) }
                throw e
            }
            aside?.deleteRecursivelySafe()
        }
    }
    private fun copyTree(source: File, target: File) {
        val link = AndroidFs.readLink(source)
        when {
            link != null -> AndroidFs.symlink(link, target)
            source.isDirectory -> { target.mkdirs(); source.listFiles()?.forEach { copyTree(it, File(target, it.name)) } }
            else -> source.copyTo(target)
        }
    }
    fun import(dir: String, name: String, input: InputStream) {
        val target = entry(child(dir, Names.free(name) { entry(child(dir, it)).exists() }))
        input.use { source -> target.outputStream().use { source.copyTo(it) } }
    }
    fun export(path: String, output: OutputStream) = follow(path).inputStream().use { input -> output.use { input.copyTo(it) } }
}
