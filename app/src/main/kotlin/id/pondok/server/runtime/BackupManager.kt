package id.pondok.server.runtime

import id.pondok.server.tr
import id.pondok.core.*
import id.pondok.server.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Backs up /root, /var/www, workers and schedules. Database files are not included. */
class BackupManager(private val paths: RuntimePaths, private val dao: PondokDao) {
    private val excluded = setOf(".cache", ".npm")

    fun list(): List<File> = paths.backups.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.name }

    suspend fun create(): File {
        check(paths.installed) { tr("Debian belum terpasang", "Debian is not installed") }
        paths.backups.listFiles { f -> f.isFile && f.name.startsWith("backup-") && f.name.endsWith(".part") }?.forEach { it.delete() }
        val name = BackupRotation.fileName(SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()))
        val part = File(paths.backups, "$name.part")
        val workers = dao.allWorkers()
        val schedules = dao.allSchedules()
        var complete = false
        try {
            ZipOutputStream(part.outputStream().buffered()).use { zip ->
                add(zip, paths.guest("/root"), "root")
                add(zip, paths.guest("/var/www"), "var/www")
                fun meta(entry: String, json: JSONArray) {
                    zip.putNextEntry(ZipEntry("meta/$entry")); zip.write(json.toString().toByteArray()); zip.closeEntry()
                }
                meta("workers.json", JSONArray(workers.map {
                    JSONObject().put("id", it.id).put("name", it.name).put("directory", it.directory).put("command", it.command)
                        .put("environment", it.environment).put("autoRestart", it.autoRestart).put("startOnBoot", it.startOnBoot)
                }))
                meta("schedules.json", JSONArray(schedules.map {
                    JSONObject().put("workerId", it.workerId).put("wake", it.wakeMinute).put("sleep", it.sleepMinute).put("enabled", it.enabled)
                }))
            }
            val target = File(paths.backups, name)
            check(part.renameTo(target)) { tr("Gagal menyimpan cadangan", "Could not save the backup") }
            dao.save(Backup(name, System.currentTimeMillis(), target.length()))
            BackupRotation.rotate(paths.backups, 7)
            complete = true
            return target
        } finally {
            if (!complete) part.delete()
        }
    }

    private fun add(zip: ZipOutputStream, file: File, name: String) {
        if (AndroidFs.readLink(file) != null || file.name in excluded || NodeModules.skipInBackup(name)) return
        if (file.isDirectory) file.listFiles()?.forEach { add(zip, it, "$name/${it.name}") }
        else if (file.isFile) {
            val input = try { file.inputStream() } catch (e: java.io.FileNotFoundException) {
                if (!file.exists()) return
                throw e
            }
            input.use {
                zip.putNextEntry(ZipEntry(name))
                it.copyTo(zip)
                zip.closeEntry()
            }
        }
    }

    fun contents(backup: File): List<String> = ZipFile(backup).use { zip -> zip.entries().asSequence().map { it.name }.toList() }

    /** The caller must have stopped every service, worker and terminal. */
    suspend fun restore(backup: File) {
        val staging = File(paths.base, "restore.tmp")
        staging.deleteRecursivelySafe()
        try {
            SafeZip.extract(backup.inputStream().buffered(), staging, AndroidFs, ExtractLimits(200_000, 4L shl 30))
            val workers = JSONArray(File(staging, "meta/workers.json").readText())
            val schedules = JSONArray(File(staging, "meta/schedules.json").readText())
            val swaps = listOf("root", "var/www").map { dir ->
                File(staging, dir).mkdirs()
                RestoreTransaction.Swap(File(staging, dir), paths.guest("/$dir"))
            }
            RestoreTransaction(delete = { it.deleteRecursivelySafe() }).apply(swaps)
            dao.allWorkers().forEach { dao.deleteWorker(it.id); dao.deleteSchedule(it.id) }
            for (i in 0 until workers.length()) workers.getJSONObject(i).let {
                dao.save(Worker(it.getLong("id"), it.getString("name"), it.getString("directory"), it.getString("command"),
                    it.getString("environment"), it.getBoolean("autoRestart"), it.getBoolean("startOnBoot")))
            }
            for (i in 0 until schedules.length()) schedules.getJSONObject(i).let {
                dao.save(Schedule(it.getLong("workerId"), it.getInt("wake"), it.getInt("sleep"), it.getBoolean("enabled")))
            }
        } finally {
            staging.deleteRecursivelySafe()
        }
    }
}
