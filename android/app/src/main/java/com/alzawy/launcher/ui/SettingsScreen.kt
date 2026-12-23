package com.alzawy.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.Perf

@Composable
fun SettingsScreen(animated: Boolean, onAnimated: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Pengaturan")
        Row(Modifier.widthIn(max = 600.dp).glass().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Animasi latar", fontSize = 18.sp, color = Ink)
                Text(
                    "Video black hole di belakang antarmuka. Matikan untuk menghemat baterai dan RAM di perangkat yang kurang kuat; latar tetap tampil sebagai gambar diam.",
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = animated, onCheckedChange = onAnimated,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF070809), checkedTrackColor = Silver, checkedBorderColor = Silver,
                    uncheckedThumbColor = Muted, uncheckedTrackColor = Color(0x33FFFFFF), uncheckedBorderColor = Color(0x55FFFFFF),
                ),
            )
        }
        Column(Modifier.widthIn(max = 600.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Performa terukur di HP ini", fontSize = 18.sp, color = Ink)
            Text(Perf.summary(ctx), fontSize = 14.sp, color = Silver)
            Text(
                "Diukur sejak proses dibuat sampai frame pertama tampil (startup) dan RAM proses (PSS). Nilai diperbarui setiap aplikasi dibuka; logcat tag AlzawyPerf.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
