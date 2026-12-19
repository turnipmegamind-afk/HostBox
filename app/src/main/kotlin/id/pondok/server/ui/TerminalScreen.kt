package id.pondok.server.ui

import id.pondok.server.tr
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
    override fun onEmulatorSet() {}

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
        AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = {
            TerminalView(it, null).apply {
                client.view = this
                setTerminalViewClient(client)
                setTextSize((12 * resources.displayMetrics.scaledDensity).toInt())
                isFocusable = true
                isFocusableInTouchMode = true
                attachSession(active)
                postDelayed({ TerminalStore.takeInitialInput(key).forEach(active::write) }, 500)
            }
        })
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            val keys = listOf("Esc" to "\u001b", "Tab" to "\t", "↑" to "\u001b[A", "↓" to "\u001b[B", "←" to "\u001b[D", "→" to "\u001b[C", "|" to "|", "/" to "/", "-" to "-")
            TextButton({ client.ctrl = true }) { Text("Ctrl") }
            keys.forEach { (label, value) -> TextButton({ active.write(value) }) { Text(label) } }
            TextButton({ client.onPasteTextFromClipboard(active) }) { Text(tr("Tempel", "Paste")) }
        }
    }
}
