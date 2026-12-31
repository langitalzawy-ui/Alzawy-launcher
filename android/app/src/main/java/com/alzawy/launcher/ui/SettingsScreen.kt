package com.alzawy.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(core: String, animated: Boolean, onAnimated: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val wp = WallpaperStore
    var dim by remember { mutableIntStateOf(wp.dim) }
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "-"
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { wp.setCustomFromUri(ctx, uri) }
            if (ok) wp.chooseSource("custom")
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("Pengaturan")

        // ---------- Wallpaper ----------
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Wallpaper / Latar", fontSize = 18.sp, color = Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("galaxy" to "Galaxy", "anime" to "Anime", "custom" to "Gambar Sendiri").forEach { (key, label) ->
                    val selected = wp.source == key
                    Text(
                        label,
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(if (selected) Color(0xFFE6E9EE) else Color(0x1AFFFFFF))
                            .clickable { wp.chooseSource(key) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 14.sp,
                        color = if (selected) Color(0xFF0B0C0E) else Silver,
                    )
                }
            }

            when (wp.source) {
                "anime" -> {
                    Text("Sumber: banner anime landscape dari AniList (acak).", fontSize = 13.sp, color = Muted)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WallpaperStore.categories.forEach { (label, sort) ->
                            val selected = wp.animeCat == sort
                            Text(
                                label,
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Color(0x33FFFFFF) else Color(0x14FFFFFF))
                                    .clickable { wp.setCat(sort) }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                                fontSize = 13.5.sp, color = if (selected) Ink else Muted,
                            )
                        }
                    }
                    AlzawyButton(
                        if (wp.animeLoading) "Mengambil…" else "Ganti Wallpaper Anime",
                        { scope.launch(Dispatchers.IO) { wp.refreshAnime() } },
                        enabled = !wp.animeLoading,
                        icon = Ic.Pulse,
                    )
                    if (wp.note.isNotBlank()) Text(wp.note, fontSize = 12.5.sp, color = Muted)
                }
                "custom" -> {
                    Text(
                        if (wp.customPath.isNotBlank()) "Gambar aktif tersimpan di perangkat." else "Belum ada gambar dipilih.",
                        fontSize = 13.sp, color = Muted,
                    )
                    AlzawyButton("Pilih Gambar dari Galeri", { imagePicker.launch("image/*") }, icon = Ic.Grid)
                }
                else -> {
                    Text(
                        "Latar video galaxy bawaan (kiriman pemilik proyek, sumber TikTok). " +
                            "Kamu juga bisa memakai wallpaper anime atau gambar sendiri.",
                        fontSize = 13.sp, color = Muted,
                    )
                }
            }

            Text("Tingkat gelap latar: $dim%", fontSize = 14.sp, color = Silver)
            Slider(
                value = dim.toFloat(),
                onValueChange = { dim = it.roundToInt() },
                onValueChangeFinished = { wp.updateDim(dim); wp.saveDim() },
                valueRange = 0f..90f,
            )
        }

        // ---------- Animasi ----------
        Row(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().glass().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Animasi video latar", fontSize = 18.sp, color = Ink)
                Text(
                    "Video galaxy berulang di belakang antarmuka. Matikan untuk menghemat baterai/RAM; " +
                        "latar tetap tampil sebagai gambar diam.",
                    fontSize = 14.sp, color = Muted,
                )
            }
            Switch(
                checked = animated,
                onCheckedChange = onAnimated,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF070809), checkedTrackColor = Silver, checkedBorderColor = Silver,
                    uncheckedThumbColor = Muted, uncheckedTrackColor = Color(0x33FFFFFF), uncheckedBorderColor = Color(0x55FFFFFF),
                ),
            )
        }

        // ---------- Tentang ----------
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tentang Alzawy Launcher", fontSize = 18.sp, color = Ink)
            InfoRow("Versi aplikasi", version)
            InfoRow("Inti Rust", if (core.startsWith("OK")) core.substringBefore(' ') else "bermasalah")
            InfoRow("Arsitektur", "arm64-v8a · landscape")
            Text(
                "Launcher Minecraft Java untuk Android dengan inti Rust. Tidak berafiliasi dengan Mojang/Microsoft. " +
                    "Minecraft adalah merek dagang Mojang Studios.",
                fontSize = 13.sp, color = Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AlzawyButton("GitHub", {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/langitalzawy-ui/Alzawy-launcher"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }, icon = Ic.Server)
                AlzawyButton("Lisensi GPL-3.0", {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/langitalzawy-ui/Alzawy-launcher/blob/main/LICENSE"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                })
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) = Row(Modifier.fillMaxWidth()) {
    Text(label, Modifier.weight(1f), fontSize = 14.sp, color = Muted)
    Text(value, fontSize = 14.sp, color = Ink)
}
