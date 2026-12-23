package id.pondok.server.ui

import id.pondok.server.UiPrefs
import id.pondok.server.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun BotToolsScreen(vm: MainViewModel) = Page {
    val context = LocalContext.current
    val workers by vm.workers.collectAsStateWithLifecycle()
    val schedules by vm.schedules.collectAsStateWithLifecycle()
    var report by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val waProfile = workers.firstOrNull { it.id == UiPrefs.waProfileId && it.directory.startsWith("/root/scripts/") }
    val menuPath = if (waProfile != null) "${waProfile.directory}/data/menu.jpg" else "/root/bots/whatsapp/data/menu.jpg"
    val currentMenuPath by rememberUpdatedState(menuPath)
    val media = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.io {
            val target = vm.paths.guest(currentMenuPath)
            target.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
            report = tr("Gambar menu berhasil diganti", "Menu image replaced")
            version++
        }
    }
    Section(tr("Diagnosis", "Diagnostics")) {
        Button({ vm.io {
            val ready = tr("siap", "ready"); val missing = tr("belum terpasang", "not installed")
            report = listOf("whatsapp", "telegram").joinToString("\n") { type ->
                val dir = vm.paths.guest("/root/bots/$type")
                val code = if (dir.resolve("index.js").exists()) ready else missing
                val deps = if (type == "telegram" || dir.resolve("node_modules").exists()) ready else missing
                tr("$type: kode $code, dependensi $deps", "$type: code $code, dependencies $deps")
            } + "\nNode.js: ${if (vm.paths.installed && vm.paths.guest("/usr/bin/node").exists()) ready else missing}" +
                tr("\nToken Telegram: ", "\nTelegram token: ") +
                if (vm.secrets.get("telegram_token") != null) tr("tersimpan", "saved") else tr("belum diisi", "not set")
        } }) { Text(tr("Jalankan pemeriksaan", "Run check")) }
        Text(report)
    }
    Section(tr("Pemantauan", "Monitor")) { workers.filter { it.directory.startsWith("/root/bots/") }.forEach { Text("${it.name}: ${friendlyStatus(it.status)}") } }
    Section(tr("Jadwal (atur di menu Program latar)", "Schedules (set in Background programs)")) {
        schedules.forEach { s -> Text("${workers.firstOrNull { it.id == s.workerId }?.name}: ${s.wakeMinute / 60}:${"%02d".format(s.wakeMinute % 60)} - ${s.sleepMinute / 60}:${"%02d".format(s.sleepMinute % 60)}") }
    }
    Section(tr("Gambar menu WhatsApp", "WhatsApp menu image")) {
        val image = remember(version, menuPath) {
            if (vm.paths.installed) runCatching { vm.paths.guest(menuPath) }.getOrNull()?.takeIf { it.isFile } else null
        }
        Text(tr("Berlaku untuk bot: ${waProfile?.name ?: "Bawaan HostBox"}", "Applies to bot: ${waProfile?.name ?: "HostBox built-in"}"))
        if (waProfile != null) Text(tr("Disimpan sebagai data/menu.jpg di folder script.", "Saved as data/menu.jpg inside the script folder."))
        Text(if (image != null) tr("Gambar terpasang (${image.length() / 1024} KB)", "Image set (${image.length() / 1024} KB)") else tr("Belum ada gambar", "No image yet"))
        Buttons {
            Button({ media.launch(arrayOf("image/jpeg")) }, enabled = vm.paths.installed && (waProfile == null || vm.paths.guest(waProfile.directory).isDirectory)) {
                Text(tr("Pilih gambar JPG", "Choose JPG image"))
            }
            if (image != null) OutlinedButton({ image.delete(); version++ }) { Text(tr("Hapus gambar", "Remove image")) }
        }
    }
}
