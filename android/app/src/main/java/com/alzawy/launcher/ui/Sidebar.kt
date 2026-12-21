package com.alzawy.launcher.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.R

private class NavItem(val route: String, val label: String, val icon: Ic)

// Dikelompokkan seperti referensi: utama, sistem, pengaturan. Akun ada di baris pengguna paling bawah.
private val groups = listOf(
    listOf(NavItem("dashboard", "Beranda", Ic.Home), NavItem("instances", "Instance", Ic.Box), NavItem("mods", "Mod & Modpack", Ic.Grid), NavItem("downloads", "Unduhan", Ic.Download)),
    listOf(NavItem("runtime", "Java", Ic.Java), NavItem("performance", "Performa", Ic.Gauge), NavItem("servers", "Server", Ic.Server)),
    listOf(NavItem("settings", "Pengaturan", Ic.Sliders)),
)

/** Sidebar rata ke tepi layar, bisa diciutkan jadi rel ikon. */
@Composable
fun Sidebar(current: String, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val width by animateDpAsState(if (expanded) 188.dp else 64.dp, label = "sidebar")
    Column(
        Modifier.width(width).fillMaxHeight().background(Color(0xD90A0B0D))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().height(48.dp).clickable { expanded = !expanded }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
            ) {
                Image(painterResource(R.drawable.logo_mark), null, Modifier.size(32.dp).clip(CircleShape))
                if (expanded) {
                    Text("ALZAWY", Modifier.padding(start = 10.dp).weight(1f), style = TextStyle(fontFamily = Michroma, fontSize = 12.sp, letterSpacing = 3.sp, color = Ink))
                    Icon24(Ic.Left, Muted, 18.dp)
                }
            }
            if (!expanded) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Icon24(Ic.Right, Muted, 16.dp) }
            groups.forEachIndexed { i, g ->
                Box(Modifier.padding(horizontal = 18.dp, vertical = 7.dp).fillMaxWidth().height(1.dp).background(Color(0x1FFFFFFF)))
                g.forEach { Item(it, it.route == current, expanded) { onSelect(it.route) } }
            }
        }
        UserRow(expanded, current == "accounts") { onSelect("accounts") }
    }
}

@Composable
private fun Item(item: NavItem, selected: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val tint = if (selected) Ink else Muted
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 1.dp).fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp))
                .background(if (selected) Color(0x24FFFFFF) else Color.Transparent).clickable(onClick = onClick)
                .padding(horizontal = if (expanded) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        ) {
            Icon24(item.icon, tint)
            if (expanded) Text(item.label, Modifier.padding(start = 12.dp), maxLines = 1, fontSize = 15.sp, color = tint)
        }
        if (selected) Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(18.dp).background(Ink, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)))
    }
}

@Composable
private fun UserRow(expanded: Boolean, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) Color(0x24FFFFFF) else Color(0x0DFFFFFF)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Box(Modifier.size(34.dp).background(Color(0x26FFFFFF), CircleShape), contentAlignment = Alignment.Center) { Icon24(Ic.User, Muted, 20.dp) }
        if (expanded) {
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text("Guest", fontSize = 15.sp, color = Ink, maxLines = 1)
                Text("Masuk untuk akun", fontSize = 12.sp, color = Muted, maxLines = 1)
            }
            Icon24(Ic.Right, Muted, 16.dp)
        }
    }
}
