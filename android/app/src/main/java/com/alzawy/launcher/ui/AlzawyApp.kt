package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

// (route, label, fase tempat fitur dikerjakan)
private val screens = listOf(
    Triple("dashboard", "Dashboard", 1), Triple("instances", "Instances", 5),
    Triple("mods", "Mod Library", 6), Triple("modpacks", "Modpacks", 6),
    Triple("downloads", "Downloads", 3), Triple("accounts", "Accounts", 7),
    Triple("runtime", "Java Runtime", 2), Triple("performance", "Performance", 7),
    Triple("servers", "Servers", 7), Triple("worlds", "Worlds", 7), Triple("settings", "Settings", 7),
)

@Composable
fun AlzawyApp() {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: screens[0].first
    Box(Modifier.fillMaxSize()) {
        BlackHoleBackground()
        Row(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Sidebar(route) { r -> nav.navigate(r) { launchSingleTop = true; popUpTo(screens[0].first) } }
            NavHost(nav, startDestination = screens[0].first, modifier = Modifier.weight(1f).fillMaxHeight()) {
                composable("dashboard") { Dashboard() }
                composable("runtime") { RuntimeScreen() }
                screens.filter { it.first != "dashboard" && it.first != "runtime" }.forEach { (r, label, phase) ->
                    composable(r) { Placeholder(label, phase) }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(current: String, onSelect: (String) -> Unit) {
    Column(Modifier.width(184.dp).fillMaxHeight().glass().verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
        Text("Alzawy", Modifier.padding(horizontal = 18.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Light, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        screens.forEach { (r, label, _) ->
            val selected = r == current
            Row(
                Modifier.fillMaxWidth().height(44.dp)
                    .background(if (selected) Color(0x33C8CDD3) else Color.Transparent)
                    .clickable { onSelect(r) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight(0.55f).background(if (selected) Silver else Color.Transparent))
                Text(
                    label, Modifier.padding(start = 15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Placeholder(label: String, phase: Int) = Column(Modifier.fillMaxSize().padding(8.dp)) {
    Text(label, fontSize = 28.sp, fontWeight = FontWeight.Light)
    Spacer(Modifier.height(12.dp))
    Text("Fitur ini belum dibuat. Dikerjakan di PHASE $phase.", color = MaterialTheme.colorScheme.onSurfaceVariant)
}
