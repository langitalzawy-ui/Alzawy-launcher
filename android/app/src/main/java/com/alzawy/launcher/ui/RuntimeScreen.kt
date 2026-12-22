package com.alzawy.launcher.ui

import android.content.Context
import android.content.Intent
import com.alzawy.launcher.JvmProbeService
import java.io.File
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun runtimesDir(ctx: Context) = ctx.filesDir.resolve("runtimes").path

private fun importRuntime(ctx: Context, uri: Uri): String {
    val tmp = ctx.cacheDir.resolve("runtime-import.bin")
    return try {
        ctx.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: return "ERROR file tidak bisa dibuka"
        // checksum kosong: arsip lokal tidak punya checksum resmi; lisensi diisi manual nanti
        NativeBridge.importRuntime(tmp.path, runtimesDir(ctx), "", "belum diisi") ?: "ERROR hasil null"
    } catch (e: Exception) {
        "ERROR ${e.message}"
    } finally {
        tmp.delete()
    }
}

@Composable
private fun TextAction(label: String, color: Color, onClick: () -> Unit) =
    Text(label, Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 15.sp, color = color)

@Composable
fun RuntimeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Long?>(null) }
    suspend fun reload() { list = withContext(Dispatchers.IO) { runCatching { NativeBridge.listRuntimes().orEmpty() }.getOrDefault("") } }
    LaunchedEffect(Unit) { reload() }
    // Uji JVM: service di proses terpisah menulis hasil ke jvm-probe/result.txt lalu proses itu dibunuh
    val probe: (Long) -> Unit = { id ->
        scope.launch {
            busy = true
            msg = "Menguji JVM… (maks. 45 detik)"
            msg = withContext(Dispatchers.IO) {
                val dir = ctx.filesDir.resolve("jvm-probe").apply { deleteRecursively(); mkdirs() }
                ctx.startService(Intent(ctx, JvmProbeService::class.java).putExtra("id", id))
                val res = File(dir, "result.txt")
                var waited = 0
                while (res.length() == 0L && waited < 45_000) { Thread.sleep(500); waited += 500 }
                fun tail(f: File) = if (f.exists()) f.readText().takeLast(500) else ""
                if (res.length() > 0L) res.readText()
                else "ERROR proses uji JVM berhenti tanpa hasil (kemungkinan crash). Log: ${tail(File(dir, "jvm.log"))} ${tail(File(dir, "hs_err.log"))}".trim()
            }
            reload()
            busy = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            msg = withContext(Dispatchers.IO) { importRuntime(ctx, uri) }
            reload()
            busy = false
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenTitle("Java Runtime")
        Column(Modifier.widthIn(max = 620.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Impor runtime", fontSize = 19.sp)
            Text(
                "Pilih arsip runtime Java untuk Android arm64 (.zip atau .tar.xz). Launcher memeriksa struktur dan arsitekturnya. Tombol "Uji JVM" menjalankan JVM sungguhan di proses terpisah.",
                fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text(if (busy) "Memproses…" else "Pilih arsip runtime") }
            if (msg.isNotEmpty()) Text(msg, fontSize = 15.sp, color = if (msg.startsWith("OK")) Silver else Crimson)
        }
        Column(Modifier.widthIn(max = 620.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Runtime terpasang", fontSize = 19.sp)
            if (list.isBlank()) {
                Text("Belum ada. Impor arsip runtime di atas untuk memulai.", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else list.lines().forEach { row ->
                val p = row.split("|")
                if (p.size != 4) { Text(row, fontSize = 15.sp, color = Crimson); return@forEach }
                val id = p[0].toLongOrNull()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Java ${p[1]} (${p[2]}), status: ${p[3]}", Modifier.weight(1f), fontSize = 16.sp)
                    if (id != null && confirm == id) {
                        Text("Yakin hapus?", fontSize = 14.sp, color = Crimson)
                        TextAction("Ya", Crimson) {
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { NativeBridge.removeRuntime(id, runtimesDir(ctx)) ?: "ERROR hasil null" }
                                msg = if (r == "OK") "OK Runtime dihapus." else r
                                confirm = null
                                reload()
                            }
                        }
                        TextAction("Batal", Silver) { confirm = null }
                    } else if (id != null) {
                        TextAction("Uji JVM", Silver) { if (!busy) probe(id) }
                        TextAction("Hapus", Muted) { confirm = id }
                    }
                }
            }
        }
    }
}
