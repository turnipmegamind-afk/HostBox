package id.pondok.server.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.pondok.server.data.*
import id.pondok.server.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(
    val dao: PondokDao,
    val settings: SettingsStore,
    val controller: Controller,
    val paths: RuntimePaths,
    val installer: RootfsInstaller,
    val files: FileManager,
    val scripts: ScriptManager,
) : ViewModel(), org.koin.core.component.KoinComponent {
    val backups: BackupManager by lazy { getKoin().get() }
    val secrets: SecretStore by lazy { getKoin().get() }
    val engines: EngineProvider by lazy { getKoin().get() }

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)
    val app = settings.app.state<AppSettings?>(null)
    val runtime = settings.runtime.state(RuntimeConfig())
    val workers = dao.workers().state(emptyList())
    val services = dao.services().state(emptyList())
    val projects = dao.projects().state(emptyList())
    val packages = dao.packages().state(emptyList())
    val schedules = dao.schedules().state(emptyList())
    val audit = dao.auditTrail().state(emptyList())

    /**
     * Last values of polled screen data (stats, readiness, log tails), kept across tab switches so a
     * screen shows its previous numbers right away instead of blank defaults that then "jump".
     */
    private val polled = java.util.concurrent.ConcurrentHashMap<String, MutableStateFlow<Any?>>()

    @Suppress("UNCHECKED_CAST")
    fun <T> cached(key: String, initial: T): MutableStateFlow<T> =
        polled.getOrPut(key) { MutableStateFlow(initial) } as MutableStateFlow<T>

    /** Short operations. Failures surface in the message bar. */
    fun io(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try { block() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { controller.message.value = e.message ?: e.javaClass.simpleName }
        }
    }
}
