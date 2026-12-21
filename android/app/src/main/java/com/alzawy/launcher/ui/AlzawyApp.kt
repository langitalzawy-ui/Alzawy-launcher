package com.alzawy.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

// route -> (judul, fase tempat fitur dikerjakan)
private val soon = mapOf(
    "instances" to ("Instance" to 5), "mods" to ("Mod & Modpack" to 6), "downloads" to ("Unduhan" to 3),
    "performance" to ("Performa" to 7), "servers" to ("Server" to 7), "settings" to ("Pengaturan" to 7), "accounts" to ("Akun" to 7),
)

@Composable
fun AlzawyApp() {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: "dashboard"
    // state menu ada di sini (bukan di panel) supaya bertahan saat pindah halaman dan saat layar diputar
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val go = { r: String -> menuOpen = false; nav.navigate(r) { launchSingleTop = true; popUpTo("dashboard") } }
    Box(Modifier.fillMaxSize()) {
        GalaxyBackground()
        Row(Modifier.fillMaxSize()) {
            SidebarPanel(route, expanded = false, onToggle = { menuOpen = true }, onSelect = go)
            NavHost(
                nav, startDestination = "dashboard",
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                composable("dashboard") { Dashboard(go) }
                composable("runtime") { RuntimeScreen() }
                soon.forEach { (r, t) -> composable(r) { Placeholder(t.first, t.second) } }
            }
        }
        if (menuOpen) {
            Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menuOpen = false })
        }
        AnimatedVisibility(menuOpen, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut()) {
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
