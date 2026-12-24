package id.pondok.core

import java.io.File
import java.io.IOException
import java.io.InputStream

/** A folder or file picked by the user. Names come from another app and are not trusted. */
interface SourceNode {
    val name: String
    val isDirectory: Boolean
    fun children(): List<SourceNode>
    fun open(): InputStream
}

object TreeImport {
    /** Copies the contents of [source] into [destination] and returns the number of files. */
    fun copy(
        source: SourceNode,
        destination: File,
        fs: FsOps,
        limits: ExtractLimits = ExtractLimits(),
        skip: (String) -> Boolean = { false },
    ): Int {
        destination.mkdirs()
        val sandbox = PathSandbox(destination, fs)
        var entries = 0
        var files = 0
        var bytes = 0L
        fun walk(node: SourceNode, prefix: String, depth: Int) {
            if (depth > 40) throw IOException("Folder terlalu dalam")
            for (child in node.children()) {
                val name = child.name
                if (name.isEmpty() || name == "." || name == ".." || '/' in name || '\u0000' in name) {
                    throw UnsafePathException("Nama tidak aman: $name")
                }
                val path = if (prefix.isEmpty()) name else "$prefix/$name"
                if (skip(path)) continue
                if (++entries > limits.maxEntries) throw IOException("Terlalu banyak berkas")
                val target = sandbox.resolve(path, followLast = false)
                if (fs.readLink(target) != null) throw UnsafePathException("Menimpa symlink: $path")
                if (child.isDirectory) {
                    target.mkdirs()
                    walk(child, path, depth + 1)
                } else {
                    child.open().use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                bytes += n
                                if (bytes > limits.maxBytes) throw IOException("Folder terlalu besar")
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    files++
                }
            }
        }
        walk(source, "", 0)
        return files
    }
}
