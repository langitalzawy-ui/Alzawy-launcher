package com.alzawy.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.Installer
import com.alzawy.launcher.JvmProbeService
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
private const val SINCE = "2024-06-13" // rilis Minecraft 1.21; target proyek: 1.21 sampai versi terbaru

/** Unduh manifest resmi (cache ke file; kalau offline pakai cache), lalu minta Rust menyaring daftar versinya. */
private fun loadVersions(cache: java.io.File, kind: String): Pair<List<List<String>>, String> {
    var note = "Diperbarui dari server Mojang."
    val json = try {
        val c = URL(MANIFEST_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        val text = c.inputStream.use { it.readBytes().decodeToString() }
        cache.writeText(text)
        text
    } catch (e: Exception) {
        if (!cache.exists()) return emptyList<List<String>>() to "ERROR tidak bisa mengunduh daftar versi: ${e.message}"
        note = "Tidak ada koneksi, memakai daftar tersimpan."
        cache.readText()
    }
    val out = NativeBridge.listVersions(json, SINCE, kind).orEmpty()
    if (out.startsWith("ERROR")) return emptyList<List<String>>() to out
    return out.lines().filter { it.isNotBlank() }.map { it.split("|") } to note
}

@Composable
fun DownloadsScreen() {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf("release") }
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var check by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("Memuat daftar versi…") }
    LaunchedEffect(kind) {
        val (r, n) = withContext(Dispatchers.IO) { runCatching { loadVersions(ctx.filesDir.resolve("version_manifest.json"), kind) }.getOrElse { emptyList<List<String>>() to "ERROR ${it.message}" } }
        rows = r
        note = n
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Unduhan")
        Text("Versi Minecraft 1.21 ke atas dari manifest resmi Mojang. Ukurannya ratusan MB: pakai Wi-Fi dan biarkan aplikasi terbuka. Versi terpasang belum bisa dimainkan (PHASE 4).", fontSize = 15.sp, color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tampilkan:", fontSize = 15.sp, color = Muted)
            Text("Release", Modifier.clickable { kind = "release" }.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 15.sp, color = if (kind == "release") Ink else Muted)
            Text("Semua (termasuk snapshot)", Modifier.clickable { kind = "all" }.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 15.sp, color = if (kind == "all") Ink else Muted)
            Text(note, Modifier.padding(start = 12.dp), fontSize = 13.sp, color = if (note.startsWith("ERROR")) Crimson else Muted)
        }
        if (Installer.status.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Installer.status, fontSize = 15.sp, color = if (Installer.status.startsWith("ERROR")) Crimson else Silver)
            if (Installer.busyId != null) Text("Batalkan", Modifier.clickable { Installer.cancel() }.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 15.sp, color = Ink)
        }
        if (check.isNotEmpty()) Text(check, fontSize = 14.sp, color = if (check.startsWith("ERROR")) Crimson else Silver)
        LazyColumn(Modifier.weight(1f).widthIn(max = 620.dp).fillMaxWidth().glass()) {
            items(rows) { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r[0], Modifier.weight(1f), fontSize = 17.sp, color = Ink)
                    Text(r.getOrNull(1) ?: "", fontSize = 13.sp, color = Muted)
                    val root = ctx.filesDir.resolve("minecraft")
                    val busy = Installer.busyId
                    val installed = Installer.isInstalled(root, r[0])
                    if (installed && busy != r[0]) Text(
                        "Cek game",
                        Modifier.clickable(enabled = !check.startsWith("Memeriksa")) {
                            scope.launch {
                                check = "Memeriksa ${r[0]}…"
                                check = withContext(Dispatchers.IO) { JvmProbeService.run(ctx) { putExtra("version", r[0]) } }
                            }
                        }.padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                        fontSize = 15.sp, color = Ink,
                    )
                    val label = if (busy == r[0]) "Mengunduh…" else if (installed) "Terpasang" else "Pasang"
                    Text(
                        label,
                        Modifier.clickable(enabled = busy == null && label == "Pasang" && r.size >= 4) { Installer.start(root, r[0], r[3]) }.padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                        fontSize = 15.sp, color = if (busy == null && label == "Pasang") Ink else Muted,
                    )
                }
            }
        }
    }
}
