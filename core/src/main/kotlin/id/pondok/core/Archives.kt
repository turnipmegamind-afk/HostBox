package id.pondok.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

data class ExtractLimits(val maxEntries: Int = 20_000, val maxBytes: Long = 1L shl 30)

/** Extracts user-supplied ZIP files. Symlinks are never created from a ZIP. */
object SafeZip {
    fun extract(
        input: InputStream,
        destination: File,
        fs: FsOps,
        limits: ExtractLimits = ExtractLimits(),
        skip: (String) -> Boolean = { false },
    ): Int {
        destination.mkdirs()
        val sandbox = PathSandbox(destination, fs)
        var count = 0
        var seen = 0
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // Skipped entries (node_modules) only count against a much higher ceiling.
                if (++seen > maxOf(limits.maxEntries, 200_000)) throw IOException("ZIP has too many entries")
                val name = PathSandbox.cleanEntryName(entry.name)
                if (name.isEmpty() || skip(name)) continue
                if (++count > limits.maxEntries) throw IOException("ZIP has too many entries")
                val target = sandbox.resolve(name, followLast = false)
                if (fs.readLink(target) != null) throw UnsafePathException("Entry overwrites a symlink: $name")
                if (entry.isDirectory) {
                    target.mkdirs()
                    continue
                }
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        // Count real bytes; ZIP headers can lie about sizes.
                        if (total > limits.maxBytes) throw IOException("ZIP expands beyond the size limit")
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
        return count
    }
}

/** Minimal ustar/GNU/pax reader for rootfs layers. Input must already be decompressed. */
object SafeTar {
    fun extract(
        input: InputStream,
        destination: File,
        fs: FsOps,
        limits: ExtractLimits = ExtractLimits(maxEntries = 200_000, maxBytes = 4L shl 30),
        onEntry: (Int) -> Unit = {},
    ) {
        destination.mkdirs()
        val sandbox = PathSandbox(destination, fs)
        val header = ByteArray(512)
        var longName: String? = null
        var longLink: String? = null
        var count = 0
        var total = 0L
        while (readBlock(input, header)) {
            if (header.all { it == 0.toByte() }) break
            val size = number(header, 124, 12)
            if (size < 0) throw IOException("Corrupt tar header")
            val type = header[156].toInt().toChar()
            if (type == 'L' || type == 'K' || type == 'x' || type == 'g') {
                if (size > 1 shl 20) throw IOException("Oversized tar metadata")
                val data = ByteArray(size.toInt()).also { readFully(input, it, it.size) }
                skipBytes(input, padding(size))
                when (type) {
                    'L' -> longName = String(data).trimEnd('\u0000')
                    'K' -> longLink = String(data).trimEnd('\u0000')
                    'x' -> parsePax(data).let { p -> p["path"]?.let { longName = it }; p["linkpath"]?.let { longLink = it } }
                }
                continue
            }
            val prefix = if (text(header, 257, 5) == "ustar") text(header, 345, 155) else ""
            val rawName = longName ?: text(header, 0, 100).let { if (prefix.isEmpty()) it else "$prefix/$it" }
            val link = longLink ?: text(header, 157, 100)
            longName = null
            longLink = null
            val mode = (number(header, 100, 8).toInt()) and 0x1FF
            if (++count > limits.maxEntries) throw IOException("Archive has too many entries")
            total += size
            if (total > limits.maxBytes) throw IOException("Archive is too large")

            val name = PathSandbox.cleanEntryName(rawName)
            var consumed = 0L
            if (name.isNotEmpty()) {
                val target = sandbox.resolve(name, followLast = false)
                target.parentFile?.mkdirs()
                when (type) {
                    '5' -> {
                        target.mkdirs()
                        fs.chmod(target, mode or 0x1C0) // keep the owner able to write
                    }
                    '0', '\u0000', '7' -> {
                        removeExisting(target, fs)
                        target.outputStream().use { out ->
                            val buffer = ByteArray(65536)
                            var left = size
                            while (left > 0) {
                                val n = minOf(left, buffer.size.toLong()).toInt()
                                readFully(input, buffer, n)
                                out.write(buffer, 0, n)
                                left -= n
                            }
                        }
                        consumed = size
                        fs.chmod(target, mode or 0x180)
                    }
                    '2' -> {
                        checkLinkTarget(name, link)
                        removeExisting(target, fs)
                        fs.symlink(link, target)
                    }
                    '1' -> {
                        // Android forbids hard links in app storage, so copy instead.
                        val source = sandbox.resolve(PathSandbox.cleanEntryName(link))
                        if (!source.isFile) throw IOException("Hard link target missing: $link")
                        removeExisting(target, fs)
                        source.copyTo(target)
                        fs.chmod(target, mode or 0x180)
                    }
                    // Device nodes and FIFOs are skipped; /dev is bind-mounted at run time.
                }
            }
            skipBytes(input, size - consumed + padding(size))
            onEntry(count)
        }
    }

    /** Absolute targets are guest paths and allowed; relative ones must stay inside the root. */
    fun checkLinkTarget(entryName: String, target: String) {
        if (target.isEmpty() || target.contains('\u0000')) throw UnsafePathException("Bad symlink: $entryName")
        var depth = if (target.startsWith("/")) 0 else entryName.count { it == '/' }
        for (part in target.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (--depth < 0) throw UnsafePathException("Symlink escapes root: $entryName -> $target")
                else -> depth++
            }
        }
    }

    private fun removeExisting(file: File, fs: FsOps) {
        if (fs.readLink(file) != null || file.isFile) {
            if (!file.delete()) throw IOException("Cannot replace ${file.name}")
        }
    }

    private fun padding(size: Long) = (512 - size % 512) % 512
    private fun text(h: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && h[end] != 0.toByte()) end++
        return String(h, off, end - off, Charsets.UTF_8)
    }

    private fun number(h: ByteArray, off: Int, len: Int): Long {
        if (h[off].toInt() and 0x80 != 0) {
            var v = 0L
            for (i in off + 1 until off + len) v = (v shl 8) or (h[i].toLong() and 0xFF)
            return v
        }
        val s = text(h, off, len).trim()
        return if (s.isEmpty()) 0 else s.toLongOrNull(8) ?: throw IOException("Corrupt tar number")
    }

    private fun parsePax(data: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        var i = 0
        while (i < data.size) {
            var space = i
            while (space < data.size && data[space] != ' '.code.toByte()) space++
            val length = String(data, i, space - i).toIntOrNull() ?: break
            if (length <= 0 || i + length > data.size) break
            val record = String(data, space + 1, i + length - space - 2, Charsets.UTF_8)
            out[record.substringBefore('=')] = record.substringAfter('=')
            i += length
        }
        return out
    }

    private fun readBlock(input: InputStream, block: ByteArray): Boolean {
        var read = 0
        while (read < block.size) {
            val n = input.read(block, read, block.size - read)
            if (n < 0) {
                if (read == 0) return false
                throw IOException("Truncated archive")
            }
            read += n
        }
        return true
    }

    private fun readFully(input: InputStream, buffer: ByteArray, length: Int) {
        var read = 0
        while (read < length) {
            val n = input.read(buffer, read, length - read)
            if (n < 0) throw IOException("Truncated archive")
            read += n
        }
    }

    private fun skipBytes(input: InputStream, count: Long) {
        val buffer = ByteArray(8192)
        var left = count
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) throw IOException("Truncated archive")
            left -= n
        }
    }
}
