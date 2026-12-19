package id.pondok.server.ui

import id.pondok.server.tr
import id.pondok.server.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.StatFs
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pondok.core.Preset
import id.pondok.core.ServiceKind
import id.pondok.server.data.AppSettings
import id.pondok.server.data.RuntimeConfig
import id.pondok.server.runtime.ChrootRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun deviceReport(context: Context, path: String): String {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    val online = context.getSystemService(ConnectivityManager::class.java).activeNetwork != null
    val free = StatFs(path).availableBytes shr 20
    return "ABI: ${Build.SUPPORTED_ABIS.firstOrNull()}\n" +
        tr("RAM tersedia: ", "Available RAM: ") + "${memory.availMem shr 20}/${memory.totalMem shr 20} MB\n" +
        tr("Penyimpanan kosong: ", "Free storage: ") + "$free MB\n" +
        tr("Jaringan: ", "Network: ") + if (online) tr("terhubung", "connected") else tr("tidak terhubung", "offline")
}

@Composable
fun OnboardingScreen(vm: MainViewModel) = Page {
    val context = LocalContext.current
    fun finish(root: Boolean) = vm.io {
        // Never enable root mode unless su really grants root; otherwise every command would fail.
        if (root) ChrootRuntime(vm.paths).check()?.let { message ->
            withContext(Dispatchers.Main) { android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show() }
            return@io
        }
        vm.settings.setRuntime(RuntimeConfig(rootMode = root))
        vm.settings.setApp(AppSettings(onboarded = true))
    }
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.img_mascot), "HostBox", Modifier.size(140.dp))
    }
    Heading(tr("Jadikan HP Anda server", "Turn this phone into a server"), tr("Jalankan bot WhatsApp, bot Telegram, dan website tanpa root dan tanpa komputer.", "Run WhatsApp bots, Telegram bots, and websites with no root and no computer."))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(R.drawable.ill_bot_chat, R.drawable.ill_bot_plane, R.drawable.ill_web).forEach {
            Image(painterResource(it), null, Modifier.weight(1f).aspectRatio(1f))
        }
    }
    Panel {
        Text(tr("Sebelum memulai", "Before you start"), style = MaterialTheme.typography.titleMedium)
        Text(tr("Hubungkan ke Wi-Fi, sediakan ruang kosong minimal 1,5 GB, dan pastikan baterai cukup.", "Connect to Wi-Fi, free up at least 1.5 GB of storage, and make sure the battery is charged."))
        Text(deviceReport(context, context.filesDir.path), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    BigButton(tr("Mulai", "Get started")) { finish(false) }
    ConfirmButton(tr("Saya memiliki akses root (lanjutan)", "I have root access (advanced)"), tr("Perintah di Debian akan dijalankan sebagai root asli dan berpotensi merusak perangkat.", "Commands in Debian will run as real root and could damage the device.")) { finish(true) }
}

@Composable
fun SetupScreen(vm: MainViewModel) = Page {
    val progress by vm.installer.progress.collectAsStateWithLifecycle()
    Section(tr("Debian trixie (image resmi)", "Debian trixie (official image)")) {
        Text(tr("Ukuran unduhan sekitar 30–50 MB, diverifikasi dengan SHA-256, dan dapat dilanjutkan jika terputus.", "About a 30–50 MB download, verified with SHA-256, and resumable if interrupted."))
        if (progress.busy || progress.percent > 0) {
            LinearProgressIndicator(progress = { progress.percent / 100f })
            Text("${progress.percent}% ${progress.message}")
        }
        progress.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        fun install(again: Boolean) = vm.controller.submit(tr("Memasang Debian", "Installing Debian")) { vm.installer.install(again) }
        if (!vm.paths.installed) Button({ install(false) }, enabled = !progress.busy) { Text(if (progress.error == null) tr("Pasang", "Install") else tr("Coba lagi", "Try again")) }
        else ConfirmButton(tr("Pasang ulang", "Reinstall"), tr("Semua data di dalam Debian, termasuk sesi bot dan database, akan dihapus.", "All data inside Debian, including bot sessions and databases, will be deleted.")) { install(true) }
    }
}

@Composable
fun PackagesScreen(vm: MainViewModel) = Page {
    val states by vm.packages.collectAsStateWithLifecycle()
    val busy by vm.controller.busy.collectAsStateWithLifecycle()
    BusyPanel(vm)
    Text(tr("Perbarui hanya mengunduh jika tersedia versi baru. Ukuran sudah termasuk komponen pendukung.", "Update only downloads when a new version is available. Sizes include supporting components."))
    Preset.values().forEach { preset ->
        val state = states.firstOrNull { it.preset == preset.name }
        val installed = state?.status == "INSTALLED"
        Section(preset.title) {
            Text(when {
                installed -> tr("Terpasang ${state!!.version}", "Installed ${state!!.version}")
                state?.status == "FAILED" -> tr("Gagal terpasang", "Installation failed")
                else -> tr("Belum terpasang", "Not installed")
            })
            val otherDatabase = !installed && preset.database &&
                states.any { s -> s.status == "INSTALLED" && s.preset != preset.name && Preset.values().firstOrNull { p -> p.name == s.preset }?.database == true }
            Buttons {
                if (otherDatabase) ConfirmButton(tr("Pasang", "Install"), tr("Database lain sudah terpasang. Menjalankan dua database membutuhkan RAM dan penyimpanan jauh lebih besar.", "Another database is already installed. Running two databases uses much more RAM and storage.")) { vm.controller.installPreset(preset) }
                else Button({ vm.controller.installPreset(preset) }, enabled = busy == null) { Text(if (installed) tr("Perbarui", "Update") else tr("Pasang", "Install")) }
                if (installed) ConfirmButton(tr("Hapus", "Remove"), tr("Paket ${preset.title} akan dihapus. Data Anda tetap aman, tetapi fitur yang menggunakannya akan berhenti berfungsi.", "The ${preset.title} package will be removed. Your data is kept, but features that use it will stop working.")) { vm.controller.removePreset(preset) }
            }
        }
    }
    Section(tr("Log apt", "apt log")) { LogView(vm.controller.host, "apt") }
}

@Composable
fun ServicesScreen(vm: MainViewModel) = Page {
    val health by vm.controller.health.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<ServiceKind?>(null) }
    var key by remember { mutableStateOf("") }
    // Scanning the Debian folders is disk work: do it off the main thread, and only when health changes.
    val installedKinds by produceState(vm.cached("installed-services", emptySet<ServiceKind>()).value, health) {
        value = withContext(Dispatchers.IO) { ServiceKind.values().filter { vm.controller.isServiceInstalled(it) }.toSet() }
        vm.cached("installed-services", emptySet<ServiceKind>()).value = value
    }
    ServiceKind.values().forEach { kind ->
        val installed = kind in installedKinds
        Section(kind.label + if (kind.port > 0) " (port ${kind.port})" else "") {
            Text(if (!installed) tr("Belum terpasang", "Not installed") else when (health[kind.name]?.name) {
                "HEALTHY" -> tr("Aktif", "Running")
                "STARTING" -> tr("Sedang dijalankan", "Starting")
                "UNRESPONSIVE" -> tr("Tidak merespons", "Not responding")
                "DEAD" -> tr("Berhenti tiba-tiba, periksa Log", "Stopped unexpectedly, check the log")
                else -> tr("Nonaktif", "Stopped")
            })
            Buttons {
                Button({ vm.io { vm.controller.setService(kind, true) } }, enabled = installed) { Text(tr("Jalankan", "Start")) }
                OutlinedButton({ vm.io { vm.controller.setService(kind, false) } }) { Text(tr("Hentikan", "Stop")) }
                OutlinedButton({ vm.io { vm.controller.setService(kind, false); delay(1500); vm.controller.setService(kind, true) } }, enabled = installed) { Text(tr("Mulai ulang", "Restart")) }
                TextButton({ open = if (open == kind) null else kind }) { Text("Log") }
            }
            if (open == kind) LogView(vm.controller.host, "svc-${kind.name}")
        }
    }
    Section(tr("Kunci publik SSH", "SSH public key")) {
        Text(tr("Login SSH hanya dapat menggunakan kunci publik.", "SSH login accepts public keys only."))
        Field("ssh-ed25519 ...", key, { key = it })
        Button({ vm.io {
            require(key.startsWith("ssh-") && '\n' !in key) { tr("Kunci publik tidak valid", "Invalid public key") }
            vm.paths.guest("/root/.ssh").mkdirs()
            val file = vm.paths.guest("/root/.ssh/authorized_keys")
            file.appendText(key.trim() + "\n")
            id.pondok.server.runtime.AndroidFs.chmod(file, 0x180)
            key = ""
        } }) { Text(tr("Tambahkan", "Add")) }
    }
}
