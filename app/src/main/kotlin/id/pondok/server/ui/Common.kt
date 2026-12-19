package id.pondok.server.ui

import id.pondok.server.tr
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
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
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    content()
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
fun ConfirmButton(label: String, warning: String, onConfirm: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }) { Text(label) }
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
