package id.pondok.server.runtime

import id.pondok.server.tr
import android.content.Context
import id.pondok.core.*
import id.pondok.server.data.*
import java.io.File
import java.io.InputStream

class ScriptManager(private val context: Context, private val paths: RuntimePaths, private val dao: PondokDao) {
    /** Never overwritten on update: sessions, user data and local settings. */
    private val preserved = listOf("session", "sesi", "data", "data.json", ".env")

    fun directory(name: String) = "/root/scripts/$name"

    suspend fun importZip(name: String, input: InputStream, clean: Boolean): Worker {
        require(Validate.isName(name)) { tr("Nama hanya boleh berisi huruf kecil, angka, - atau _", "Names may only contain lowercase letters, digits, - or _") }
        val staging = File(paths.base, "script.tmp").apply { deleteRecursivelySafe() }
        try {
            SafeZip.extract(input, staging, AndroidFs, ExtractLimits(20_000, 256L shl 20)) { NodeModules.skipInZip(it) }
            val top = staging.listFiles().orEmpty()
            val source = top.singleOrNull()?.takeIf { it.isDirectory && it.name !in preserved } ?: staging
            return install(name, source, clean, directory(name))
        } finally {
            staging.deleteRecursivelySafe()
        }
    }

    suspend fun importFolder(name: String, source: SourceNode, clean: Boolean): Worker {
        require(Validate.isName(name)) { tr("Nama hanya boleh berisi huruf kecil, angka, - atau _", "Names may only contain lowercase letters, digits, - or _") }
        val staging = File(paths.base, "script.tmp").apply { deleteRecursivelySafe() }
        try {
            TreeImport.copy(source, staging, AndroidFs, ExtractLimits(20_000, 256L shl 20), skip = { NodeModules.skipInFolder(it) })
            return install(name, staging, clean, directory(name))
        } finally {
            staging.deleteRecursivelySafe()
        }
    }

    suspend fun importJs(name: String, input: InputStream): Worker {
        require(Validate.isName(name)) { tr("Nama hanya boleh berisi huruf kecil, angka, - atau _", "Names may only contain lowercase letters, digits, - or _") }
        val staging = File(paths.base, "script.tmp").apply { deleteRecursivelySafe(); mkdirs() }
        try {
            input.use { source -> File(staging, "index.js").outputStream().use { source.copyTo(it) } }
            return install(name, staging, false, directory(name))
        } finally {
            staging.deleteRecursivelySafe()
        }
    }

    suspend fun installBot(type: String): Worker {
        require(type == "whatsapp" || type == "telegram")
        val staging = File(paths.base, "script.tmp").apply { deleteRecursivelySafe(); mkdirs() }
        context.assets.list("bots/$type").orEmpty().forEach { file ->
            context.assets.open("bots/$type/$file").use { input -> File(staging, file).outputStream().use { input.copyTo(it) } }
        }
        return install("bot-$type", staging, false, "/root/bots/$type").also {
            if (type == "whatsapp") unpackModules()
            dao.save(BotProfile(type, it.id))
            staging.deleteRecursivelySafe()
        }
    }

    /** True when this APK carries Adminer (built by scripts/bundle-adminer.sh). */
    fun hasAdminerBundle(): Boolean = ADMINER_ZIP in context.assets.list("").orEmpty()

    /**
     * Unpacks Adminer with its node_modules into Debian and registers it as a background program.
     * Running again updates the code; Adminer keeps no data of its own.
     */
    suspend fun installAdminer(): Worker {
        check(paths.installed) { tr("Debian belum terpasang", "Debian is not installed") }
        check(hasAdminerBundle()) { tr("Adminer tidak ikut dalam APK ini", "This APK does not include Adminer") }
        val target = paths.guest(ADMINER_DIR)
        target.deleteRecursivelySafe()
        context.assets.open(ADMINER_ZIP).use { SafeZip.extract(it, target, AndroidFs, ExtractLimits(5_000, 64L shl 20)) }
        val environment = "HOST=127.0.0.1\nPORT=$ADMINER_PORT"
        val existing = dao.allWorkers().firstOrNull { it.directory == ADMINER_DIR }
        if (existing != null) {
            val updated = existing.copy(command = "node server.js", environment = environment)
            dao.save(updated)
            return updated
        }
        val worker = Worker(name = "adminer", directory = ADMINER_DIR, command = "node server.js", environment = environment)
        return worker.copy(id = dao.save(worker))
    }

    /** True when everything the script needs ships with the app, so npm is not required. */
    fun useBundledModules(worker: Worker): Boolean {
        if ("wa-modules.zip" !in context.assets.list("").orEmpty()) return false
        val manifest = paths.guest("${worker.directory}/package.json")
        if (!manifest.isFile) return false
        val needed = org.json.JSONObject(manifest.readText()).optJSONObject("dependencies") ?: return true
        if (needed.keys().asSequence().any { it != "@whiskeysockets/baileys" && it != "pino" }) return false
        val bundled = bundledModuleVersions() ?: return false
        for (name in needed.keys()) {
            val requested = needed.opt(name) as? String ?: return false
            if (!NpmVersions.matches(bundled[name] ?: return false, requested)) return false
        }
        unpackModules(worker.directory)
        return true
    }

    private fun bundledModuleVersions(): Map<String, String>? {
        val found = HashMap<String, String>()
        try {
            context.assets.open("wa-modules.zip").use { input ->
                java.util.zip.ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val path = entry.name.removePrefix("./")
                        val name = when (path) {
                            "@whiskeysockets/baileys/package.json" -> "@whiskeysockets/baileys"
                            "pino/package.json" -> "pino"
                            else -> continue
                        }
                        val bytes = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            bytes.write(buffer, 0, n)
                            if (bytes.size() > 65536) return null
                        }
                        val version = org.json.JSONObject(bytes.toString("UTF-8")).optString("version")
                        if (version.isNotEmpty()) found[name] = version
                    }
                }
            }
        } catch (e: Exception) {
            return null
        }
        return found.takeIf { it.keys.containsAll(listOf("@whiskeysockets/baileys", "pino")) }
    }

    /** Replaces node_modules with the copy built into the APK. Without it, npm is used instead. */
    private fun unpackModules(directory: String = "/root/bots/whatsapp") {
        if ("wa-modules.zip" !in context.assets.list("").orEmpty()) return
        val modules = paths.guest("$directory/node_modules")
        modules.deleteRecursivelySafe()
        context.assets.open("wa-modules.zip").use { SafeZip.extract(it, modules, AndroidFs, ExtractLimits(50_000, 512L shl 20)) }
        paths.guest("$directory/node_modules.bak").deleteRecursivelySafe()
        paths.guest("$directory/package-lock.json.bak").deleteRecursivelySafe()
    }

    private suspend fun install(name: String, source: File, clean: Boolean, guestDir: String): Worker {
        check(paths.installed) { tr("Debian belum terpasang", "Debian is not installed") }
        val target = paths.guest(guestDir)
        val savedMenu = if (clean) null else savedMenu(guestDir)
        if (clean) target.deleteRecursivelySafe()
        copyInto(source, guestDir, "")
        if (savedMenu != null) {
            val (relative, bytes) = savedMenu
            val file = paths.guest("$guestDir/$relative")
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        }
        val manifest = paths.guest("$guestDir/package.json")
        if (!manifest.exists() && paths.guest("$guestDir/index.js").exists()) {
            manifest.writeText("{\n  \"name\": \"$name\",\n  \"version\": \"1.0.0\",\n  \"private\": true,\n  \"main\": \"index.js\"\n}\n")
        }
        val existing = dao.allWorkers().firstOrNull { it.directory == guestDir }
        val worker = existing ?: Worker(name = name, directory = guestDir, command = "node index.js")
        val id = dao.save(worker)
        return if (existing != null) existing else worker.copy(id = id)
    }

    /** A custom menu image survives a normal script update even when the ZIP ships its own. */
    private fun savedMenu(guestDir: String): Pair<String, ByteArray>? {
        val root = runCatching { paths.guest(guestDir) }.getOrNull() ?: return null
        val relative = MenuImages.existing(root) ?: return null
        val file = File(root, relative)
        if (!file.isFile || file.length() > (20L shl 20)) return null
        return relative to (runCatching { file.readBytes() }.getOrNull() ?: return null)
    }

    private fun copyInto(source: File, guestDir: String, relative: String) {
        source.listFiles()?.forEach { file ->
            val path = if (relative.isEmpty()) file.name else "$relative/${file.name}"
            val target = paths.guest("$guestDir/$path")
            if (relative.isEmpty() && file.name in preserved && target.exists()) return@forEach
            if (file.isDirectory) { target.mkdirs(); copyInto(file, guestDir, path) }
            else { target.parentFile?.mkdirs(); file.copyTo(target, overwrite = true) }
        }
    }

    companion object {
        const val ADMINER_DIR = "/root/adminer"
        const val ADMINER_PORT = 8088
        private const val ADMINER_ZIP = "adminer.zip"
    }
}
