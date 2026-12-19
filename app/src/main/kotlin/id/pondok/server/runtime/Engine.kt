package id.pondok.server.runtime

import id.pondok.server.tr
import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import id.pondok.core.*
import id.pondok.server.data.SettingsStore
import java.io.File
import java.util.concurrent.TimeUnit

object AndroidFs : FsOps {
    override fun readLink(file: File): String? = try {
        if (OsConstants.S_ISLNK(Os.lstat(file.path).st_mode)) Os.readlink(file.path) else null
    } catch (e: android.system.ErrnoException) { null }
    override fun symlink(target: String, link: File) = Os.symlink(target, link.path)
    override fun chmod(file: File, mode: Int) = Os.chmod(file.path, mode)
}

class RuntimePaths(context: Context) {
    val base = File(context.filesDir, "debian")
    val rootfs = File(base, "rootfs")
    val staging = File(base, "rootfs.tmp")
    val downloads = File(base, "downloads")
    val logs = File(context.filesDir, "logs").apply { mkdirs() }
    private val tmpDir = File(context.filesDir, "t")
    /** Not in cacheDir: Android empties it, and proot then cannot create shared memory. */
    val tmp: File get() = tmpDir.apply { mkdirs() }
    val lib = File(context.filesDir, "lib").apply { mkdirs() }
    val backups = File(context.filesDir, "backups").apply { mkdirs() }
    val nativeDir = File(context.applicationInfo.nativeLibraryDir)
    val installed get() = File(rootfs, "etc/debian_version").isFile
    /** Resolves a guest path without letting symlinks leave the rootfs. */
    fun guest(path: String): File = PathSandbox(rootfs, AndroidFs).resolve(path)
}

interface RuntimeEngine {
    val id: String
    /** Returns null when usable, otherwise a message for the user. */
    fun check(): String?
    fun command(script: List<String>, cwd: String = "/root", env: Map<String, String> = emptyMap(), user: String? = null): HostCommand
    /** Text to write to the process's stdin after start, if the engine needs it. */
    fun stdin(script: List<String>, cwd: String, env: Map<String, String>, user: String?): String? = null
}

class ProotRuntime(private val paths: RuntimePaths) : RuntimeEngine {
    override val id = "proot"
    private val proot = File(paths.nativeDir, "libproot.so")
    private val loader = File(paths.nativeDir, "libproot-loader.so")

    override fun check(): String? =
        if (!proot.canExecute() || !loader.exists())
            tr("Biner proot untuk ${Build.SUPPORTED_ABIS.firstOrNull()} tidak tersedia di APK ini. Jalankan scripts/fetch-proot.py sebelum build.", "This APK has no proot binary for ${Build.SUPPORTED_ABIS.firstOrNull()}. Run scripts/fetch-proot.py before building.")
        else null

    override fun command(script: List<String>, cwd: String, env: Map<String, String>, user: String?): HostCommand {
        // jniLibs only accepts lib*.so, so recreate the soname proot links against.
        val talloc = File(paths.lib, "libtalloc.so.2")
        talloc.delete()
        AndroidFs.symlink(File(paths.nativeDir, "libtalloc.so").path, talloc)
        return ProotCommand.build(
            ProotPaths(proot.path, loader.path, "${paths.lib.path}:${paths.nativeDir.path}", paths.rootfs.path, paths.tmp.path),
            script, cwd, env, user?.let { uidGid(it) },
        )
    }

    private fun uidGid(user: String): String {
        val fields = paths.guest("/etc/passwd").readLines().firstOrNull { it.startsWith("$user:") }?.split(':')
            ?: error(tr("Pengguna $user belum tersedia. Pasang paketnya terlebih dahulu.", "User $user doesn't exist yet. Install its package first."))
        return "${fields[2]}:${fields[3]}"
    }
}

class ChrootRuntime(private val paths: RuntimePaths) : RuntimeEngine {
    override val id = "chroot"

    override fun check(): String? = try {
        val process = ProcessBuilder("su", "-c", "id -u").redirectErrorStream(true).start()
        val done = process.waitFor1(20)
        if (done && process.inputStream.bufferedReader().readText().trim() == "0") null
        else { process.destroy(); tr("Akses root ditolak atau tidak tersedia.", "Root access was denied or is unavailable.") }
    } catch (e: java.io.IOException) { tr("Perangkat ini tidak memiliki su.", "This device doesn't have su.") }

    override fun command(script: List<String>, cwd: String, env: Map<String, String>, user: String?) =
        HostCommand(listOf("su"), emptyMap())

    override fun stdin(script: List<String>, cwd: String, env: Map<String, String>, user: String?): String {
        val run = if (user == null) script else listOf("/usr/sbin/runuser", "-u", user, "--") + script
        return ChrootCommand.script(paths.rootfs.path, run, cwd, env)
    }

    private fun Process.waitFor1(seconds: Long): Boolean =
        if (Build.VERSION.SDK_INT >= 26) waitFor(seconds, TimeUnit.SECONDS) else { waitFor(); true }
}

class EngineProvider(private val paths: RuntimePaths, private val settings: SettingsStore) {
    suspend fun current(): RuntimeEngine = if (settings.runtimeNow().rootMode) ChrootRuntime(paths) else ProotRuntime(paths)
}
