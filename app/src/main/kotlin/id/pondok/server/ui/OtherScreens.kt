package id.pondok.server.ui

import id.pondok.server.tr
import id.pondok.server.runtime.ChrootRuntime
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pondok.server.BuildConfig
import id.pondok.server.Lang
import id.pondok.server.UiPrefs
import id.pondok.server.AppTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun LogsScreen(vm: MainViewModel) = Page {
    val context = androidx.compose.ui.platform.LocalContext.current
    var selected by remember { mutableStateOf("apt") }
    var lines by remember { mutableIntStateOf(50) }
    var menu by remember { mutableStateOf(false) }
    val audit by vm.audit.collectAsStateWithLifecycle()
    val ids by rememberPolled(vm, "log-ids", emptyList(), 2000) {
        vm.paths.logs.listFiles().orEmpty().filter { it.name.endsWith(".log") }.map { it.name.removeSuffix(".log") }.sorted()
    }
    val export = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: android.net.Uri? ->
        if (uri != null) vm.io {
            val out = context.contentResolver.openOutputStream(uri) ?: error(tr("Gagal menyimpan log", "Could not save the log"))
            out.use { stream -> vm.controller.host.log(selected).takeIf { it.isFile }?.inputStream()?.use { it.copyTo(stream) } }
            vm.controller.message.value = tr("Log berhasil disimpan", "Log saved")
        }
    }
    Buttons { ids.forEach { FilterChip(it == selected, { selected = it }, { Text(it) }) } }
    Buttons {
        Box {
            OutlinedButton({ menu = true }) { Text(if (lines == 1000) tr("Tampilkan: semua", "Show: all") else tr("Tampilkan: $lines baris", "Show: $lines lines")) }
            DropdownMenu(menu, { menu = false }) {
                listOf(20, 50, 200, 1000).forEach { n ->
                    DropdownMenuItem({ Text(if (n == 1000) tr("Semua", "All") else tr("$n baris terakhir", "Last $n lines")) }, { lines = n; menu = false })
                }
            }
        }
        OutlinedButton({ export.launch("$selected.log") }) { Text(tr("Ekspor", "Export")) }
        ConfirmButton(tr("Hapus log", "Clear log"), tr("Log $selected akan dihapus secara permanen.", "The $selected log will be permanently deleted.")) { vm.controller.host.clearLog(selected) }
    }
    LogView(vm.controller.host, selected, lines)
    Section(tr("Riwayat aktivitas", "Activity history")) { audit.forEach { Text("${DateFormat.getDateTimeInstance().format(Date(it.time))}  ${it.action}") } }
}

@Composable
fun TunnelScreen(vm: MainViewModel) = Page {
    val url by vm.controller.tunnelUrl.collectAsStateWithLifecycle()
    var port by remember { mutableStateOf("8080") }
    var token by remember { mutableStateOf("") }
    Section(tr("Peringatan", "Warning")) { Text(tr("Tautan publik bersifat sementara dan sensitif. Siapa pun yang memiliki tautan ini dapat membuka situs Anda.", "Public links are temporary and sensitive. Anyone with the link can open your site.")) }
    BusyPanel(vm)
    val states by vm.packages.collectAsStateWithLifecycle()
    val busy by vm.controller.busy.collectAsStateWithLifecycle()
    val installed by produceState(false, busy) {
        value = withContext(Dispatchers.IO) { vm.paths.installed && runCatching { vm.paths.guest("/usr/bin/cloudflared").exists() }.getOrDefault(false) }
    }
    val info = states.firstOrNull { it.preset == "TUNNEL" }
    Section("cloudflared") {
        Text(if (installed) tr("Terpasang ", "Installed ") + (info?.version?.takeIf { it.isNotBlank() } ?: tr("(ketuk Periksa versi)", "(tap Check version)")) else tr("Belum terpasang", "Not installed"))
        Buttons {
            Button({ vm.controller.installTunnel() }, enabled = busy == null) { Text(if (installed) tr("Perbarui", "Update") else tr("Pasang", "Install")) }
            if (installed && info?.version.isNullOrBlank()) OutlinedButton({ vm.controller.submit(tr("Memeriksa versi", "Checking version")) { vm.controller.recordTunnelVersion() } }, enabled = busy == null) { Text(tr("Periksa versi", "Check version")) }
            if (installed) ConfirmButton(tr("Hapus", "Remove"), tr("cloudflared akan dihapus dan tautan publik akan berhenti.", "cloudflared will be removed and the public link will stop.")) { vm.controller.removeTunnel() }
        }
    }
    Section("Quick tunnel") {
        Field(tr("Port proyek web", "Web project port"), port, { port = it })
        ConfirmButton(tr("Publikasikan", "Publish"), tr("Situs pada port $port akan dapat diakses dari internet.", "The site on port $port will be reachable from the internet.")) { vm.io { vm.controller.startTunnel(port.toIntOrNull() ?: 0, false) } }
        val link = url
        if (link == null) Text(tr("Belum ada tautan", "No link yet")) else {
            val context = androidx.compose.ui.platform.LocalContext.current
            Text(link, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Buttons {
                Button({
                    context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(tr("tautan", "link"), link))
                    vm.controller.message.value = tr("Tautan disalin", "Link copied")
                }) { Text(tr("Salin", "Copy")) }
                OutlinedButton({
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, link)
                    context.startActivity(android.content.Intent.createChooser(send, tr("Bagikan tautan", "Share link")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text(tr("Bagikan", "Share")) }
            }
        }
    }
    Section("Named tunnel") {
        Text(tr("Rute publik diatur melalui dashboard Cloudflare. Arahkan hanya ke situs web, bukan ke SSH atau database.", "Public routes are configured in the Cloudflare dashboard. Point them only at websites, never at SSH or databases."))
        Field("Token", token, { token = it })
        Buttons {
            Button({
                val value = token.trim()
                token = ""
                vm.io { vm.secrets.put("tunnel_token", value) }
            }, enabled = token.isNotBlank()) { Text(tr("Simpan token", "Save token")) }
            ConfirmButton(tr("Jalankan", "Run"), tr("Named tunnel akan aktif sesuai rute yang diatur di akun Cloudflare Anda.", "The named tunnel will go live using the routes in your Cloudflare account.")) { vm.io { vm.controller.startTunnel(0, true) } }
        }
    }
    OutlinedButton({ vm.io { vm.controller.stopTunnel() } }) { Text(tr("Hentikan tunnel", "Stop tunnel")) }
    LogView(vm.controller.host, "tunnel")
}

@Composable
fun BackupScreen(vm: MainViewModel) = Page {
    var version by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Pair<File, List<String>>?>(null) }
    val list = remember(version) { vm.backups.list() }
    Section(tr("Peringatan", "Warning")) { Text(tr("Cadangan berisi sesi bot dan data pribadi, jadi jangan dibagikan. Database tidak termasuk dalam cadangan. Bot yang sedang berjalan akan dijeda sebentar saat cadangan dibuat.", "Backups contain bot sessions and personal data, so don't share them. Databases are not included. Running bots will pause briefly while the backup is created.")) }
    Buttons {
        Button({ vm.controller.submit(tr("Membuat cadangan", "Creating backup")) { vm.controller.withWorkersPaused { vm.backups.create() }; version++ } }) { Text(tr("Buat cadangan", "Create backup")) }
        TextButton({ version++ }) { Text(tr("Muat ulang", "Refresh")) }
    }
    preview?.let { (file, names) ->
        Section(tr("Isi ${file.name}: ${names.size} berkas", "Contents of ${file.name}: ${names.size} files")) {
            Text(names.take(40).joinToString("\n"))
            ConfirmButton(tr("Pulihkan", "Restore"), tr("Semua proses akan dihentikan. Isi /root, /var/www, program latar, dan jadwal saat ini akan ditimpa.", "All processes will be stopped. The current /root, /var/www, background programs, and schedules will be overwritten.")) {
                vm.controller.submit(tr("Memulihkan cadangan", "Restoring backup")) { vm.controller.stopEverything(); vm.backups.restore(file) }
            }
        }
    }
    list.forEach { file ->
        Section(file.name) {
            Text("${file.length() shr 10} KB")
            TextButton({ vm.io { preview = file to vm.backups.contents(file) } }) { Text(tr("Lihat isi", "View contents")) }
        }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) = Page {
    val app by vm.app.collectAsStateWithLifecycle()
    val runtime by vm.runtime.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    Fold(tr("Bahasa & tema", "Language & theme"), startOpen = true) {
        Text(tr("Bahasa", "Language"), style = MaterialTheme.typography.titleSmall)
        Text(tr("Pilih bahasa tampilan aplikasi.", "Choose the app's display language."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Buttons {
            FilterChip(!Lang.english, { Lang.set(context, false) }, { Text("Bahasa Indonesia") })
            FilterChip(Lang.english, { Lang.set(context, true) }, { Text("English") })
        }
        Text(tr("Tema", "Theme"), style = MaterialTheme.typography.titleSmall)
        Text(tr("Otomatis mengikuti mode gelap di pengaturan HP.", "Automatic follows the phone's dark mode setting."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Buttons {
            FilterChip(UiPrefs.theme == AppTheme.SYSTEM, { UiPrefs.setTheme(context, AppTheme.SYSTEM) }, { Text(tr("Otomatis", "Automatic")) })
            FilterChip(UiPrefs.theme == AppTheme.LIGHT, { UiPrefs.setTheme(context, AppTheme.LIGHT) }, { Text(tr("Terang", "Light")) })
            FilterChip(UiPrefs.theme == AppTheme.DARK, { UiPrefs.setTheme(context, AppTheme.DARK) }, { Text(tr("Gelap", "Dark")) })
        }
    }
    Fold(tr("Tampilan terminal", "Terminal appearance"), startOpen = false) {
        Text(tr("Pilih paket warna. Semua terminal langsung ikut berganti.", "Pick a color set. Every terminal switches right away."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Buttons {
            FilterChip(UiPrefs.terminalPreset == "auto", { UiPrefs.setTerminalPreset(context, "auto") }, { Text(tr("Ikuti tema", "Match theme")) })
            TerminalPresets.all.forEach { preset ->
                FilterChip(UiPrefs.terminalPreset == preset.id, { UiPrefs.setTerminalPreset(context, preset.id) }, { Text(preset.name) })
            }
        }
        val preset = TerminalPresets.current
        val fontSize = UiPrefs.terminalFontSize
        // Small live preview of the chosen colors and font size.
        androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color(preset.background), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .border(2.dp, Hb.Edge, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .padding(12.dp),
        ) {
            val mono = androidx.compose.ui.text.font.FontFamily.Monospace
            Text("hostbox:~# ls", color = androidx.compose.ui.graphics.Color(preset.foreground), fontFamily = mono, fontSize = fontSize.sp)
            androidx.compose.foundation.layout.Row {
                listOf(4 to "bots  ", 2 to "index.js  ", 1 to "error.log").forEach { (index, text) ->
                    Text(text, color = androidx.compose.ui.graphics.Color(preset.ansi[index]), fontFamily = mono, fontSize = fontSize.sp)
                }
            }
        }
        Text(tr("Ukuran huruf: $fontSize", "Font size: $fontSize"))
        Slider(
            fontSize.toFloat(), { UiPrefs.setTerminalFontSize(context, it.toInt()) },
            valueRange = UiPrefs.MIN_FONT.toFloat()..UiPrefs.MAX_FONT.toFloat(),
            steps = UiPrefs.MAX_FONT - UiPrefs.MIN_FONT - 1,
        )
    }
    Fold(tr("Server & perangkat", "Server & device"), startOpen = false) {
        Text(tr("Mulai otomatis saat perangkat menyala", "Start automatically at boot"), style = MaterialTheme.typography.titleSmall)
        Switch(app?.startOnBoot == true, { value -> vm.io { vm.settings.setApp(app!!.copy(startOnBoot = value)) } })
        Text(tr("Akses jaringan lokal (LAN)", "Local network access (LAN)"), style = MaterialTheme.typography.titleSmall)
        Text(tr("Jika nonaktif, layanan hanya dapat diakses dari perangkat ini (localhost). Perubahan berlaku setelah layanan dimulai ulang.", "When off, services are only reachable from this phone (localhost). Takes effect after the service restarts."))
        Switch(runtime.lanAccess, { value -> vm.io { vm.settings.setRuntime(runtime.copy(lanAccess = value)) } })
        Text(tr("Mode root: ", "Root mode: ") + if (runtime.rootMode) tr("aktif", "on") else tr("nonaktif", "off"), style = MaterialTheme.typography.titleSmall)
        ConfirmButton(if (runtime.rootMode) tr("Nonaktifkan", "Turn off") else tr("Aktifkan", "Turn on"), tr("Semua proses akan dihentikan. Mode root menjalankan perintah sebagai root asli, dan berkas yang dibuat mungkin tidak dapat dikelola dalam mode tanpa root.", "All processes will be stopped. Root mode runs commands as real root, and files it creates may not be manageable in non-root mode.")) {
            vm.controller.submit(tr("Mengganti mode", "Switching mode")) {
                // Only check for root when turning it on; turning it off must always work.
                if (!runtime.rootMode) ChrootRuntime(vm.paths).check()?.let { error(it) }
                vm.controller.stopEverything()
                vm.settings.setRuntime(runtime.copy(rootMode = !runtime.rootMode))
            }
        }
        Text(tr("Agar server tetap stabil, nonaktifkan optimasi baterai untuk aplikasi ini di pengaturan Android.", "For a stable server, turn off battery optimization for this app in Android settings."))
    }
}
