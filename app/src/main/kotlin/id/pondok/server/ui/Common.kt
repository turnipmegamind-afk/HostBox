package id.pondok.server.ui

import id.pondok.server.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.pondok.server.runtime.ProcessHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Polls [read] every [everyMs] while the caller is on screen. The value lives in the ViewModel,
 * so returning to a screen shows the last known value immediately (no flash of empty data).
 */
@Composable
fun <T> rememberPolled(vm: MainViewModel, key: String, initial: T, everyMs: Long, read: suspend () -> T): State<T> {
    val flow = remember(key) { vm.cached(key, initial) }
    LaunchedEffect(key) {
        while (true) {
            val next = runCatching { withContext(Dispatchers.IO) { read() } }.getOrNull()
            if (next != null) flow.value = next
            delay(everyMs)
        }
    }
    return flow.collectAsStateWithLifecycle()
}

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Panel {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    content()
}

/** A lightweight collapsible card; collapsed content is not composed, so long pages stay cheap. */
@Composable
fun Fold(title: String, subtitle: String? = null, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    Column(
        Modifier.fillMaxWidth().brutal(Hb.Card, Hb.Edge, Hb.Shade).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button) { open = !open },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            Text(if (open) "▾" else "▸", fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
        if (open) content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Buttons(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, lines: Int = 1) = OutlinedTextField(
    value, onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = lines == 1, minLines = lines,
)

/** A button that asks before running a destructive or risky action. */
@Composable
fun ConfirmButton(label: String, warning: String, enabled: Boolean = true, onConfirm: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, enabled = enabled) { Text(label) }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text(label) }, text = { Text(warning) },
        confirmButton = { TextButton({ open = false; onConfirm() }) { Text(tr("Lanjutkan", "Continue")) } },
        dismissButton = { TextButton({ open = false }) { Text(tr("Batal", "Cancel")) } },
    )
}

private val lastLogs = java.util.concurrent.ConcurrentHashMap<String, String>()

@Composable
fun LogView(host: ProcessHost, id: String, lines: Int = 80) {
    val text by produceState(remember(id) { lastLogs[id] ?: "" }, id, lines) {
        while (true) { value = withContext(Dispatchers.IO) { host.tail(id, lines) }.also { lastLogs[id] = it }; delay(1500) }
    }
    SelectionContainer { Text(text.ifEmpty { tr("Belum ada log.", "No logs yet.") }, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
}
