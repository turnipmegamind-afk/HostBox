package id.pondok.server

import android.content.Intent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import id.pondok.server.data.*
import id.pondok.server.runtime.Controller
import id.pondok.server.runtime.LinuxRuntimeService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.GlobalContext

class AppTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private inline fun <reified T : Any> get(): T = GlobalContext.get().get()

    @Before fun skipOnboarding() = runBlocking { get<SettingsStore>().setApp(AppSettings(onboarded = true)) }

    private fun waitUntil(condition: () -> Boolean) = compose.waitUntil(20_000, condition)

    @Test fun serviceStartsAndStops() {
        compose.runOnUiThread { get<Controller>().wakeService() }
        waitUntil { LinuxRuntimeService.running }
        context.stopService(Intent(context, LinuxRuntimeService::class.java))
        waitUntil { !LinuxRuntimeService.running }
    }

    /** Covers the desired-state transitions; running a real process needs an installed rootfs. */
    @Test fun workerStartStop() = runBlocking {
        val dao = get<PondokDao>()
        val id = dao.save(Worker(name = "uji", directory = "/root", command = "true"))
        get<Controller>().setWorker(id, true)
        assertTrue(dao.worker(id)!!.desired)
        get<Controller>().setWorker(id, false)
        assertFalse(dao.worker(id)!!.desired)
        dao.deleteWorker(id)
    }

    @Test fun settingsPersist() = runBlocking {
        val store = get<SettingsStore>()
        store.setRuntime(RuntimeConfig(lanAccess = true))
        assertTrue(store.runtime.first().lanAccess)
        store.setRuntime(RuntimeConfig())
    }

    @Test fun navigatesMainScreens() {
        for (title in listOf("Website", "Lainnya", "Beranda")) {
            compose.onAllNodesWithText(title).onLast().performClick()
            compose.waitForIdle()
        }
    }
}
