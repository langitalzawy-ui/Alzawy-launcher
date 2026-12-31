package com.alzawy.launcher.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.Perf
import com.alzawy.launcher.nativebridge.NativeBridge
import java.io.File
import kotlin.math.roundToInt

@Composable
fun PerformanceScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var memory by remember { mutableIntStateOf(NativeBridge.getSetting("mem_mb", "2048")?.toIntOrNull() ?: 2048) }
    var threads by remember { mutableIntStateOf(NativeBridge.getSetting("dl_threads", "4")?.toIntOrNull() ?: 4) }
    var perf by remember { mutableStateOf(Perf.summary(ctx)) }
    var ramText by remember { mutableStateOf("") }
    var cleaned by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        ramText = "RAM perangkat ${(mi.totalMem / 1_048_576L)} MB · tersedia ${(mi.availMem / 1_048_576L)} MB"
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Performa")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // ---------- Pengaturan ----------
            Column(Modifier.weight(1f).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Memori JVM", fontSize = 18.sp, color = Ink)
                Text(
                    "Alokasi heap untuk Minecraft. 2048 MB cukup untuk vanilla; naikkan ke 3072-4096 MB " +
                        "untuk mod ringan. Jangan melebihi RAM yang tersedia.",
                    fontSize = 13.5.sp, color = Muted,
                )
                Text("$memory MB", fontSize = 15.sp, color = Silver)
                Slider(
                    value = memory.toFloat(),
                    onValueChange = { memory = (it / 256f).roundToInt() * 256 },
                    onValueChangeFinished = { NativeBridge.setSetting("mem_mb", memory.toString()) },
                    valueRange = 512f..8192f,
                )

                Text("Koneksi unduhan", fontSize = 18.sp, color = Ink)
                Text("Jumlah berkas diunduh paralel. Nilai kecil lebih stabil di jaringan lemah.", fontSize = 13.5.sp, color = Muted)
                Text("$threads jalur", fontSize = 15.sp, color = Silver)
                Slider(
                    value = threads.toFloat(),
                    onValueChange = { threads = it.roundToInt().coerceIn(2, 12) },
                    onValueChangeFinished = { NativeBridge.setSetting("dl_threads", threads.toString()) },
                    valueRange = 2f..12f,
                    steps = 9,
                )
            }

            // ---------- Statistik & perawatan ----------
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Perangkat", fontSize = 18.sp, color = Ink)
                    Text(ramText, fontSize = 14.sp, color = Silver)
                    Text(perf, fontSize = 13.5.sp, color = Muted)
                    AlzawyButton("Muat ulang statistik", { perf = Perf.summary(ctx) }, modifier = Modifier.fillMaxWidth())
                }
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Bersihkan berkas sementara", fontSize = 18.sp, color = Ink)
                    Text(
                        "Menghapus berkas .part yang tertinggal dari unduhan terputus. Berkas game yang " +
                            "sudah terpasang tidak disentuh.",
                        fontSize = 13.5.sp, color = Muted,
                    )
                    AlzawyButton(
                        "Bersihkan .part",
                        {
                            var n = 0
                            File(ctx.filesDir, "minecraft").walkTopDown().filter { it.name.endsWith(".part") }.forEach {
                                if (it.delete()) n++
                            }
                            cleaned = if (n > 0) "Dihapus $n berkas sementara." else "Tidak ada berkas sementara."
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (cleaned.isNotBlank()) Text(cleaned, fontSize = 13.sp, color = Silver)
                }
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Engine game", fontSize = 18.sp, color = Ink)
                    Text(
                        "Inti Rust menangani manifest, unduhan, verifikasi, runtime Java, akun, instance, " +
                            "dan argumen peluncuran. Lapisan grafis Android (LWJGL/EGL + kontrol sentuh) " +
                            "adalah komponen engine berikutnya.",
                        fontSize = 13.5.sp, color = Muted,
                    )
                    AlzawyButton("Kelola Java Runtime", { onOpen("runtime") }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
