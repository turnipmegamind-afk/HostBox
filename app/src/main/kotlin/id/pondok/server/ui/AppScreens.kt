package id.pondok.server.ui

import id.pondok.server.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pondok.core.Validate
import id.pondok.server.UiPrefs
import id.pondok.server.data.Schedule
import id.pondok.server.data.Worker
import id.pondok.server.runtime.ScriptManager
import id.pondok.server.runtime.TerminalStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProjectsScreen(vm: MainViewModel) = Page {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    var name by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("8081") }
    Section(tr("Proyek baru", "New project")) {
        Field(tr("Nama", "Name"), name, { name = it }); Field("Port", port, { port = it })
        Button({ vm.io { vm.controller.createProject(name, port.toIntOrNull() ?: 0); name = "" } }) { Text(tr("Buat", "Create")) }
    }
    projects.forEach { project ->
        Section("${project.name} - http://localhost:${project.port}") {
            Buttons {
                Switch(project.enabled, { enabled -> vm.io { vm.controller.setProject(project, enabled) } })
                TextButton({ uri.openUri("http://localhost:${project.port}") }) { Text(tr("Buka", "Open")) }
                ConfirmButton(tr("Hapus", "Delete"), tr("Konfigurasi nginx dan folder /var/www/${project.name} akan dihapus.", "The nginx config and the /var/www/${project.name} folder will be deleted.")) { vm.io { vm.controller.deleteProject(project, true) } }
            }
        }
    }
    Text(tr("Jalankan nginx melalui menu Layanan. Halaman bawaan: http://localhost:8080", "Start nginx from the Services menu. Default page: http://localhost:8080"))
}

@Composable
fun DatabaseScreen(vm: MainViewModel) = Page {
    var postgres by remember { mutableStateOf(false) }
    var database by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    val health by vm.controller.health.collectAsStateWithLifecycle()
    var working by remember { mutableStateOf(false) }
    val kind = if (postgres) id.pondok.core.ServiceKind.POSTGRESQL else id.pondok.core.ServiceKind.MARIADB
    val up = health[kind.name]?.name == "HEALTHY"
    fun run(db: String?, sql: String) {
        if (working) return
        working = true
        vm.io {
            try { result = vm.controller.sql(postgres, db, sql).ifBlank { tr("Selesai", "Done") } }
            catch (e: Exception) { result = tr("Gagal: ", "Failed: ") + (e.message ?: tr("tidak diketahui", "unknown")); throw e }
            finally { working = false }
        }
    }
    Text(if (up) tr("${kind.label}: aktif", "${kind.label}: running") else tr("${kind.label}: tidak aktif. Jalankan terlebih dahulu melalui menu Layanan.", "${kind.label}: not running. Start it first from the Services menu."),
        color = if (up) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
    Buttons {
        FilterChip(!postgres, { postgres = false }, { Text("MariaDB") })
        FilterChip(postgres, { postgres = true }, { Text("PostgreSQL") })
    }
    AdminerSection(vm, postgres, up)
    Text(tr("Layanan database harus dalam keadaan aktif.", "The database service must be running."))
    Section("Database") {
        Field(tr("Nama database", "Database name"), database, { database = it })
        val valid = Validate.isDatabaseName(database)
        Buttons {
            Button({ run(null, if (postgres) "SELECT datname FROM pg_database WHERE NOT datistemplate;" else "SHOW DATABASES;") }) { Text(tr("Tampilkan daftar", "List")) }
            OutlinedButton({ run(null, "CREATE DATABASE $database;") }, enabled = valid) { Text(tr("Buat", "Create")) }
            if (valid) ConfirmButton(tr("Hapus", "Delete"), tr("Database $database akan dihapus secara permanen.", "The $database database will be permanently deleted.")) { run(null, "DROP DATABASE $database;") }
        }
    }
    Section("Query") {
        Field(tr("SQL untuk database di atas", "SQL for the database above"), query, { query = it }, lines = 4)
        val db = database.ifBlank { null }
        if (Validate.isDestructiveSql(query)) ConfirmButton(tr("Jalankan", "Run"), tr("Query ini dapat mengubah atau menghapus data.", "This query can change or delete data.")) { run(db, query) }
        else Button({ run(db, query) }) { Text(tr("Jalankan", "Run")) }
        Text(result)
    }
    Section(tr("Ekspor manual (dump)", "Manual dump")) {
        Text(tr("Database tidak termasuk dalam cadangan. Jalankan perintah berikut di Terminal:\nmariadb-dump NAMA > /root/NAMA.sql\nrunuser -u postgres -- pg_dump -h /tmp NAMA > /root/NAMA.sql", "Databases are not included in backups. Run this in the Terminal:\nmariadb-dump NAME > /root/NAME.sql\nrunuser -u postgres -- pg_dump -h /tmp NAME > /root/NAME.sql"))
    }
}

/** Install, start and open Adminer, the web manager in adminer/ that ships inside the APK. */
@Composable
private fun AdminerSection(vm: MainViewModel, postgres: Boolean, databaseUp: Boolean) {
    val workers by vm.workers.collectAsStateWithLifecycle()
    val busy by vm.controller.busy.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val worker = workers.firstOrNull { it.directory == ScriptManager.ADMINER_DIR }
    val bundled = remember { vm.scripts.hasAdminerBundle() }
    val hasNode = remember(workers, busy) { vm.paths.installed && vm.paths.guest("/usr/bin/node").exists() }
    val unpacked = remember(workers, busy) { vm.paths.installed && vm.paths.guest("${ScriptManager.ADMINER_DIR}/server.js").exists() }
    val engine = if (postgres) "PostgreSQL" else "MariaDB"
    fun install(start: Boolean) = vm.controller.submit(tr("Memasang Adminer", "Installing Adminer")) {
        val wasRunning = worker?.desired == true
        // Stop before replacing its files so the running server never sees half-written code.
        if (worker != null) vm.controller.setWorker(worker.id, false)
        val installed = vm.scripts.installAdminer()
        if (start || wasRunning) vm.controller.setWorker(installed.id, true)
    }
    Section("Adminer") {
        Text(tr("Kelola database lewat tampilan web: lihat tabel, ubah data, jalankan SQL, impor, dan ekspor.",
            "Manage databases in a web view: browse tables, edit rows, run SQL, import, and export."))
        when {
            !bundled -> Text(tr("Adminer tidak ikut dalam APK ini.", "This APK does not include Adminer."), color = MaterialTheme.colorScheme.error)
            !hasNode -> Text(tr("Pasang \"Node.js + npm\" dulu lewat menu Paket aplikasi.", "Install \"Node.js + npm\" first from the Packages menu."),
                color = MaterialTheme.colorScheme.error)
            worker == null || !unpacked -> Button({ install(true) }, enabled = busy == null) { Text(tr("Pasang dan nyalakan", "Install and start")) }
            else -> {
                Text(tr("Status: ", "Status: ") + friendlyStatus(worker.status))
                Buttons {
                    if (worker.desired) OutlinedButton({ vm.io { vm.controller.setWorker(worker.id, false) } }) { Text(tr("Matikan", "Stop")) }
                    else Button({ vm.io { vm.controller.setWorker(worker.id, true) } }) { Text(tr("Nyalakan", "Start")) }
                    Button({
                        scope.launch {
                            val link = withContext(Dispatchers.IO) { vm.controller.adminerLink(postgres) }
                            uri.openUri(link)
                        }
                    }, enabled = worker.status == "RUNNING") { Text(tr("Buka $engine", "Open $engine")) }
                    TextButton({ install(false) }, enabled = busy == null) { Text(tr("Perbarui", "Update")) }
                }
                if (worker.status == "RUNNING" && !databaseUp) Text(
                    tr("$engine belum aktif. Nyalakan dulu lewat menu Layanan supaya bisa masuk.", "$engine is not running. Start it from the Services menu to sign in."),
                    color = MaterialTheme.colorScheme.error)
                Text(tr("Hanya bisa dibuka dari HP ini (127.0.0.1:${ScriptManager.ADMINER_PORT}). Tombol Buka langsung masuk tanpa password; tautannya berlaku 2 menit dan sekali pakai.",
                    "Only reachable from this phone (127.0.0.1:${ScriptManager.ADMINER_PORT}). Open signs you in without a password; the link works once, for 2 minutes."),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun WorkersScreen(vm: MainViewModel) = Page {
    val workers by vm.workers.collectAsStateWithLifecycle()
    val schedules by vm.schedules.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Worker?>(null) }
    var logOf by remember { mutableStateOf<Long?>(null) }
    var exportId by remember { mutableStateOf(0L) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) vm.io {
            val out = context.contentResolver.openOutputStream(uri) ?: error(tr("Gagal menyimpan log", "Could not save the log"))
            out.use { stream -> vm.controller.host.log("worker-$exportId").inputStream().use { it.copyTo(stream) } }
        }
    }

    editing?.let { draft ->
        val schedule = schedules.firstOrNull { it.workerId == draft.id }
        var wake by remember(draft.id) { mutableStateOf(schedule?.let { "%02d:%02d".format(it.wakeMinute / 60, it.wakeMinute % 60) }.orEmpty()) }
        var sleep by remember(draft.id) { mutableStateOf(schedule?.let { "%02d:%02d".format(it.sleepMinute / 60, it.sleepMinute % 60) }.orEmpty()) }
        Section(if (draft.id == 0L) tr("Program latar baru", "New background program") else tr("Ubah program latar", "Edit background program")) {
            Field(tr("Nama", "Name"), draft.name, { editing = draft.copy(name = it) })
            Field(tr("Folder kerja", "Working folder"), draft.directory, { editing = draft.copy(directory = it) })
            Field(tr("Perintah", "Command"), draft.command, { editing = draft.copy(command = it) })
            Field(tr("Variabel lingkungan (KEY=VALUE, tanpa token)", "Environment variables (KEY=VALUE, no tokens)"), draft.environment, { editing = draft.copy(environment = it) }, lines = 3)
            Buttons { Text(tr("Mulai ulang otomatis", "Auto restart")); Switch(draft.autoRestart, { editing = draft.copy(autoRestart = it) }) }
            Buttons { Text(tr("Mulai saat perangkat menyala", "Start at boot")); Switch(draft.startOnBoot, { editing = draft.copy(startOnBoot = it) }) }
            Field(tr("Jam aktif (JJ:MM, kosongkan = selalu aktif)", "Wake at (HH:MM, empty = always on)"), wake, { wake = it }); Field(tr("Jam jeda (JJ:MM)", "Sleep at (HH:MM)"), sleep, { sleep = it })
            Buttons {
                Button({ vm.io {
                    require(draft.name.isNotBlank() && draft.command.isNotBlank() && '\n' !in draft.command) { tr("Nama dan perintah wajib diisi", "Name and command are required") }
                    Validate.parseEnv(draft.environment)
                    require(vm.paths.guest(draft.directory).isDirectory) { tr("Folder kerja tidak ditemukan", "Working folder not found") }
                    fun minute(text: String): Int {
                        val parts = text.trim().split(':')
                        val h = parts.getOrNull(0)?.toIntOrNull()
                        val m = parts.getOrNull(1)?.toIntOrNull()
                        require(parts.size == 2 && h != null && m != null && h in 0..23 && m in 0..59) { tr("Format jam tidak valid", "Invalid time") }
                        return (h ?: 0) * 60 + (m ?: 0)
                    }
                    val window = if (wake.isBlank() && sleep.isBlank()) null else minute(wake) to minute(sleep)
                    val saved = vm.dao.save(draft)
                    val workerId = if (draft.id == 0L) saved else draft.id
                    if (window == null) vm.dao.deleteSchedule(workerId)
                    else vm.dao.save(Schedule(workerId, window.first, window.second))
                    editing = null
                } }) { Text(tr("Simpan", "Save")) }
                TextButton({ editing = null }) { Text(tr("Batal", "Cancel")) }
            }
        }
    }
    OutlinedButton({ editing = Worker(name = "", directory = "/root", command = "") }) { Text(tr("Tambah program latar", "Add background program")) }
    workers.forEach { worker ->
        Section("${worker.name}: ${friendlyStatus(worker.status)}") {
            Text("${worker.command}\n${worker.directory}")
            Buttons {
                Button({ vm.io { vm.controller.setWorker(worker.id, true) } }) { Text(tr("Jalankan", "Start")) }
                OutlinedButton({ vm.io { vm.controller.setWorker(worker.id, false) } }) { Text(tr("Hentikan", "Stop")) }
                OutlinedButton({ vm.io { vm.controller.setWorker(worker.id, false); kotlinx.coroutines.delay(1500); vm.controller.setWorker(worker.id, true) } }) { Text(tr("Mulai ulang", "Restart")) }
                TextButton({ editing = worker }) { Text(tr("Ubah", "Edit")) }
                TextButton({ logOf = if (logOf == worker.id) null else worker.id }) { Text("Log") }
                TextButton({ exportId = worker.id; export.launch("${worker.name}.log") }) { Text(tr("Ekspor log", "Export log")) }
                if (!worker.directory.startsWith("/root/scripts/")) {
                    val featured = UiPrefs.defaultWorkerId == worker.id
                    TextButton({ UiPrefs.setDefaultWorker(context, if (featured) 0L else worker.id) }) {
                        Text(if (featured) tr("Utama ✓", "Featured ✓") else tr("Jadikan utama", "Make featured"))
                    }
                }
                ConfirmButton(tr("Hapus", "Delete"), tr("Program latar dan jadwalnya akan dihapus. Berkas tetap tersimpan.", "The background program and its schedule will be deleted. Files are kept.")) {
                    vm.io { vm.controller.setWorker(worker.id, false); vm.dao.deleteSchedule(worker.id); vm.dao.deleteWorker(worker.id) }
                }
            }
            if (logOf == worker.id) LogView(vm.controller.host, "worker-${worker.id}")
        }
    }
}

@Composable
fun ScriptsScreen(vm: MainViewModel) = Page {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var clean by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.controller.submit(tr("Mengimpor script $name", "Importing script $name")) {
            val label = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
            val input = context.contentResolver.openInputStream(uri) ?: error(tr("Gagal membuka berkas", "Could not open the file"))
            vm.dao.allWorkers().firstOrNull { it.directory == vm.scripts.directory(name) }?.let { vm.controller.setWorker(it.id, false) }
            val worker = if (label.endsWith(".js", ignoreCase = true)) vm.scripts.importJs(name, input) else vm.scripts.importZip(name, input, clean)
            if (!vm.scripts.useBundledModules(worker)) vm.controller.npmInstallNow(worker)
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.controller.submit(tr("Mengimpor folder $name", "Importing folder $name")) {
            vm.dao.allWorkers().firstOrNull { it.directory == vm.scripts.directory(name) }?.let { vm.controller.setWorker(it.id, false) }
            val worker = vm.scripts.importFolder(name, id.pondok.server.runtime.DocumentNode.fromTree(context, uri), clean)
            if (!vm.scripts.useBundledModules(worker)) vm.controller.npmInstallNow(worker)
        }
    }
    BusyPanel(vm)
    val workers by vm.workers.collectAsStateWithLifecycle()
    var terminalFor by remember { mutableStateOf<String?>(null) }
    var logFor by remember { mutableStateOf<Long?>(null) }
    workers.filter { it.directory.startsWith("/root/scripts/") }.forEach { worker ->
        Section("${worker.name}: ${friendlyStatus(worker.status)}") {
            // A bot started with "Run in terminal" for pairing lives in a terminal session, not in
            // worker-<id>, so Stop and Start must close that session too or the bot keeps running.
            val terminalKey = "script-${worker.name}"
            Buttons {
                Button({
                    terminalFor = null
                    vm.io { TerminalStore.close(terminalKey); vm.controller.setWorker(worker.id, true) }
                }) { Text(tr("Jalankan", "Start")) }
                OutlinedButton({
                    vm.io { vm.controller.setWorker(worker.id, false); TerminalStore.close(terminalKey) }
                }) { Text(tr("Hentikan", "Stop")) }
                TextButton({ logFor = if (logFor == worker.id) null else worker.id }) { Text("Log") }
                TextButton({
                    val opening = terminalFor != worker.name
                    vm.io {
                        TerminalStore.close(terminalKey)
                        vm.controller.setWorker(worker.id, false)
                        terminalFor = if (opening) worker.name else null
                    }
                }) { Text(tr("Jalankan di terminal (untuk pairing)", "Run in terminal (for pairing)")) }
            }
            if (logFor == worker.id) LogView(vm.controller.host, "worker-${worker.id}")
            if (terminalFor == worker.name) {
                Text(tr("Setelah tersambung, ketuk Hentikan untuk mematikan bot di terminal, lalu Jalankan.", "Once connected, tap Stop to end the bot in the terminal, then tap Start."))
                TerminalScreen(vm, terminalKey, "cd ${worker.directory} && ${worker.command}",
                    androidx.compose.ui.Modifier.fillMaxWidth().height(360.dp))
            }
        }
    }
    Section(tr("Impor ZIP, JS, atau folder", "Import a ZIP, JS file, or folder")) {
        Text(tr("Impor hanya script yang Anda percayai, karena script dapat membaca seluruh data di Debian.", "Only import scripts you trust: a script can read all data in Debian."))
        Field(tr("Nama script", "Script name"), name, { name = it })
        Buttons { Text(tr("Instalasi bersih", "Clean install")); Switch(clean, { clean = it }) }
        Text(if (clean) tr("Seluruh isi lama dengan nama ini akan dihapus terlebih dahulu, termasuk sesi dan data.", "Everything stored under this name is deleted first, including sessions and data.")
            else tr("Kode akan diperbarui, sedangkan sesi dan data lama tetap dipertahankan.", "The code is updated; existing sessions and data are kept."))
        if (clean) ConfirmButton(tr("Pilih berkas", "Choose file"), tr("Folder script ini, termasuk sesi dan data, akan dihapus terlebih dahulu.", "This script's folder, including sessions and data, will be deleted first."), enabled = Validate.isName(name)) { picker.launch(arrayOf("*/*")) }
        else Button({ picker.launch(arrayOf("*/*")) }, enabled = Validate.isName(name)) { Text(tr("Pilih berkas", "Choose file")) }
        if (clean) ConfirmButton(tr("Pilih folder", "Choose folder"), tr("Folder script ini, termasuk sesi dan data, akan dihapus terlebih dahulu.", "This script's folder, including sessions and data, will be deleted first."), enabled = Validate.isName(name)) { folder.launch(null) }
        else OutlinedButton({ folder.launch(null) }, enabled = Validate.isName(name)) { Text(tr("Pilih folder", "Choose folder")) }
    }
}
