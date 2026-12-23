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
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// route -> (judul, fase tempat fitur dikerjakan)
private val soon = mapOf(
    "instances" to ("Instance" to 5), "mods" to ("Mod & Modpack" to 6),     "performance" to ("Performa" to 7), "servers" to ("Server" to 7), "accounts" to ("Akun" to 7),
)

@Composable
fun AlzawyApp() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: "dashboard"
    // inti Rust dibuka sekali di sini; hasilnya dipakai Dashboard dan pengaturan animasi latar
    var core by remember { mutableStateOf("memuat…") }
    var animated by remember { mutableStateOf<Boolean?>(null) } // null = pengaturan belum terbaca, latar tampil sebagai gambar diam
    LaunchedEffect(Unit) {
        val startedMs = android.os.SystemClock.uptimeMillis()
        val (c, a) = withContext(Dispatchers.IO) {
            val c = runCatching { NativeBridge.init(ctx.filesDir.resolve("alzawy.db").path) ?: "ERROR hasil null" }.getOrElse { "ERROR ${it.message}" }
            val a = if (c.startsWith("OK")) runCatching { NativeBridge.getSetting("bg_animation", "1") != "0" }.getOrDefault(true) else true
            c to a
        }
        com.alzawy.launcher.Perf.logCoreReady(ctx, android.os.SystemClock.uptimeMillis() - startedMs)
        (ctx as? android.app.Activity)?.reportFullyDrawn()
        core = c
        animated = a
    }
    // state menu ada di sini (bukan di panel) supaya bertahan saat pindah halaman dan saat layar diputar
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val progress = animateFloatAsState(if (menuOpen) 1f else 0f, tween(240, easing = FastOutSlowInEasing), label = "drawer")
    var drawerW by remember { mutableIntStateOf(0) }
    val go = { r: String -> menuOpen = false; nav.navigate(r) { launchSingleTop = true; popUpTo("dashboard") } }
    Box(Modifier.fillMaxSize()) {
        GalaxyBackground(animated == true)
        Row(Modifier.fillMaxSize()) {
            SidebarPanel(route, expanded = false, onToggle = { menuOpen = true }, onSelect = go)
            NavHost(
                nav, startDestination = "dashboard",
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                composable("dashboard") { Dashboard(go, core) }
                composable("runtime") { RuntimeScreen() }
                composable("downloads") { DownloadsScreen() }
                composable("settings") {
                    SettingsScreen(animated ?: true) { v ->
                        animated = v
                        scope.launch(Dispatchers.IO) { runCatching { NativeBridge.setSetting("bg_animation", if (v) "1" else "0") } }
                    }
                }
                soon.forEach { (r, t) -> composable(r) { Placeholder(t.first, t.second) } }
            }
        }
        // scrim: alpha dianimasikan di fase gambar; hanya menangkap sentuhan saat menu terbuka
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }.background(Color(0x80000000))
                .then(if (menuOpen) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menuOpen = false } else Modifier),
        )
        // drawer selalu tersusun dan digeser lewat graphicsLayer: tidak ada komposisi ulang saat animasi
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
private fun Placeholder(title: String, phase: Int) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    ScreenTitle(title)
    Text("Fitur ini belum dibuat. Dikerjakan di PHASE $phase.", fontSize = 16.sp, color = Muted)
}
