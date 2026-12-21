package com.alzawy.launcher.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun importRuntime(ctx: Context, uri: Uri): String {
    val tmp = ctx.cacheDir.resolve("runtime-import.bin")
    return try {
        ctx.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: return "ERROR file tidak bisa dibuka"
        // checksum kosong: arsip lokal belum diverifikasi; lisensi diisi manual nanti
        NativeBridge.importRuntime(tmp.path, ctx.filesDir.resolve("runtimes").path, "", "belum diisi") ?: "ERROR hasil null"
    } catch (e: Exception) {
        "ERROR ${e.message}"
    } finally {
        tmp.delete()
    }
}

@Composable
fun RuntimeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    suspend fun reload() { list = withContext(Dispatchers.IO) { runCatching { NativeBridge.listRuntimes().orEmpty() }.getOrDefault("") } }
    LaunchedEffect(Unit) { reload() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            msg = withContext(Dispatchers.IO) { importRuntime(ctx, uri) }
            reload()
            busy = false
        }
    }
    Column(Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Java Runtime", fontSize = 28.sp, fontWeight = FontWeight.Light)
        Column(Modifier.widthIn(max = 520.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Impor runtime", fontSize = 17.sp)
            Text(
                "Pilih arsip runtime Java untuk Android arm64 (.zip atau .tar.xz). Launcher memeriksa struktur dan arsitekturnya. JVM belum diuji jalan di tahap ini.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text(if (busy) "Memproses…" else "Pilih arsip runtime") }
            if (msg.isNotEmpty()) Text(msg, fontSize = 13.sp, color = if (msg.startsWith("OK")) Silver else Crimson)
        }
        Column(Modifier.widthIn(max = 520.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Runtime terpasang", fontSize = 17.sp)
            if (list.isBlank()) {
                Text("Belum ada. Impor arsip runtime di atas untuk memulai.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else list.lines().forEach { row ->
                val p = row.split("|")
                if (p.size == 4) Text("Java ${p[1]} (${p[2]}), status: ${p[3]}", fontSize = 14.sp)
                else Text(row, fontSize = 13.sp, color = Crimson)
            }
        }
    }
}
