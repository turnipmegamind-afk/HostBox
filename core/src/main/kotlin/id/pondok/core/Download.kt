package id.pondok.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** Response to a (possibly ranged) download request. [offset] is where [body] really starts. */
class RangeResponse(val offset: Long, val totalSize: Long, val body: InputStream)

fun interface RangeSource {
    fun open(from: Long): RangeResponse
}

object Checksum {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Downloads into "<target>.part", resumes it, verifies SHA-256, then renames. */
class ResumableDownloader(private val attempts: Int = 4, private val pause: (Int) -> Unit = {}) {

    fun download(source: RangeSource, target: File, sha256: String, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        require(sha256.matches(Regex("[0-9a-fA-F]{64}"))) { "Expected SHA-256 is invalid" }
        if (target.isFile && Checksum.sha256(target).equals(sha256, true)) return
        val part = File(target.path + ".part")
        part.parentFile?.mkdirs()
        var failure: IOException? = null
        for (attempt in 1..attempts) {
            try {
                // A complete part from an interrupted run needs no further request.
                if (!(part.isFile && Checksum.sha256(part).equals(sha256, true))) fetch(source, part, onProgress)
                if (!Checksum.sha256(part).equals(sha256, true)) {
                    part.delete()
                    throw IOException("SHA-256 mismatch")
                }
                target.delete()
                if (!part.renameTo(target)) throw IOException("Cannot finalise download")
                return
            } catch (e: IOException) {
                failure = e
                if (attempt < attempts) pause(attempt)
            }
        }
        throw IOException("Download failed after $attempts attempts: ${failure?.message}", failure)
    }

    private fun fetch(source: RangeSource, part: File, onProgress: (Long, Long) -> Unit) {
        val have = if (part.isFile) part.length() else 0L
        val response = source.open(have)
        response.body.use { input ->
            // A server may ignore Range and send everything again.
            if (response.offset != have && response.offset != 0L) throw IOException("Unexpected range offset")
            var done = response.offset
            FileOutputStream(part, response.offset == have && have > 0).use { out ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    onProgress(done, response.totalSize)
                }
            }
            if (response.totalSize > 0 && done < response.totalSize) throw IOException("Connection closed early")
        }
    }
}
