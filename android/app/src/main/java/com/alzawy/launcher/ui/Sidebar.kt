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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.R

private data class NavItem(val route: String, val label: String, val icon: Ic)

// Pengelompokan menu: utama, engine/server, sistem.
private val groups = listOf(
    listOf(
        NavItem("dashboard", "Beranda", Ic.Home),
        NavItem("play", "Mainkan", Ic.Play),
        NavItem("downloads", "Unduhan", Ic.Download),
        NavItem("instances", "Instance", Ic.Box),
        NavItem("mods", "Mod & Modpack", Ic.Grid),
    ),
    listOf(
        NavItem("runtime", "Java Runtime", Ic.Java),
        NavItem("performance", "Performa", Ic.Gauge),
        NavItem("servers", "Server", Ic.Server),
    ),
    listOf(NavItem("settings", "Pengaturan", Ic.Sliders)),
)

/**
 * Rail navigasi landscape. expanded=false = rail ikon sempit; expanded=true = panel laci berlabel.
 * Versi ini sengaja dibuat statis dan ringan: tidak ada gesture lensa/animasi komposisi saat jari bergerak.
 */
@Composable
fun SidebarPanel(current: String, expanded: Boolean, onToggle: () -> Unit, onSelect: (String) -> Unit) {
    val width = if (expanded) 248.dp else 76.dp
    Column(
        Modifier
            .width(width)
            .fillMaxHeight()
            .background(if (expanded) Color(0xF2090B14) else Color(0xCC090B14))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
    ) {
        LogoRow(expanded, onToggle)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            groups.forEachIndexed { index, group ->
                if (index > 0) {
                    Box(
                        Modifier
                            .padding(vertical = 7.dp, horizontal = 12.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color(0x1FFFFFFF)),
                    )
                }
                group.forEach { item ->
                    ItemRow(
                        item = item,
                        selected = item.route == current,
                        expanded = expanded,
                        onClick = { onSelect(item.route) },
                    )
                }
            }
        }
        UserRow(expanded, current == "accounts") { onSelect("accounts") }
    }
}

@Composable
private fun LogoRow(expanded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = if (expanded) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.logo_mark),
            "Alzawy Launcher",
            Modifier.size(34.dp).clip(CircleShape),
        )
        if (expanded) {
            Text(
                "ALZAWY",
                Modifier.padding(start = 11.dp).weight(1f),
                maxLines = 1,
                softWrap = false,
                style = TextStyle(fontFamily = Michroma, fontSize = 13.sp, letterSpacing = 3.sp, color = Ink),
            )
            Icon24(Ic.Close, Muted, 18.dp)
        }
    }
}

@Composable
private fun ItemRow(item: NavItem, selected: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.background(
                        Brush.horizontalGradient(listOf(Color(0x337668F6), Color(0x26D65BA8))),
                        shape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (expanded) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (selected && !expanded) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0x1FFFFFFF)),
                )
            }
            Icon24(item.icon, if (selected) Color.White else Muted, 21.dp)
        }
        if (expanded) {
            Text(
                item.label,
                Modifier.padding(start = 12.dp),
                maxLines = 1,
                softWrap = false,
                fontSize = 14.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Ink else Muted,
            )
        }
    }
}

@Composable
private fun UserRow(expanded: Boolean, selected: Boolean, onClick: () -> Unit) {
    val account = com.alzawy.launcher.Accounts.active()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(10.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (selected) Color(0x26FFFFFF) else Color(0x0DFFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(DuskViolet, Sakura))),
            contentAlignment = Alignment.Center,
        ) {
            if (account != null) {
                Text(account.name.take(1).uppercase(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            } else {
                Icon24(Ic.User, Color.White, 18.dp)
            }
        }
        if (expanded) {
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(account?.name ?: "Pemain Lokal", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1)
                Text(
                    account?.let { "${it.displayKind} · ketuk untuk kelola" } ?: "Buat / pilih akun",
                    fontSize = 11.5.sp, color = Muted, maxLines = 1,
                )
            }
            Icon24(Ic.Right, Muted, 16.dp)
        }
    }
}
