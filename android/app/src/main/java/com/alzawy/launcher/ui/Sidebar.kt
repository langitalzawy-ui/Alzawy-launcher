package com.alzawy.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/**
 * Panel menu. expanded=false: rel ikon sempit (default, selalu ada). expanded=true: panel berlabel yang dipakai
 * sebagai overlay di atas konten, jadi konten tidak bergeser. Lebar dipasang pada isi (bukan pada kolom luar)
 * supaya area aman layar di sisi kiri tidak memakan ruang teks.
 */
@Composable
fun SidebarPanel(current: String, expanded: Boolean, onToggle: () -> Unit, onSelect: (String) -> Unit) {
    Column(
        Modifier.fillMaxHeight().background(Color(if (expanded) 0xF20A0B0D else 0xD90A0B0D))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
    ) {
        Column(Modifier.width(if (expanded) 216.dp else 68.dp).fillMaxHeight()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onToggle).padding(horizontal = if (expanded) 16.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
                ) {
                    Image(painterResource(R.drawable.logo_mark), null, Modifier.size(30.dp).clip(CircleShape))
                    if (expanded) {
                        Text("ALZAWY", Modifier.padding(start = 10.dp).weight(1f), maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Michroma, fontSize = 12.sp, letterSpacing = 3.sp, color = Ink))
                        Icon24(Ic.Left, Muted, 18.dp)
                    } else {
                        Icon24(Ic.Right, Muted, 12.dp)
                    }
                }
                groups.forEach { g ->
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 5.dp).fillMaxWidth().height(1.dp).background(Color(0x1FFFFFFF)))
                    g.forEach { Item(it, it.route == current, expanded) { onSelect(it.route) } }
                }
            }
            UserRow(expanded, current == "accounts") { onSelect("accounts") }
        }
    }
}

@Composable
private fun Item(item: NavItem, selected: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val tint = if (selected) Ink else Muted
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 1.dp).fillMaxWidth().height(34.dp).clip(RoundedCornerShape(9.dp))
                .background(if (selected) Color(0x24FFFFFF) else Color.Transparent).clickable(onClick = onClick)
                .padding(horizontal = if (expanded) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        ) {
            Icon24(item.icon, tint, 20.dp)
            if (expanded) Text(item.label, Modifier.padding(start = 12.dp), maxLines = 1, softWrap = false, fontSize = 15.sp, color = tint)
        }
        if (selected) Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(16.dp).background(Ink, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)))
    }
}

@Composable
private fun UserRow(expanded: Boolean, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) Color(0x24FFFFFF) else Color(0x0DFFFFFF)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Box(Modifier.size(32.dp).background(Color(0x26FFFFFF), CircleShape), contentAlignment = Alignment.Center) { Icon24(Ic.User, Muted, 18.dp) }
        if (expanded) {
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text("Guest", fontSize = 15.sp, color = Ink, maxLines = 1)
                Text("Masuk untuk akun", fontSize = 12.sp, color = Muted, maxLines = 1)
            }
            Icon24(Ic.Right, Muted, 16.dp)
        }
    }
}
