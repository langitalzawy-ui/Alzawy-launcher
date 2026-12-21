package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// (route, label, fase tempat fitur dikerjakan)
private val screens = listOf(
    Triple("dashboard", "Dashboard", 1), Triple("instances", "Instances", 5),
    Triple("mods", "Mod Library", 6), Triple("modpacks", "Modpacks", 6),
    Triple("downloads", "Downloads", 3), Triple("accounts", "Accounts", 7),
    Triple("performance", "Performance", 7), Triple("servers", "Servers", 7),
    Triple("worlds", "Worlds", 7), Triple("settings", "Settings", 7),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlzawyApp() {
    val nav = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: screens[0].first
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                screens.forEach { (r, label, _) ->
                    NavigationDrawerItem(
                        label = { Text(label) },
                        selected = route == r,
                        onClick = {
                            nav.navigate(r) { launchSingleTop = true; popUpTo(screens[0].first) }
                            scope.launch { drawer.close() }
                        },
                    )
                }
            }
        },
    ) {
        Scaffold(topBar = {
            TopAppBar(
                title = { Text(screens.first { it.first == route }.second) },
                navigationIcon = {
                    IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Menu") }
                },
            )
        }) { pad ->
            NavHost(nav, startDestination = screens[0].first, modifier = Modifier.padding(pad)) {
                screens.forEach { (r, _, phase) ->
                    composable(r) { if (r == "dashboard") Dashboard() else Placeholder(phase) }
                }
            }
        }
    }
}

@Composable
private fun Placeholder(phase: Int) = Box(Modifier.fillMaxSize().padding(24.dp)) {
    Text("Belum diimplementasi (dikerjakan di PHASE $phase).", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Dashboard() {
    val dbPath = LocalContext.current.filesDir.resolve("alzawy.db").path
    var status by remember { mutableStateOf("memuat…") }
    LaunchedEffect(Unit) {
        // runCatching juga menangkap UnsatisfiedLinkError kalau .so gagal dimuat
        status = withContext(Dispatchers.IO) {
            runCatching { NativeBridge.init(dbPath) ?: "ERROR hasil null" }.getOrElse { "ERROR ${it.message}" }
        }
    }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF070809), Color(0xFF101215)))).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("ALZAWY LAUNCHER", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Rust core: $status",
            color = if (status.startsWith("ERROR")) Color(0xFFE5484D) else MaterialTheme.colorScheme.onSurface,
        )
        Text("Fondasi PHASE 1. Fitur lain belum ada.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
