package id.pondok.server.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import id.pondok.server.BuildConfig
import id.pondok.server.tr
import org.koin.androidx.compose.koinViewModel

enum class Route(private val idTitle: String, private val enTitle: String, private val idHint: String = "", private val enHint: String = "") {
    DASHBOARD("Beranda", "Home"), BOT_WA("WhatsApp", "WhatsApp"), BOT_TG("Telegram", "Telegram"), WEB("Website", "Website"), MORE("Lainnya", "More"),
    SETUP("Sistem Linux", "Linux system", "Pasang atau pasang ulang Debian", "Install or reinstall Debian"),
    PACKAGES("Paket aplikasi", "Packages", "Node.js, database, Python, dan lainnya", "Node.js, databases, Python, and more"),
    SERVICES("Layanan", "Services", "nginx, database, dan SSH", "nginx, databases, and SSH"),
    TERMINAL("Terminal", "Terminal", "Jalankan perintah Linux secara langsung", "Run Linux commands directly"),
    FILES("Berkas", "Files", "Lihat, ubah, unggah, dan unduh berkas", "View, edit, upload, and download files"),
    PROJECTS("Proyek web", "Web projects", "Kelola beberapa situs dengan port berbeda", "Host several sites on different ports"),
    DATABASE("Database", "Database", "MariaDB dan PostgreSQL", "MariaDB and PostgreSQL"),
    WORKERS("Program latar", "Background programs", "Jalankan perintah terus-menerus dan atur jadwal", "Keep commands running and set schedules"),
    SCRIPTS("Impor script", "Import scripts", "Pasang bot buatan sendiri dari ZIP", "Install your own bot from a ZIP"),
    BOT_TOOLS("Alat bot", "Bot tools", "Diagnosis masalah dan ganti gambar menu", "Diagnose problems and change the menu image"),
    LOGS("Catatan teknis", "Technical logs", "Telusuri penyebab error", "Track down the cause of errors"),
    TUNNEL("Tautan publik", "Public link", "Akses website dari internet", "Open your website from the internet"),
    BACKUP("Cadangan", "Backup", "Simpan dan pulihkan data", "Save and restore your data"),
    SETTINGS("Pengaturan", "Settings", "Bahasa, tema, terminal, jaringan, dan mode root", "Language, theme, terminal, network, and root mode"),
    GUIDE("Panduan", "Guide", "Penjelasan seluruh fitur dan paket", "How every feature and package works"),
    ABOUT("Tentang dan kredit", "About and credits", "Pengembang, lisensi, dan pustaka yang digunakan", "Developer, licenses, and libraries used");

    val title: String get() = tr(idTitle, enTitle)
    val hint: String get() = tr(idHint, enHint)
}

private val tabs: List<Pair<Route, ImageVector>> = listOf(
    Route.DASHBOARD to Icons.Filled.Home,
    Route.BOT_WA to Icons.Filled.Email,
    Route.WEB to Icons.Filled.Place,
    Route.MORE to Icons.Filled.Menu,
)

private val tabNames = tabs.map { it.first.name }.toSet() + Route.BOT_TG.name
private fun NavBackStackEntry.isTab() = destination.route in tabNames

// Short, overlapping motion: the new screen starts appearing on the very first frame, so a tap
// feels instant on 60/90/120 Hz screens. Nothing waits for the old screen to finish fading.
private const val TAB_FADE = 160
private const val SLIDE = 240

/** Tab to tab: plain crossfade. No delay and no zoom, which made switching feel slow. */
private val tabEnter: EnterTransition = fadeIn(tween(TAB_FADE, easing = LinearOutSlowInEasing))
private val tabExit: ExitTransition = fadeOut(tween(TAB_FADE / 2, easing = FastOutSlowInEasing))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition =
    if (initialState.isTab() && targetState.isTab()) tabEnter
    else slideInHorizontally(tween(SLIDE, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(SLIDE / 2))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition =
    if (initialState.isTab() && targetState.isTab()) tabExit
    else slideOutHorizontally(tween(SLIDE, easing = FastOutSlowInEasing)) { -it / 12 } + fadeOut(tween(SLIDE / 2))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition =
    if (initialState.isTab() && targetState.isTab()) tabEnter
    else slideInHorizontally(tween(SLIDE, easing = FastOutSlowInEasing)) { -it / 12 } + fadeIn(tween(SLIDE / 2))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition =
    if (initialState.isTab() && targetState.isTab()) tabExit
    else slideOutHorizontally(tween(SLIDE, easing = FastOutSlowInEasing)) { it / 6 } + fadeOut(tween(SLIDE / 2))

/**
 * Switches tab without rebuilding the screen: the old tab's state (scroll, typed text) is saved
 * and restored, and tapping the tab you are already on does nothing.
 */
private fun NavHostController.selectTab(tab: Route, current: Route) {
    val alreadyThere = current == tab || (tab == Route.BOT_WA && current == Route.BOT_TG)
    if (alreadyThere) return
    // On a detail page opened from this tab (e.g. Settings from Beranda): just go back to the tab.
    val inStack = runCatching { getBackStackEntry(tab.name) }.isSuccess
    if (inStack) { popBackStack(tab.name, inclusive = false); return }
    navigate(tab.name) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Detail screens carry their own top bar, so the bar slides in with the page instead of popping in and shifting content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Detail(route: Route, nav: NavHostController, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopAppBar(
        title = { Text(route.title, fontWeight = FontWeight.Black) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Hb.Paper, titleContentColor = Hb.Ink, navigationIconContentColor = Hb.Ink),
        navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Kembali", "Back")) } },
        windowInsets = WindowInsets(0),
    )
    HorizontalDivider(thickness = 2.dp, color = Hb.Edge)
    Box(Modifier.weight(1f)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PondokRoot(vm: MainViewModel = koinViewModel()) {
    PondokTheme {
        val settings by vm.app.collectAsStateWithLifecycle()
        val current = settings
        if (current == null) {
            // Same colour as the window background, so there is no flash while settings load.
            Surface(Modifier.fillMaxSize(), color = Hb.Paper) {}
            return@PondokTheme
        }
        if (!current.onboarded) {
            Surface(Modifier.fillMaxSize(), color = Hb.Paper) { Box(Modifier.safeDrawingPadding()) { OnboardingScreen(vm) } }
            return@PondokTheme
        }

        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val route = Route.values().firstOrNull { it.name == entry?.destination?.route } ?: Route.DASHBOARD
        val message by vm.controller.message.collectAsStateWithLifecycle()
        val busy by vm.controller.busy.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(message, busy) {
            // Progress lines are shown by BusyPanel; only results and errors pop up.
            if (message.isNotEmpty() && busy == null) snackbar.showSnackbar(message.take(160))
        }
        val open: (Route) -> Unit = { nav.navigate(it.name) { launchSingleTop = true } }

        Scaffold(
            containerColor = Hb.Paper,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    HorizontalDivider(thickness = 2.dp, color = Hb.Edge)
                    NavigationBar(containerColor = Hb.Card, tonalElevation = 0.dp) {
                        tabs.forEach { (tab, icon) ->
                            val label = if (tab == Route.BOT_WA) "Bot" else tab.title
                            NavigationBarItem(
                                selected = route == tab || (tab == Route.BOT_WA && route == Route.BOT_TG),
                                onClick = { nav.selectTab(tab, route) },
                                icon = { Icon(icon, null) }, label = { Text(label, fontWeight = FontWeight.Bold) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Hb.Lime, selectedIconColor = Hb.OnLime,
                                    selectedTextColor = Hb.Ink, unselectedIconColor = Hb.Muted, unselectedTextColor = Hb.Muted,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                nav, Route.DASHBOARD.name, Modifier.padding(padding).consumeWindowInsets(padding),
                enterTransition = { enter() }, exitTransition = { exit() },
                popEnterTransition = { popEnter() }, popExitTransition = { popExit() },
            ) {
                composable(Route.DASHBOARD.name) { HomeScreen(vm, open) }
                composable(Route.BOT_WA.name) { BotScreen(vm, "whatsapp", open) }
                composable(Route.BOT_TG.name) { BotScreen(vm, "telegram", open) }
                composable(Route.WEB.name) { WebScreen(vm, open) }
                composable(Route.MORE.name) { MoreScreen(BuildConfig.TUNNEL, open) }
                fun detail(route: Route, content: @Composable () -> Unit) =
                    composable(route.name) { Detail(route, nav, content) }
                detail(Route.SETUP) { SetupScreen(vm) }
                detail(Route.PACKAGES) { PackagesScreen(vm) }
                detail(Route.SERVICES) { ServicesScreen(vm) }
                detail(Route.TERMINAL) { TerminalScreen(vm, "main", null) }
                detail(Route.FILES) { FilesScreen(vm) }
                detail(Route.PROJECTS) { ProjectsScreen(vm) }
                detail(Route.DATABASE) { DatabaseScreen(vm) }
                detail(Route.WORKERS) { WorkersScreen(vm) }
                detail(Route.SCRIPTS) { ScriptsScreen(vm) }
                detail(Route.BOT_TOOLS) { BotToolsScreen(vm) }
                detail(Route.LOGS) { LogsScreen(vm) }
                detail(Route.TUNNEL) { TunnelScreen(vm) }
                detail(Route.BACKUP) { BackupScreen(vm) }
                detail(Route.SETTINGS) { SettingsScreen(vm) }
                detail(Route.GUIDE) { GuideScreen() }
                detail(Route.ABOUT) { AboutScreen() }
            }
        }
    }
}
