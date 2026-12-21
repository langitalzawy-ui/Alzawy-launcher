package com.alzawy.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alzawy.launcher.R

// (route, label, fase tempat fitur dikerjakan)
private val screens = listOf(
    Triple("dashboard", "Beranda", 1), Triple("instances", "Instance", 5),
    Triple("mods", "Mod", 6), Triple("modpacks", "Modpack", 6),
    Triple("downloads", "Unduhan", 3), Triple("accounts", "Akun", 7),
    Triple("runtime", "Java", 2), Triple("performance", "Performa", 7),
    Triple("servers", "Server", 7), Triple("worlds", "Dunia", 7), Triple("settings", "Pengaturan", 7),
)

@Composable
fun AlzawyApp() {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: screens[0].first
    Box(Modifier.fillMaxSize()) {
        GalaxyBackground()
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(route) { r -> nav.navigate(r) { launchSingleTop = true; popUpTo(screens[0].first) } }
            NavHost(nav, startDestination = screens[0].first, modifier = Modifier.weight(1f).fillMaxWidth()) {
                composable("dashboard") { Dashboard() }
                composable("runtime") { RuntimeScreen() }
                screens.filter { it.first != "dashboard" && it.first != "runtime" }.forEach { (r, label, phase) ->
                    composable(r) { Placeholder(label, phase) }
                }
            }
        }
    }
}

// Menu di atas: di landscape ruang horizontal lega, ruang vertikal sempit.
@Composable
private fun TopBar(current: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).glass(), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.logo_mark), null, Modifier.padding(start = 12.dp).size(32.dp).clip(CircleShape))
        Text("ALZAWY", Modifier.padding(start = 10.dp, end = 8.dp), style = TextStyle(fontFamily = Michroma, fontSize = 13.sp, letterSpacing = 3.sp, color = Ink))
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState())) {
            screens.forEach { (r, label, _) -> Tab(label, r == current) { onSelect(r) } }
        }
    }
}

@Composable
private fun Tab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxHeight().clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, fontSize = 16.sp, color = if (selected) Ink else MaterialTheme.colorScheme.onSurfaceVariant)
        if (selected) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(Silver))
    }
}

@Composable
private fun Placeholder(label: String, phase: Int) = Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    ScreenTitle(label)
    Text("Fitur ini belum dibuat. Dikerjakan di PHASE $phase.", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
