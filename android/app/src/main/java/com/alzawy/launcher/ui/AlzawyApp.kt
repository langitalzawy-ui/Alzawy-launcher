package com.alzawy.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alzawy.launcher.Accounts
import com.alzawy.launcher.Instances
import com.alzawy.launcher.installBundledRuntimes
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Rute yang belum punya layar penuh: tetap ditampilkan sebagai penanda fase, bukan mati.
private val soon = mapOf(
    "mods" to ("Mod & Modpack" to 6),
    "servers" to ("Server" to 7),
)

@Composable
fun AlzawyApp() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: "dashboard"

    var core by remember { mutableStateOf("memuat…") }
    // null = pengaturan belum terbaca; latar tampil sebagai gambar diam dulu.
    var animated by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) {
        val (c, a) = withContext(Dispatchers.IO) {
            val c = runCatching {
                NativeBridge.init(ctx.filesDir.resolve("alzawy.db").path) ?: "ERROR hasil null"
            }.getOrElse { "ERROR ${it.message}" }
            if (c.startsWith("OK")) {
                runCatching {
                    Accounts.refresh(ctx)
                    Instances.refresh(ctx)
                    WallpaperStore.load(ctx)
                    installBundledRuntimes(ctx.applicationContext)
                }
            }
            val a = if (c.startsWith("OK")) {
                runCatching { NativeBridge.getSetting("bg_animation", "1") != "0" }.getOrDefault(true)
            } else true
            c to a
        }
        core = c
        animated = a
    }

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val progress = animateFloatAsState(if (menuOpen) 1f else 0f, tween(240, easing = FastOutSlowInEasing), label = "drawer")
    var drawerW by remember { mutableIntStateOf(0) }
    val go = { r: String ->
        menuOpen = false
        nav.navigate(r) { launchSingleTop = true; popUpTo("dashboard") }
    }

    Box(Modifier.fillMaxSize()) {
        WallpaperBackground(animated == true)
        Row(Modifier.fillMaxSize()) {
            SidebarPanel(route, expanded = false, onToggle = { menuOpen = true }, onSelect = go)
            NavHost(
                nav, startDestination = "dashboard",
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                composable("dashboard") { Dashboard(go, core) }
                composable("play") { LaunchScreen(go) }
                composable("instances") {
                    InstancesScreen(onPlay = {
                        nav.navigate("play") { launchSingleTop = true }
                    })
                }
                composable("downloads") { DownloadsScreen() }
                composable("runtime") { RuntimeScreen() }
                composable("performance") { PerformanceScreen(go) }
                composable("accounts") { AccountsScreen() }
                composable("settings") {
                    SettingsScreen(core, animated ?: true) { v ->
                        animated = v
                        scope.launch(Dispatchers.IO) {
                            runCatching { NativeBridge.setSetting("bg_animation", if (v) "1" else "0") }
                        }
                    }
                }
                soon.forEach { (r, t) -> composable(r) { Placeholder(t.first, t.second) } }
            }
        }

        // Scrim drawer
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }.background(Color(0x80000000))
                .then(
                    if (menuOpen) Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { menuOpen = false } else Modifier,
                ),
        )
        // Drawer (selalu tersusun, digeser lewat graphicsLayer)
        Box(
            Modifier.fillMaxHeight().onSizeChanged { drawerW = it.width }
                .graphicsLayer { translationX = -(1f - progress.value) * (if (drawerW > 0) drawerW else 4000).toFloat() },
        ) {
            SidebarPanel(route, expanded = true, onToggle = { menuOpen = false }, onSelect = go)
        }
        BackHandler(menuOpen) { menuOpen = false }
    }
}

@Composable
private fun Placeholder(title: String, phase: Int) = Column(
    Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    ScreenTitle(title)
    Text("Fitur ini belum dibuat. Dikerjakan di PHASE $phase.", fontSize = 16.sp, color = Muted)
}
