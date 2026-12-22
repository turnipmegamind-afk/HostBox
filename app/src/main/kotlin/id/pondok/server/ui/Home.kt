package id.pondok.server.ui

import id.pondok.server.tr
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.StatFs
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pondok.core.ServiceKind
import id.pondok.server.R
import id.pondok.server.UiPrefs
import id.pondok.server.runtime.TerminalStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class Stats(
    val ramUsed: Long = 0, val ramTotal: Long = 1, val diskFree: Long = 0, val diskTotal: Long = 1,
    val battery: Int = -1, val tempC: Float = 0f, val charging: Boolean = false, val uptime: Long = 0,
)

private fun readStats(context: Context, vm: MainViewModel): Stats {
    val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    val disk = StatFs(context.filesDir.path)
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    return Stats(
        ramUsed = (memory.totalMem - memory.availMem) shr 20, ramTotal = memory.totalMem shr 20,
        diskFree = disk.availableBytes shr 20, diskTotal = disk.totalBytes shr 20,
        battery = if (level >= 0) level * 100 / scale else -1,
        tempC = (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
        uptime = vm.controller.host.oldestUptime(),
    )
}

private fun duration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
}

private fun gb(mb: Long) = "%.1f GB".format(mb / 1024.0)

@Composable
private fun Meter(fraction: Float, tone: Color) {
    val filled = (fraction.coerceIn(0f, 1f) * 10).roundToInt()
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(10) { i ->
            Box(
                Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i < filled) tone else Hb.Ink.copy(alpha = 0.08f)),
            )
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, title: String, detail: String, fraction: Float?, tint: Color) {
    Column(
        modifier.brutal(Hb.Card, Hb.Edge, Hb.Shade, radius = 12.dp).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(tint).border(1.5.dp, Hb.Edge, CircleShape))
            Text(title, color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 13.sp)
        }
        Text(detail, color = Hb.Muted, fontSize = 12.sp)
        if (fraction != null) Meter(fraction, Hb.Ink.copy(alpha = 0.78f))
    }
}

@Composable
private fun Chip(text: String, color: Color) {
    Row(
        Modifier.background(Hb.Card, RoundedCornerShape(50)).border(1.5.dp, Hb.Edge, RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, color = Hb.Ink, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun ServiceCard(title: String, subtitle: String, art: Int, chip: String, chipColor: Color, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(Hb.Card, onClick = onClick).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(art), null, Modifier.size(64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(title, Modifier.weight(1f), color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Chip(chip, chipColor)
            }
            Text(subtitle, color = Hb.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Text("$action →", color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 12.sp)
        }
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, open: (Route) -> Unit) = Page {
    val context = LocalContext.current
    val workers by vm.workers.collectAsStateWithLifecycle()
    val health by vm.controller.health.collectAsStateWithLifecycle()
    val ready by rememberReadiness(vm)
    val stats by rememberPolled(vm, "home-stats", Stats(), 3000) { readStats(context, vm) }
    val latest by rememberPolled<Pair<String, String>?>(vm, "home-log", null, 2000) { vm.controller.host.latestLog() }
    val active = workers.count { it.status == "RUNNING" } + health.values.count { it.name == "HEALTHY" || it.name == "STARTING" }
    val on = active > 0
    var confirmOff by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.img_mascot), tr("Logo HostBox", "HostBox logo"), Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text("HostBox", color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 20.sp)
            Text(tr("Server mini di genggaman Anda", "A mini server in your pocket"), color = Hb.Muted, fontSize = 12.sp)
        }
        IconButton({ open(Route.SETTINGS) }) { Icon(Icons.Filled.Settings, tr("Pengaturan", "Settings"), tint = Hb.Ink) }
    }

    Row(
        Modifier.fillMaxWidth().brutal(if (on) Hb.HeroOn else Hb.HeroOff, Hb.Edge, Hb.Shade).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (on) tr("Server aktif", "Server is running") else tr("Server nonaktif", "Server is idle"), color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 22.sp)
            Text(
                if (on) tr("Perangkat ini sedang menjalankan server Anda. Pastikan tetap terhubung ke internet.", "This phone is running your server. Keep it connected to the internet.") else tr("Pilih layanan yang ingin dijalankan di bawah ini.", "Choose what you want to run below."),
                color = Hb.Ink.copy(alpha = 0.8f), fontSize = 13.sp, lineHeight = 18.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(if (on) tr("BERJALAN", "RUNNING") else tr("NONAKTIF", "IDLE"), if (on) Hb.Green else Hb.Amber)
                Text(if (on) duration(stats.uptime) else tr("$active aktif", "$active active"), color = Hb.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Same server box in both states: asleep when idle, awake when something runs.
            Crossfade(on, animationSpec = tween(220), label = "server-art") { awake ->
                Image(painterResource(if (awake) R.drawable.ill_awake else R.drawable.ill_sleep), null, Modifier.size(72.dp))
            }
            Switch(on, { wantOn ->
                if (!wantOn) confirmOff = true
                else vm.controller.message.value = tr("Aktifkan bot atau website melalui kartu di bawah.", "Turn on a bot or website from the cards below.")
            }, colors = SwitchDefaults.colors(
                checkedTrackColor = Hb.Shade, checkedThumbColor = Hb.Lime, checkedBorderColor = Hb.Edge,
                uncheckedTrackColor = Hb.Card, uncheckedThumbColor = Hb.Ink, uncheckedBorderColor = Hb.Edge,
            ))
        }
    }
    if (confirmOff) AlertDialog(
        onDismissRequest = { confirmOff = false }, title = { Text(tr("Hentikan semua layanan?", "Stop all services?")) },
        text = { Text(tr("Bot, website, dan terminal akan dihentikan.", "Bots, websites, and terminals will be stopped.")) },
        confirmButton = { TextButton({ confirmOff = false; vm.io { vm.controller.stopEverything() } }) { Text(tr("Hentikan", "Stop")) } },
        dismissButton = { TextButton({ confirmOff = false }) { Text(tr("Batal", "Cancel")) } },
    )

    BusyPanel(vm)

    val featured = workers.firstOrNull { it.id == UiPrefs.defaultWorkerId }
    if (featured != null) {
        val isScript = featured.directory.startsWith("/root/scripts/")
        val chipColor = when (featured.status) {
            "RUNNING", "STARTING" -> Hb.Green
            "SLEEPING" -> Hb.Amber
            else -> Hb.Red
        }
        Row(
            Modifier.fillMaxWidth().brutal(Hb.Card, Hb.Edge, Hb.Shade, radius = 12.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (isScript) tr("SCRIPT UTAMA", "FEATURED SCRIPT") else tr("PROGRAM UTAMA", "FEATURED PROGRAM"),
                    color = Hb.Muted, fontWeight = FontWeight.Black, fontSize = 11.sp)
                Text(featured.name, color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(friendlyStatus(featured.status), chipColor)
                    Text(featured.command, color = Hb.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Switch(featured.desired, { value ->
                    vm.io {
                        // Scripts may have been started from their pairing terminal session.
                        if (isScript) TerminalStore.close("script-${featured.name}")
                        vm.controller.setWorker(featured.id, value)
                    }
                }, colors = SwitchDefaults.colors(
                    checkedTrackColor = Hb.Shade, checkedThumbColor = Hb.Lime, checkedBorderColor = Hb.Edge,
                    uncheckedTrackColor = Hb.Card, uncheckedThumbColor = Hb.Ink, uncheckedBorderColor = Hb.Edge,
                ))
                TextButton({ open(if (isScript) Route.SCRIPTS else Route.WORKERS) }, contentPadding = PaddingValues(0.dp)) {
                    Text(tr("Ganti", "Change"), color = Hb.Link, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Tile(Modifier.weight(1f), "RAM · ${stats.ramUsed * 100 / stats.ramTotal.coerceAtLeast(1)}%", "${gb(stats.ramUsed)} / ${gb(stats.ramTotal)}",
            stats.ramUsed / stats.ramTotal.coerceAtLeast(1).toFloat(), Hb.Sky)
        Tile(Modifier.weight(1f), tr("PENYIMPANAN", "STORAGE"), tr("${gb(stats.diskFree)} tersedia", "${gb(stats.diskFree)} free"), 1f - stats.diskFree / stats.diskTotal.coerceAtLeast(1).toFloat(), Hb.Lilac)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Tile(Modifier.weight(1f), tr("BATERAI", "BATTERY"), if (stats.battery >= 0) "${stats.battery}%${if (stats.charging) tr(" · mengisi daya", " · charging") else ""}" else "-",
            if (stats.battery >= 0) stats.battery / 100f else null, Hb.Mint)
        Tile(Modifier.weight(1f), tr("SUHU", "TEMPERATURE"), "%.1f°C".format(stats.tempC), (stats.tempC / 50f), Hb.CoralSoft)
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(painterResource(R.drawable.ill_sparkle), null, Modifier.size(18.dp))
        Text(tr("Apa yang ingin Anda jalankan?", "What would you like to run?"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
    }
    BotCard(workers, "whatsapp", tr("Bot WhatsApp", "WhatsApp bot"), tr("Balasan otomatis, catatan, pengingat, dan moderasi grup", "Auto replies, notes, reminders, and group moderation"), R.drawable.ill_bot_chat) { open(Route.BOT_WA) }
    BotCard(workers, "telegram", tr("Bot Telegram", "Telegram bot"), tr("Menu, catatan, pengingat, dan katalog", "Menus, notes, reminders, and a catalog"), R.drawable.ill_bot_plane) { open(Route.BOT_TG) }
    val webOn = health[ServiceKind.NGINX.name]?.name == "HEALTHY"
    ServiceCard("Website", tr("Jalankan situs langsung dari perangkat ini", "Host a site right from this phone"), R.drawable.ill_web, if (webOn) tr("AKTIF", "ON") else tr("NONAKTIF", "OFF"), if (webOn) Hb.Green else Hb.Red,
        if (ready.web) tr("LIHAT SITUS", "OPEN SITE") else tr("SIAPKAN", "SET UP")) { open(Route.WEB) }

    // Soft dark-on-light log card instead of a black block.
    Column(
        Modifier.fillMaxWidth().brutal(Hb.Sunken, Hb.Edge, Hb.Shade, radius = 12.dp).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) Hb.Green else Hb.Muted))
            Text(tr("LOG TERKINI", "LIVE LOG"), color = Hb.Ink, fontWeight = FontWeight.Black, fontSize = 11.sp)
        }
        val log = latest
        if (log == null) Text(tr("Belum ada aktivitas.", "No activity yet."), color = Hb.Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        else log.second.lines().filter { it.isNotBlank() }.takeLast(3).forEach {
            Text("${log.first}: $it", color = Hb.Ink.copy(alpha = 0.85f), fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton({ open(Route.LOGS) }, contentPadding = PaddingValues(0.dp)) { Text(tr("Lihat semua log →", "View all logs →"), color = Hb.Link, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun BotCard(workers: List<id.pondok.server.data.Worker>, type: String, title: String, subtitle: String, art: Int, onClick: () -> Unit) {
    val profileId = if (type == "whatsapp") UiPrefs.waProfileId else UiPrefs.tgProfileId
    val worker = workers.firstOrNull { it.id == profileId && it.directory.startsWith("/root/scripts/") }
        ?: workers.firstOrNull { it.directory == "/root/bots/$type" }
    val (chip, color) = when (worker?.status) {
        "RUNNING", "STARTING" -> tr("AKTIF", "ON") to Hb.Green
        "SLEEPING" -> tr("JEDA", "PAUSED") to Hb.Amber
        "BACKOFF", "FAILED" -> tr("BERMASALAH", "ERROR") to Hb.Red
        else -> tr("NONAKTIF", "OFF") to Hb.Red
    }
    ServiceCard(title, subtitle, art, chip, color, if (worker == null) tr("SIAPKAN", "SET UP") else tr("KELOLA", "MANAGE"), onClick)
}
