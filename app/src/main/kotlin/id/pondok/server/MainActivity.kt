package id.pondok.server

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import id.pondok.server.runtime.Controller
import id.pondok.server.ui.PondokRoot

class MainActivity : ComponentActivity() {
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        // The activity is recreated when the phone switches dark mode, so this stays current.
        UiPrefs.updateSystemDark(this)
        kotlin.concurrent.thread(name = "recover") {
            runCatching { kotlinx.coroutines.runBlocking { org.koin.core.context.GlobalContext.get().get<Controller>().recover() } }
        }
        setContent { PondokRoot() }
    }
}
