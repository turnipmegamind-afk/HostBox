package id.pondok.server.runtime

import id.pondok.server.tr
import android.os.Build
import android.os.StatFs
import id.pondok.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class InstallProgress(val message: String = "", val percent: Int = 0, val busy: Boolean = false, val error: String? = null)

/**
 * Installs the official Debian image from Docker Hub. The layer digest in the manifest
 * is the SHA-256 that the downloaded file is checked against.
 */
class RootfsInstaller(private val paths: RuntimePaths, private val host: ProcessHost) {
    val progress = MutableStateFlow(InstallProgress())
    private val installing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val registry = "https://registry-1.docker.io/v2/library/debian"
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).followSslRedirects(false).build()

    /** Call from a background thread. */
    fun install(reinstall: Boolean = false) {
        if (!installing.compareAndSet(false, true)) {
            progress.value = progress.value.copy(busy = false, error = tr("Instalasi sedang berjalan", "Installation is already running"))
            return
        }
        try {
            progress.value = InstallProgress(busy = true)
            check(host.activeCount == 0) { tr("Hentikan semua layanan dan program latar sebelum instalasi.", "Stop all services and background programs before installing.") }
            check(reinstall || !paths.installed) { tr("Debian sudah terpasang.", "Debian is already installed.") }
            val free = StatFs(paths.base.apply { mkdirs() }.path).availableBytes
            check(free > 1_500L shl 20) { tr("Diperlukan ruang kosong minimal 1,5 GB.", "At least 1.5 GB of free space is required.") }
            step(tr("Memeriksa jaringan", "Checking network"), 1)
            try { InetAddress.getByName("registry-1.docker.io") } catch (e: IOException) {
                error(tr("Gagal menghubungi registry-1.docker.io (DNS). Periksa koneksi, Private DNS, atau VPN Anda.", "Could not resolve registry-1.docker.io (DNS). Check your connection, Private DNS, or VPN."))
            }
            step(tr("Mengambil manifest Debian", "Fetching Debian manifest"), 3)
            val token = JSONObject(text("https://auth.docker.io/token?service=registry.docker.io&scope=repository:library/debian:pull", null)).getString("token")
            val (digest, size) = layer(token)
            val archive = File(paths.downloads, "$digest.tar.gz")
            val source = RangeSource { from -> open("$registry/blobs/sha256:$digest", token, from, size) }
            ResumableDownloader(pause = { Thread.sleep(it * 2000L) }).download(source, archive, digest) { done, total ->
                step(tr("Mengunduh ${done shr 20}/${total shr 20} MB", "Downloading ${done shr 20}/${total shr 20} MB"), (5 + done * 60 / total.coerceAtLeast(1)).toInt())
            }
            step(tr("Mengekstrak", "Extracting"), 68)
            paths.staging.deleteRecursivelySafe()
            GZIPInputStream(archive.inputStream().buffered()).use { input ->
                SafeTar.extract(input, paths.staging, AndroidFs) { count ->
                    if (count % 500 == 0) step(tr("Mengekstrak $count berkas", "Extracting $count files"), minOf(95, 68 + count / 400))
                }
            }
            configure(paths.staging)
            // Swap via a backup so a failed rename never leaves the user without a rootfs.
            val previous = File(paths.base, "rootfs.old").apply { deleteRecursivelySafe() }
            if (paths.rootfs.exists() && !paths.rootfs.renameTo(previous)) error(tr("Gagal memindahkan rootfs lama.", "Could not move the old rootfs."))
            if (!paths.staging.renameTo(paths.rootfs)) {
                if (previous.exists()) previous.renameTo(paths.rootfs)
                error(tr("Gagal memindahkan rootfs.", "Could not move the rootfs."))
            }
            previous.deleteRecursivelySafe()
            archive.delete()
            progress.value = InstallProgress(tr("Debian berhasil terpasang", "Debian installed"), 100)
        } catch (e: Exception) {
            progress.value = progress.value.copy(busy = false, error = e.message ?: e.javaClass.simpleName)
        } finally {
            installing.set(false)
        }
    }

    private fun step(message: String, percent: Int) { progress.value = InstallProgress(message, percent, busy = true) }

    private fun request(url: String, token: String?) = Request.Builder().url(url).apply {
        require(Validate.isHttpsUrl(url))
        if (token != null) header("Authorization", "Bearer $token")
        header("Accept", "application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, " +
            "application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json")
    }

    private fun text(url: String, token: String?): String = client.newCall(request(url, token).build()).execute().use {
        if (!it.isSuccessful) throw IOException(tr("HTTP ${it.code} dari server", "HTTP ${it.code} from server"))
        it.body!!.string()
    }

    private fun layer(token: String): Pair<String, Long> {
        val (arch, variant) = when (Build.SUPPORTED_ABIS.first()) {
            "arm64-v8a" -> "arm64" to "v8"
            "armeabi-v7a" -> "arm" to "v7"
            "x86_64" -> "amd64" to ""
            else -> error(tr("ABI tidak didukung: ${Build.SUPPORTED_ABIS.first()}", "Unsupported ABI: ${Build.SUPPORTED_ABIS.first()}"))
        }
        val index = JSONObject(text("$registry/manifests/trixie-slim", token)).getJSONArray("manifests")
        val entry = (0 until index.length()).map { index.getJSONObject(it) }.first {
            val p = it.getJSONObject("platform")
            p.getString("architecture") == arch && p.optString("variant", variant) == variant && p.getString("os") == "linux"
        }
        val layers = JSONObject(text("$registry/manifests/${entry.getString("digest")}", token)).getJSONArray("layers")
        check(layers.length() == 1) { tr("Image Debian memiliki lebih dari satu layer.", "The Debian image has more than one layer.") }
        val layer = layers.getJSONObject(0)
        return layer.getString("digest").removePrefix("sha256:") to layer.getLong("size")
    }

    private fun open(url: String, token: String, from: Long, size: Long): RangeResponse {
        val start = if (from in 1 until size) from else 0
        val request = request(url, token).apply { if (start > 0) header("Range", "bytes=$start-") }.build()
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) { response.close(); throw IOException(tr("HTTP ${response.code} saat mengunduh", "HTTP ${response.code} while downloading")) }
        return RangeResponse(if (response.code == 206) start else 0, size, response.body!!.byteStream())
    }

    private fun configure(root: File) {
        fun write(path: String, content: String) {
            val file = PathSandbox(root, AndroidFs).resolve(path, followLast = false)
            file.parentFile?.mkdirs()
            file.delete()
            file.writeText(content)
        }
        write("etc/resolv.conf", "nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        write("etc/hosts", "127.0.0.1 localhost\n::1 localhost\n")
        write("etc/apt/apt.conf.d/99hostbox", "APT::Sandbox::User \"root\";\n")
        // Stops package scripts from trying to start daemons; the app supervises them.
        write("usr/sbin/policy-rc.d", "#!/bin/sh\nexit 101\n")
        AndroidFs.chmod(File(root, "usr/sbin/policy-rc.d"), 0x1ED)
        // The terminal theme only remaps the 16 ANSI colors, so the shell has to emit escape codes
        // for anything to look colored. A colored prompt plus "ls --color" make the chosen preset
        // visible; LS_COLORS mirrors the live preview in Settings (folders blue, .js green, .log red).
        val bashrc = """
            HISTCONTROL=ignorespace:ignoredups
            HISTSIZE=2000
            PS1='\[\e[1;32m\]hostbox\[\e[0m\]:\[\e[1;34m\]\w\[\e[0m\]\$ '
            LS_COLORS='di=34:fi=0:ln=36:ex=33:*.js=32:*.mjs=32:*.ts=32:*.json=32:*.log=31:*.err=31:*.tar=35:*.zip=35:*.gz=35:*.deb=35'
            export LS_COLORS
            alias ls='ls --color=auto'
            alias ll='ls -l --color=auto'
            alias grep='grep --color=auto'
            alias egrep='egrep --color=auto'
            alias fgrep='fgrep --color=auto'
        """.trimIndent().replace("            ", "") + "\n"
        write("root/.bashrc", bashrc)
    }
}

/** File.deleteRecursively follows symlinked directories; this removes the link itself. */
fun File.deleteRecursivelySafe() {
    if (AndroidFs.readLink(this) == null && isDirectory) listFiles()?.forEach { it.deleteRecursivelySafe() }
    delete()
}
