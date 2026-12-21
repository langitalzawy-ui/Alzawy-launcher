package com.alzawy.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
    val go = { r: String -> nav.navigate(r) { launchSingleTop = true; popUpTo("dashboard") } }
    Box(Modifier.fillMaxSize()) {
        GalaxyBackground()
        Row(Modifier.fillMaxSize()) {
            Sidebar(route, go)
            NavHost(
                nav, startDestination = "dashboard",
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
            ) {
                composable("dashboard") { Dashboard(go) }
                composable("runtime") { RuntimeScreen() }
                soon.forEach { (r, t) -> composable(r) { Placeholder(t.first, t.second) } }
            }
        }
    }
}

@Composable
private fun Placeholder(title: String, phase: Int) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    ScreenTitle(title)
    Text("Fitur ini belum dibuat. Dikerjakan di PHASE $phase.", fontSize = 16.sp, color = Muted)
}
