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
            SafeZip.extract(input, staging, AndroidFs, ExtractLimits(20_000, 256L shl 20)) { "node_modules" in it.split('/') }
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
            TreeImport.copy(source, staging, AndroidFs, ExtractLimits(20_000, 256L shl 20), skip = { it == "node_modules" })
            return install(name, staging, clean, directory(name))
        } finally {
            staging.deleteRecursivelySafe()
        }
    }

    suspend fun importJs(name: String, input: InputStream): Worker {
        require(Validate.isName(name)) { tr("Nama hanya boleh berisi huruf kecil, angka, - atau _", "Names may only contain lowercase letters, digits, - or _") }
        val staging = File(paths.base, "script.tmp").apply { deleteRecursivelySafe(); mkdirs() }
        input.use { source -> File(staging, "index.js").outputStream().use { source.copyTo(it) } }
        return install(name, staging, false, directory(name)).also { staging.deleteRecursivelySafe() }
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

    /** True when everything the script needs ships with the app, so npm is not required. */
    fun useBundledModules(worker: Worker): Boolean {
        if ("wa-modules.zip" !in context.assets.list("").orEmpty()) return false
        val manifest = paths.guest("${worker.directory}/package.json")
        if (!manifest.isFile) return false
        val needed = org.json.JSONObject(manifest.readText()).optJSONObject("dependencies") ?: return true
        if (needed.keys().asSequence().any { it != "@whiskeysockets/baileys" && it != "pino" }) return false
        unpackModules(worker.directory)
        return true
    }

    /** Replaces node_modules with the copy built into the APK. Without it, npm is used instead. */
    private fun unpackModules(directory: String = "/root/bots/whatsapp") {
        if ("wa-modules.zip" !in context.assets.list("").orEmpty()) return
        val modules = paths.guest("$directory/node_modules")
        modules.deleteRecursivelySafe()
        context.assets.open("wa-modules.zip").use { SafeZip.extract(it, modules, AndroidFs, ExtractLimits(50_000, 512L shl 20)) }
    }

    private suspend fun install(name: String, source: File, clean: Boolean, guestDir: String): Worker {
        check(paths.installed) { tr("Debian belum terpasang", "Debian is not installed") }
        val target = paths.guest(guestDir)
        if (clean) target.deleteRecursivelySafe()
        copyInto(source, guestDir, "")
        val manifest = paths.guest("$guestDir/package.json")
        if (!manifest.exists() && paths.guest("$guestDir/index.js").exists()) {
            manifest.writeText("{\n  \"name\": \"$name\",\n  \"version\": \"1.0.0\",\n  \"private\": true,\n  \"main\": \"index.js\"\n}\n")
        }
        val existing = dao.allWorkers().firstOrNull { it.directory == guestDir }
        val worker = existing ?: Worker(name = name, directory = guestDir, command = "node index.js")
        val id = dao.save(worker)
        return if (existing != null) existing else worker.copy(id = id)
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
}
