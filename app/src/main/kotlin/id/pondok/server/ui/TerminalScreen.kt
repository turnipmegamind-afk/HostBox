package id.pondok.server.ui

import id.pondok.server.tr
import id.pondok.server.UiPrefs
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.termux.terminal.TerminalColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import id.pondok.server.runtime.TerminalStore

private class Client(private val context: Context) : TerminalSessionClient, TerminalViewClient {
    var view: TerminalView? = null
    var ctrl = false
    /** Called when the emulator is created on first layout, so colors can be applied to it. */
    var onEmulatorReady: () -> Unit = {}
    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    override fun onTextChanged(changedSession: TerminalSession) { view?.onScreenUpdated() }
    override fun onTitleChanged(changedSession: TerminalSession) {}
    override fun onSessionFinished(finishedSession: TerminalSession) {}
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
        clipboard.setPrimaryClip(ClipData.newPlainText("terminal", text.orEmpty()))
    }
    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.let { session?.emulator?.paste(it.toString()) }
    }
    override fun onBell(session: TerminalSession) {}
    override fun onColorsChanged(session: TerminalSession) {}
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun getTerminalCursorStyle(): Int? = null

    override fun onScale(scale: Float) = 1f
    override fun onSingleTapUp(e: MotionEvent) {
        view?.requestFocus()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
    }
    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) {}
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession) = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = ctrl.also { ctrl = false }
    override fun readAltKey() = false
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession) = false
    override fun onEmulatorSet() { onEmulatorReady() }

    // Deliberately silent: terminal content may contain secrets.
    override fun logError(tag: String?, message: String?) {}
    override fun logWarn(tag: String?, message: String?) {}
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
    override fun logStackTrace(tag: String?, e: Exception?) {}
}

@Composable
fun TerminalScreen(vm: MainViewModel, key: String, initialCommand: String?, modifier: Modifier = Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val client = remember { Client(context) }
    var session by remember(key) { mutableStateOf<TerminalSession?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(key) {
        try {
            check(vm.paths.installed) { tr("Pasang Debian terlebih dahulu.", "Install Debian first.") }
            session = TerminalStore.open(key, vm.engines.current(), initialCommand, client)
            vm.controller.wakeService()
        } catch (e: Exception) { error = e.message }
    }
    Column(modifier.imePadding()) {
        error?.let { Text(it) }
        val active = session ?: return@Column
        // Read here so a change in Settings recomposes and re-styles the open terminal.
        val preset = TerminalPresets.current
        val fontSize = UiPrefs.terminalFontSize
        fun TerminalView.style() {
            TerminalColors.COLOR_SCHEME.updateWith(preset.toProperties())
            active.emulator?.mColors?.reset()
            setBackgroundColor(preset.background)
            setTextSize((fontSize * resources.displayMetrics.scaledDensity).toInt())
            onScreenUpdated()
            invalidate()
        }
        AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = {
            TerminalView(it, null).apply {
                client.view = this
                client.onEmulatorReady = { style() }
                setTerminalViewClient(client)
                isFocusable = true
                isFocusableInTouchMode = true
                style()
                attachSession(active)
                postDelayed({ TerminalStore.takeInitialInput(key).forEach(active::write) }, 500)
            }
        }, update = { view ->
            client.onEmulatorReady = { view.style() }
            view.style()
        })
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            // Arrow keys follow the cursor mode the program asked for (nano, less, vim use "ESC O").
            fun arrow(letter: Char) = (if (active.emulator?.isCursorKeysApplicationMode == true) "\u001bO" else "\u001b[") + letter
            TextButton({ client.ctrl = true }) { Text("Ctrl") }
            RepeatKey("Esc") { active.write("\u001b") }
            RepeatKey("Tab") { active.write("\t") }
            RepeatKey("↑") { active.write(arrow('A')) }
            RepeatKey("↓") { active.write(arrow('B')) }
            RepeatKey("←") { active.write(arrow('D')) }
            RepeatKey("→") { active.write(arrow('C')) }
            listOf("|", "/", "-").forEach { symbol -> RepeatKey(symbol) { active.write(symbol) } }
            TextButton({ client.onPasteTextFromClipboard(active) }) { Text(tr("Tempel", "Paste")) }
        }
    }
}

/**
 * An extra-keys button that types once on touch and keeps repeating while it is held,
 * like a hardware keyboard: a short pause first, then a steady repeat.
 */
@Composable
private fun RepeatKey(label: String, onKey: () -> Unit) {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onKey)
    Box(
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val repeat = scope.launch {
                        latest()
                        delay(400)
                        while (isActive) { latest(); delay(50) }
                    }
                    tryAwaitRelease()
                    repeat.cancel()
                })
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
}
