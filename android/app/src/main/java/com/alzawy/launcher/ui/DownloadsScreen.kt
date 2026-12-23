package com.alzawy.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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

/** "done|total|bytes|skipped|failed|fase" -> kalimat singkat untuk UI. */
private fun progressLine(raw: String): String {
    val f = raw.split("|")
    if (f.size < 6) return ""
    val done = f[0].toIntOrNull() ?: 0
    val total = f[1].toIntOrNull() ?: 0
    val kb = (f[2].toLongOrNull() ?: 0L) / 1024
    val skipped = f[3].toIntOrNull() ?: 0
    return when (f[5]) {
        "metadata" -> "Mengambil metadata versi…"
        "files" -> "Berkas $done/$total · $kb KB"
        "assets" -> "Asset $done/$total · $kb KB" + if (skipped > 0) " · $skipped sudah ada" else ""
        "done" -> "Selesai"
        "error" -> "Gagal"
        else -> f[5]
    }
}

@Composable
fun DownloadsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("release") }
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var note by remember { mutableStateOf("Memuat daftar versi…") }
    var installed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }

    suspend fun reloadInstalled() {
        val list = withContext(Dispatchers.IO) { runCatching { NativeBridge.listInstalledVersions().orEmpty() }.getOrDefault("") }
        installed = list.lines().mapNotNull { it.split("|").firstOrNull()?.takeIf { s -> s.isNotBlank() } }.toSet()
    }

    LaunchedEffect(kind) {
        val (r, n) = withContext(Dispatchers.IO) {
            runCatching { loadVersions(ctx.filesDir.resolve("version_manifest.json"), kind) }
                .getOrElse { emptyList<List<String>>() to "ERROR ${it.message}" }
        }
        rows = r
        note = n
        reloadInstalled()
    }

    val install: (String) -> Unit = { id ->
        if (busyId == null) {
            busyId = id
            msg = ""
            progress = "Mengambil metadata versi…"
            scope.launch {
                // Polling kemajuan dari engine Rust selama pemasangan (tidak memblokir UI).
                val poll = launch {
                    while (isActive) {
                        val raw = withContext(Dispatchers.IO) { runCatching { NativeBridge.getInstallProgress() }.getOrNull().orEmpty() }
                        val line = progressLine(raw)
                        if (line.isNotEmpty()) progress = line
                        delay(300)
                    }
                }
                val res = withContext(Dispatchers.IO) {
                    runCatching { NativeBridge.installVersion(id, ctx.filesDir.path) }
                        .getOrElse { "ERROR ${it.message}" } ?: "ERROR hasil null"
                }
                poll.cancel()
                progress = ""
                busyId = null
                msg = res
                reloadInstalled()
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Unduhan")
        Text(
            "Versi Minecraft 1.21 ke atas dari manifest resmi Mojang. Ketuk Pasang untuk mengunduh client, library, dan asset lewat engine Rust (paralel + verifikasi SHA-1).",
            fontSize = 15.sp, color = Muted,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tampilkan:", fontSize = 15.sp, color = Muted)
            Text("Release", Modifier.clickable { kind = "release" }.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 15.sp, color = if (kind == "release") Ink else Muted)
            Text("Semua (termasuk snapshot)", Modifier.clickable { kind = "all" }.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 15.sp, color = if (kind == "all") Ink else Muted)
            Text(note, Modifier.padding(start = 12.dp), fontSize = 13.sp, color = if (note.startsWith("ERROR")) Crimson else Muted)
        }
        if (busyId != null) {
            Text("Memasang $busyId — $progress", fontSize = 14.sp, color = Silver)
        } else if (msg.isNotEmpty()) {
            Text(msg, fontSize = 14.sp, color = if (msg.startsWith("OK")) Silver else Crimson)
        }
        LazyColumn(Modifier.weight(1f).widthIn(max = 680.dp).fillMaxWidth().glass()) {
            items(rows) { r ->
                val id = r[0]
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(id, Modifier.weight(1f), fontSize = 17.sp, color = Ink)
                    Text(if (r.getOrNull(1) == "release") "release" else (r.getOrNull(1) ?: ""), fontSize = 13.sp, color = Muted)
                    Spacer(Modifier.width(12.dp))
                    when {
                        installed.contains(id) -> Text("Terpasang", fontSize = 14.sp, color = Silver)
                        busyId == id -> Text("Memasang…", fontSize = 14.sp, color = Silver)
                        busyId != null -> Text("Pasang", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 14.sp, color = Muted)
                        else -> Text(
                            "Pasang", Modifier.clickable { install(id) }.padding(horizontal = 10.dp, vertical = 6.dp),
                            fontSize = 15.sp, color = Ink,
                        )
                    }
                }
            }
        }
    }
}
