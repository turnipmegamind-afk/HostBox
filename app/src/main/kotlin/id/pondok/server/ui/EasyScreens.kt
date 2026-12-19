package id.pondok.server.ui

import id.pondok.server.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pondok.core.Preset
import id.pondok.core.ServiceKind
import id.pondok.server.R
import id.pondok.server.runtime.deleteRecursivelySafe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What is already on disk, refreshed while a screen is visible. */
data class Readiness(
    val debian: Boolean = false, val node: Boolean = false, val web: Boolean = false,
    val waCode: Boolean = false, val waPaired: Boolean = false, val tgCode: Boolean = false,
)

private fun readiness(vm: MainViewModel): Readiness {
    if (!vm.paths.installed) return Readiness()
    fun has(path: String) = runCatching { vm.paths.guest(path).exists() }.getOrDefault(false)
    val paired = runCatching { "\"account\"" in vm.paths.guest("/root/bots/whatsapp/session/creds.json").readText() }.getOrDefault(false)
    return Readiness(
        debian = true,
        node = has("/usr/bin/node") && has("/usr/bin/npm"),
        web = vm.controller.isServiceInstalled(ServiceKind.NGINX) && vm.controller.isServiceInstalled(ServiceKind.PHP_FPM),
        waCode = has("/root/bots/whatsapp/node_modules/pino/package.json") &&
            has("/root/bots/whatsapp/node_modules/@whiskeysockets/baileys/package.json"),
        waPaired = paired,
        tgCode = has("/root/bots/telegram/index.js"),
    )
}

@Composable
fun rememberReadiness(vm: MainViewModel): State<Readiness> =
    rememberPolled(vm, "readiness", Readiness(), 1500) { readiness(vm) }

/** Installs whatever is still missing, in order, as one job. */
private suspend fun ensureDebian(vm: MainViewModel) {
    if (vm.paths.installed) return
    vm.installer.install()
    check(vm.paths.installed) { vm.installer.progress.value.error ?: tr("Instalasi Linux belum selesai", "Linux installation is not complete") }
}

private fun setUpBot(vm: MainViewModel, type: String) = vm.controller.submit(tr("Menyiapkan bot", "Setting up the bot")) {
    ensureDebian(vm)
    if (!vm.paths.guest("/usr/bin/npm").exists()) vm.controller.installPresetNow(Preset.NODE)
    vm.dao.allWorkers().filter { it.directory == "/root/bots/$type" }.forEach { vm.controller.setWorker(it.id, false) }
    val worker = vm.scripts.installBot(type)
    // Normally already unpacked from the APK; npm is only the fallback.
    if (type == "whatsapp" && !vm.paths.guest("/root/bots/whatsapp/node_modules/pino/package.json").exists()) {
        vm.controller.npmInstallNow(worker)
    }
}

/** Progress of the running job in plain words. Technical output stays in the Log screen. */
@Composable
fun BusyPanel(vm: MainViewModel) {
    val busy by vm.controller.busy.collectAsStateWithLifecycle()
    val detail by vm.controller.message.collectAsStateWithLifecycle()
    val install by vm.installer.progress.collectAsStateWithLifecycle()
    val apt by vm.controller.apt.collectAsStateWithLifecycle()
    val label = busy ?: return
    Panel {
        Text(label, fontWeight = FontWeight.SemiBold)
        if (install.busy) {
            LinearProgressIndicator(progress = { install.percent / 100f }, modifier = Modifier.fillMaxWidth())
            Text(install.message)
        } else if (apt != null) {
            val step = apt!!
            LinearProgressIndicator(progress = { step.percent / 100f }, modifier = Modifier.fillMaxWidth())
            val verb by vm.controller.aptVerb.collectAsStateWithLifecycle()
            Text("${if (step.downloading) tr("Mengunduh berkas", "Downloading files") else verb} ${step.percent}%")
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            if (detail.isNotEmpty()) Text(detail, maxLines = 2)
        }
        Text(tr("Proses ini memerlukan 5–15 menit. Pastikan koneksi internet tetap aktif.", "This takes 5–15 minutes. Keep your internet connection on."), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun BotScreen(vm: MainViewModel, type: String) = Page {
    val whatsapp = type == "whatsapp"
    val workers by vm.workers.collectAsStateWithLifecycle()
    val busy by vm.controller.busy.collectAsStateWithLifecycle()
    val code by vm.controller.pairingCode.collectAsStateWithLifecycle()
    val pairingStatus by vm.controller.pairingStatus.collectAsStateWithLifecycle()
    val ready by rememberReadiness(vm)
    val worker = workers.firstOrNull { it.directory == "/root/bots/$type" }
    val secretName = if (whatsapp) "wa_owner" else "telegram_token"
    var secret by remember { mutableStateOf("") }
    // Reading the Keystore can take a while, so it never runs on the main thread (it made the tab switch stutter).
    val secretState = remember(secretName) { vm.cached("has-$secretName", false) }
    val hasSecret by secretState.collectAsStateWithLifecycle()
    LaunchedEffect(secretName) {
        secretState.value = withContext(Dispatchers.IO) { runCatching { vm.secrets.get(secretName) != null }.getOrDefault(false) }
    }
    var number by remember { mutableStateOf("") }
    var agreed by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }

    val installed = worker != null && if (whatsapp) ready.waCode else ready.tgCode
    val connected = installed && if (whatsapp) ready.waPaired else hasSecret

    Heading(if (whatsapp) tr("Bot WhatsApp", "WhatsApp bot") else tr("Bot Telegram", "Telegram bot"), tr("Ikuti tiga langkah berikut. Cukup dilakukan satu kali.", "Follow these three steps. You only need to do this once."),
        if (whatsapp) R.drawable.ill_bot_chat else R.drawable.ill_bot_plane)
    BusyPanel(vm)

    Step(1, tr("Siapkan bot", "Set up the bot"), done = installed, active = !installed) {
        Text(tr("Semua komponen yang diperlukan akan dipasang secara otomatis.", "Everything required is installed automatically."))
        if (whatsapp) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(agreed, { agreed = it })
            Text(tr("Saya memahami bahwa bot ini tidak resmi dan nomornya dapat diblokir oleh WhatsApp. Saya akan menggunakan nomor cadangan.", "I understand this bot is unofficial and WhatsApp may ban its number. I will use a spare number."))
        }
        BigButton(if (worker == null) tr("Siapkan sekarang", "Set up now") else tr("Coba pasang ulang", "Try installing again"), enabled = busy == null && (agreed || !whatsapp)) { setUpBot(vm, type) }
    }

    Step(2, if (whatsapp) tr("Hubungkan WhatsApp", "Connect WhatsApp") else tr("Masukkan token", "Enter the token"), done = connected, active = installed && !connected) {
        if (whatsapp) {
            Text(tr("Masukkan nomor yang akan digunakan sebagai bot.", "Enter the number the bot will use."))
            OutlinedTextField(number, { number = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("Nomor bot, contoh: 62812...", "Bot number, e.g. 62812...")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            BigButton(if (code == null) tr("Minta kode", "Get code") else tr("Minta kode baru", "Get a new code"), enabled = number.length >= 10) {
                vm.io {
                    worker?.let { vm.controller.setWorker(it.id, false) }
                    vm.controller.startPairing(number)
                }
            }
            code?.let {
                Text(it.chunked(4).joinToString(" "), fontSize = 36.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text(tr("Di WhatsApp nomor bot, buka Setelan > Perangkat tertaut > Tautkan perangkat, lalu pilih Tautkan dengan nomor telepon.", "In WhatsApp on the bot's number, open Settings > Linked devices > Link a device, then choose Link with phone number instead."))
            }
            if (pairingStatus.isNotEmpty()) Text(pairingStatus, color = MaterialTheme.colorScheme.tertiary)
        } else {
            Text(tr("Buka @BotFather di Telegram, kirim /newbot, lalu tempel token yang diberikan di sini.", "Open @BotFather in Telegram, send /newbot, then paste the token it gives you here."))
            OutlinedTextField(secret, { secret = it }, Modifier.fillMaxWidth(), label = { Text(tr("Token bot", "Bot token")) },
                visualTransformation = PasswordVisualTransformation(), singleLine = true)
            BigButton(tr("Simpan token", "Save token"), enabled = secret.isNotBlank()) {
                vm.secrets.put(secretName, secret.trim()); secret = ""; secretState.value = true
            }
        }
    }

    Step(3, tr("Aktifkan", "Turn on"), done = false, active = connected) {
        val status = worker?.status ?: "STOPPED"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(friendlyStatus(status), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(if (whatsapp) tr("Kirim !menu ke nomor bot untuk mencobanya.", "Send !menu to the bot's number to try it.") else tr("Kirim /menu ke bot Anda untuk mencobanya.", "Send /menu to your bot to try it."))
            }
            var on by remember(worker?.desired) { mutableStateOf(worker?.desired == true) }
            Switch(on, { value -> on = value; worker?.let { w -> vm.io { vm.controller.setWorker(w.id, value) } } })
        }
    }

    if (worker != null) {
        TextButton({ details = !details }) { Text(if (details) tr("Sembunyikan bantuan", "Hide help") else tr("Mengalami kendala?", "Having trouble?")) }
        if (details) Panel {
            if (whatsapp) {
                Text(tr("Nomor pemilik (untuk perintah !owner, opsional)", "Owner number (for the !owner command, optional)"))
                OutlinedTextField(secret, { secret = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (hasSecret) tr("Sudah tersimpan", "Saved") else "62812...") })
                TextButton({ vm.secrets.put(secretName, secret); secret = ""; secretState.value = true }, enabled = secret.length >= 10) { Text(tr("Simpan", "Save")) }
            } else TextButton({ vm.secrets.remove(secretName); secretState.value = false }) { Text(tr("Ganti token", "Change token")) }
            OutlinedButton({ setUpBot(vm, type) }, enabled = busy == null) { Text(tr("Pasang ulang komponen", "Reinstall components")) }
            if (whatsapp) ConfirmButton(tr("Putuskan sambungan WhatsApp", "Disconnect WhatsApp"), tr("Sesi akan dihapus dan Anda perlu menautkan ulang perangkat.", "The session will be deleted and you will need to link the device again.")) {
                vm.io {
                    vm.controller.setWorker(worker.id, false)
                    vm.paths.guest("/root/bots/whatsapp/session").deleteRecursivelySafe()
                    vm.controller.pairingStatus.value = ""
                }
            }
            Text(tr("Catatan teknis", "Technical log"), fontWeight = FontWeight.SemiBold)
            LogView(vm.controller.host, "worker-${worker.id}")
        }
    }
}

@Composable
fun WebScreen(vm: MainViewModel, open: (Route) -> Unit) = Page {
    val health by vm.controller.health.collectAsStateWithLifecycle()
    val services by vm.services.collectAsStateWithLifecycle()
    val busy by vm.controller.busy.collectAsStateWithLifecycle()
    val ready by rememberReadiness(vm)
    val uri = LocalUriHandler.current
    val on = services.any { it.kind == "NGINX" && it.desired }

    Heading("Website", tr("Situs Anda berjalan langsung dari perangkat ini.", "Your site runs right from this phone."), R.drawable.ill_web)
    BusyPanel(vm)
    Step(1, tr("Siapkan website", "Set up the website"), done = ready.web, active = !ready.web) {
        BigButton(tr("Siapkan sekarang", "Set up now"), enabled = busy == null) {
            vm.controller.submit(tr("Menyiapkan website", "Setting up the website")) { ensureDebian(vm); vm.controller.installPresetNow(Preset.WEB) }
        }
    }
    Step(2, tr("Aktifkan", "Turn on"), done = false, active = ready.web) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (!on) tr("Nonaktif", "Off") else if (health["NGINX"]?.name == "HEALTHY") tr("Aktif", "Running") else tr("Sedang dijalankan", "Starting"), Modifier.weight(1f), fontSize = 20.sp)
            Switch(on, { value -> vm.io {
                vm.controller.setService(ServiceKind.NGINX, value)
                if (!value) vm.controller.setService(ServiceKind.PHP_FPM, false)
            } })
        }
        if (on) BigButton(tr("Buka website", "Open website")) { uri.openUri("http://localhost:8080") }
    }
    if (ready.web) {
        OutlinedButton({ open(Route.FILES) }) { Text(tr("Ubah konten website (folder /var/www)", "Edit website content (/var/www folder)")) }
        TextButton({ open(Route.PROJECTS) }) { Text(tr("Tambahkan website lain", "Add another website")) }
    }
}

private fun menuIcon(route: Route): Pair<Int, androidx.compose.ui.graphics.Color> = when (route) {
    Route.GUIDE -> R.drawable.ic_m_guide to Hb.Butter
    Route.BACKUP -> R.drawable.ic_m_backup to Hb.Sky
    Route.SETTINGS -> R.drawable.ic_m_settings to Hb.Lilac
    Route.TERMINAL -> R.drawable.ic_m_terminal to Hb.LimeSoft
    Route.FILES -> R.drawable.ic_m_files to Hb.Butter
    Route.WORKERS -> R.drawable.ic_m_workers to Hb.Mint
    Route.SCRIPTS -> R.drawable.ic_m_scripts to Hb.CoralSoft
    Route.PROJECTS -> R.drawable.ic_m_projects to Hb.Sky
    Route.DATABASE -> R.drawable.ic_m_database to Hb.Lilac
    Route.SERVICES -> R.drawable.ic_m_services to Hb.Mint
    Route.PACKAGES -> R.drawable.ic_m_packages to Hb.CoralSoft
    Route.SETUP -> R.drawable.ic_m_setup to Hb.LimeSoft
    Route.BOT_TOOLS -> R.drawable.ic_m_tools to Hb.Butter
    Route.LOGS -> R.drawable.ic_m_logs to Hb.Sky
    Route.TUNNEL -> R.drawable.ic_m_tunnel to Hb.Mint
    else -> R.drawable.ic_m_about to Hb.Lilac
}

@Composable
fun MoreScreen(tunnel: Boolean, open: (Route) -> Unit) = Page {
    Heading(tr("Lainnya", "More"), tr("Alat lanjutan untuk pengguna yang terbiasa mengelola server.", "Advanced tools for people comfortable managing servers."), R.drawable.img_mascot)
    val routes = listOf(Route.GUIDE, Route.BACKUP, Route.SETTINGS, Route.TERMINAL, Route.FILES, Route.WORKERS, Route.SCRIPTS,
        Route.PROJECTS, Route.DATABASE, Route.SERVICES, Route.PACKAGES, Route.SETUP, Route.BOT_TOOLS, Route.LOGS, Route.TUNNEL, Route.ABOUT)
    routes.filter { it != Route.TUNNEL || tunnel }.forEach { route ->
        val (icon, tint) = menuIcon(route)
        Row(
            Modifier.fillMaxWidth().pressable(Hb.Card, radius = 12.dp, offset = 3.dp) { open(route) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(tint)
                    .border(2.dp, Hb.Edge, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(icon), null, Modifier.size(24.dp), tint = Color.Unspecified) }
            Column(Modifier.weight(1f)) {
                Text(route.title, fontSize = 15.sp, fontWeight = FontWeight.Black)
                Text(route.hint, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            Text("→", fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
    }
}
