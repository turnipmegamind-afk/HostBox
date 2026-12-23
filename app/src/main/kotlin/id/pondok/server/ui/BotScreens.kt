package id.pondok.server.ui

import id.pondok.core.MenuImages
import id.pondok.server.UiPrefs
import id.pondok.server.data.Worker
import id.pondok.server.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private suspend fun restartProfile(vm: MainViewModel, worker: Worker?): Boolean {
    if (worker == null || !worker.desired) return false
    vm.controller.setWorker(worker.id, false)
    vm.controller.setWorker(worker.id, true)
    return true
}

private fun dependenciesReady(root: File?): Boolean {
    if (root == null) return false
    val manifest = File(root, "package.json")
    if (!manifest.isFile) return true
    val deps = runCatching { org.json.JSONObject(manifest.readText()).optJSONObject("dependencies") }.getOrNull() ?: return true
    if (deps.length() == 0) return true
    val modules = File(root, "node_modules")
    return deps.keys().asSequence().all { modules.resolve(it).exists() }
}

@Composable
fun BotToolsScreen(vm: MainViewModel) = Page {
    val context = LocalContext.current
    val workers by vm.workers.collectAsStateWithLifecycle()
    val schedules by vm.schedules.collectAsStateWithLifecycle()
    var report by remember { mutableStateOf("") }
    var imageReport by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val waProfile = workers.firstOrNull { it.id == UiPrefs.waProfileId && it.directory.startsWith("/root/scripts/") }
    val menuPath by produceState("/root/bots/whatsapp/data/menu.jpg", waProfile?.directory, version, vm.paths.installed) {
        value = withContext(Dispatchers.IO) {
            val dir = waProfile?.directory ?: return@withContext MenuImages.DEFAULT
            MenuImages.target(runCatching { vm.paths.guest(dir) }.getOrNull(), dir)
        }
    }
    val currentMenuPath by rememberUpdatedState(menuPath)
    val image by produceState<File?>(null, version, menuPath, vm.paths.installed) {
        value = withContext(Dispatchers.IO) {
            if (vm.paths.installed) runCatching { vm.paths.guest(menuPath).takeIf { it.isFile } }.getOrNull() else null
        }
    }
    val profileFolder by produceState(waProfile == null, waProfile?.directory, vm.paths.installed) {
        val dir = waProfile?.directory
        value = dir == null || (vm.paths.installed && withContext(Dispatchers.IO) {
            runCatching { vm.paths.guest(dir).isDirectory }.getOrDefault(false)
        })
    }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.io {
            val target = vm.paths.guest(currentMenuPath)
            target.parentFile?.mkdirs()
            val input = context.contentResolver.openInputStream(uri) ?: error(tr("Gagal membuka gambar", "Could not open the image"))
            input.use { source -> target.outputStream().use { source.copyTo(it) } }
            version++
            imageReport = tr("Gambar menu disimpan.", "Menu image saved.")
            if (waProfile == null) imageReport = tr("Gambar menu berhasil diganti", "Menu image replaced")
            else if (restartProfile(vm, waProfile)) imageReport = tr("Gambar menu diganti dan bot dimulai ulang.", "Menu image replaced and the bot restarted.")
            else imageReport = tr("Gambar menu diganti. Jalankan bot agar gambar dipakai.", "Menu image replaced. Start the bot to use it.")
        }
    }

    Fold(tr("Gambar menu WhatsApp", "WhatsApp menu image"), tr("Untuk ${waProfile?.name ?: "Bawaan HostBox"}", "For ${waProfile?.name ?: "HostBox built-in"}"), startOpen = true) {
        Text(tr("Berkas: $menuPath", "File: $menuPath"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (image != null) tr("Gambar terpasang (${image!!.length() / 1024} KB)", "Image set (${image!!.length() / 1024} KB)") else tr("Belum ada gambar", "No image yet"))
        if (waProfile != null) Text(tr("Path dicari otomatis dari kode script. Bot yang sedang aktif dimulai ulang setelah gambar diganti.", "The path is detected from the script's code. A running bot is restarted after the image changes."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Buttons {
            Button({ media.launch(arrayOf("image/*")) }, enabled = vm.paths.installed && profileFolder) {
                Text(tr("Pilih gambar", "Choose image"))
            }
            if (image != null) OutlinedButton({
                vm.io {
                    vm.paths.guest(menuPath).delete()
                    version++
                    if (waProfile != null && restartProfile(vm, waProfile)) imageReport = tr("Gambar dihapus dan bot dimulai ulang.", "Image removed and the bot restarted.")
                    else if (waProfile != null) imageReport = tr("Gambar dihapus. Jalankan ulang bot bila sedang aktif.", "Image removed. Restart the bot if it is running.")
                    else imageReport = tr("Gambar dihapus", "Image removed")
                }
            }) { Text(tr("Hapus gambar", "Remove image")) }
        }
        if (imageReport.isNotEmpty()) Text(imageReport, style = MaterialTheme.typography.bodySmall)
    }

    Fold(tr("Diagnosis", "Diagnostics"), startOpen = false) {
        Button({ vm.io {
            val ready = tr("siap", "ready")
            val missing = tr("belum terpasang", "not installed")
            val lines = ArrayList<String>()
            val node = vm.paths.installed && runCatching { vm.paths.guest("/usr/bin/node").exists() }.getOrDefault(false)
            lines += "Node.js: ${if (node) ready else missing}"
            if (waProfile != null) {
                val root = runCatching { vm.paths.guest(waProfile.directory) }.getOrNull()
                val code = if (root?.resolve("index.js")?.exists() == true) ready else missing
                val deps = if (dependenciesReady(root)) ready else missing
                lines += tr("${waProfile.name} (script): kode $code, dependensi $deps", "${waProfile.name} (script): code $code, dependencies $deps")
            }
            lines += tr("Bot bawaan HostBox:", "HostBox built-in:") + "\n" + listOf("whatsapp", "telegram").joinToString("\n") { type ->
                val dir = runCatching { vm.paths.guest("/root/bots/$type") }.getOrNull()
                val code = if (dir?.resolve("index.js")?.exists() == true) ready else missing
                val deps = when {
                    dir == null -> missing
                    type == "telegram" -> ready
                    dir.resolve("node_modules/pino/package.json").exists() && dir.resolve("node_modules/@whiskeysockets/baileys/package.json").exists() -> ready
                    else -> missing
                }
                tr("$type: kode $code, dependensi $deps", "$type: code $code, dependencies $deps")
            }
            lines += tr("Token Telegram: ", "Telegram token: ") +
                if (vm.secrets.get("telegram_token") != null) tr("tersimpan", "saved") else tr("belum diisi", "not set")
            report = lines.joinToString("\n")
        } }) { Text(tr("Jalankan pemeriksaan", "Run check")) }
        if (report.isNotEmpty()) Text(report)
    }

    Fold(tr("Pemantauan & jadwal", "Monitor & schedules"), startOpen = false) {
        Text(tr("Bot", "Bots"), fontWeight = FontWeight.Bold)
        val shown = workers.filter { it.directory.startsWith("/root/bots/") || it.id == UiPrefs.waProfileId || it.id == UiPrefs.tgProfileId }
        if (shown.isEmpty()) Text(tr("Belum ada bot.", "No bots yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else shown.forEach { Text("${it.name}: ${friendlyStatus(it.status)}") }
        Text(tr("Jadwal (atur di menu Program latar)", "Schedules (set in Background programs)"), fontWeight = FontWeight.Bold)
        if (schedules.isEmpty()) Text(tr("Belum ada jadwal.", "No schedules yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else schedules.forEach { s -> Text("${workers.firstOrNull { it.id == s.workerId }?.name}: ${s.wakeMinute / 60}:${"%02d".format(s.wakeMinute % 60)} - ${s.sleepMinute / 60}:${"%02d".format(s.sleepMinute % 60)}") }
    }
}
