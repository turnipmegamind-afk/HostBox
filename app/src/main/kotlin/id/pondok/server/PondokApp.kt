package id.pondok.server

import android.app.Application
import id.pondok.server.data.AppDatabase
import id.pondok.server.data.SecretStore
import id.pondok.server.data.SettingsStore
import id.pondok.server.runtime.*
import id.pondok.server.ui.MainViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

class PondokApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.init(this)
        UiPrefs.init(this)
        recordCrashes()
        startKoin {
            androidContext(this@PondokApp)
            modules(module {
                single { AppDatabase.create(get()) }
                single { get<AppDatabase>().dao() }
                single { SettingsStore(get()) }
                single { SecretStore(get()) }
                single { RuntimePaths(get()) }
                single { EngineProvider(get(), get()) }
                single { ProcessHost(get()) }
                single { RootfsInstaller(get(), get()) }
                single { FileManager(get()) }
                single { BackupManager(get(), get()) }
                single { ScriptManager(get(), get(), get()) }
                single { Controller(get(), get(), get(), get(), get(), get()) }
                viewModel { MainViewModel(get(), get(), get(), get(), get(), get(), get()) }
            })
        }
    }

    /** Keeps the last crash (redacted) where the Log screen can show it. Nothing is sent anywhere. */
    private fun recordCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val file = java.io.File(filesDir, "logs/crash.log").apply { parentFile?.mkdirs() }
                file.writeText(error.stackTraceToString().lines().joinToString("\n") { id.pondok.core.Redactor.clean(it) })
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
