package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alzawy.launcher.Installer
import com.alzawy.launcher.JvmProbeService
import com.alzawy.launcher.Versions
import com.alzawy.launcher.VersionRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Filter(val key: String, val label: String, val kind: String, val group: String)

private val FILTERS = listOf(
    Filter("release", "Rilis", "release", "all"),
    Filter("snapshot", "Snapshot", "snapshot", "all"),
    Filter("classic", "Klasik (alpha/beta)", "all", "classic"),
    Filter("all", "Semua", "all", "all"),
)

@Composable
fun DownloadsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var filterKey by remember { mutableStateOf("release") }
    var query by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<VersionRow>>(emptyList()) }
    var note by remember { mutableStateOf("Memuat daftar versi…") }
    var manifest by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var check by remember { mutableStateOf("") }

    val filter = FILTERS.first { it.key == filterKey }

    fun reloadInstalled() {
        scope.launch { installed = withContext(Dispatchers.IO) { Versions.installed(ctx).toSet() } }
    }

    // Ambil manifest sekali; filter/pencarian diproses ulang tanpa unduh ulang.
    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching { Versions.fetchManifest(ctx) }
        }
        result.onSuccess { manifest = it; note = "Server Mojang + cermin BMCLAPI." }
            .onFailure { note = "ERROR ${it.message}" }
        reloadInstalled()
    }
    LaunchedEffect(manifest, filterKey, query) {
        if (manifest.isBlank()) return@LaunchedEffect
        rows = withContext(Dispatchers.Default) {
            Versions.parseRows(manifest, filter.kind, filter.group, query)
        }
    }
    LaunchedEffect(Installer.busyId) { if (Installer.busyId == null) reloadInstalled() }
    DisposableEffect(lifecycleOwner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) reloadInstalled() }
        lifecycleOwner.lifecycle.addObserver(o)
        onDispose { lifecycleOwner.lifecycle.removeObserver(o) }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Unduhan Versi")
        Text(
            "Semua versi resmi Minecraft Java — dari rilis terbaru hingga alpha klasik. " +
                "Berkas diverifikasi SHA-1 dan unduhan terputus bisa dilanjutkan dengan menekan Pasang lagi.",
            fontSize = 14.sp, color = Muted,
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cari versi, mis. 1.21 atau 1.8") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        )

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FILTERS.forEach { f ->
                val selected = f.key == filterKey
                Text(
                    f.label,
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(if (selected) Color(0xFFE6E9EE) else Color(0x1AFFFFFF))
                        .clickable { filterKey = f.key }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    fontSize = 14.sp,
                    color = if (selected) Color(0xFF0B0C0E) else Silver,
                )
            }
            Text(note, Modifier.padding(start = 6.dp), fontSize = 12.5.sp,
                color = if (note.startsWith("ERROR")) Crimson else Muted)
        }

        // Progress unduhan global
        val p = Installer.progress
        if (Installer.busyId != null && p != null) {
            Column(Modifier.fillMaxWidth().glass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${Installer.busyId} — ${p.phase}", Modifier.weight(1f), fontSize = 14.sp, color = Ink)
                    Text(
                        "Batalkan",
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { Installer.cancel() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        fontSize = 13.sp, color = Crimson,
                    )
                }
                if (p.fraction != null) LinearProgressIndicator(
                    progress = { p.fraction ?: 0f },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(5.dp)),
                ) else LinearProgressIndicator(Modifier.fillMaxWidth().height(7.dp))
                Text("${p.done}/${p.total} berkas · ${p.mbDone}/${p.mbTotal} MB", fontSize = 12.sp, color = Muted)
            }
        } else if (Installer.status.isNotBlank()) {
            Text(Installer.status, fontSize = 13.5.sp,
                color = if (Installer.status.startsWith("ERROR")) Crimson else Silver)
        }
        if (check.isNotBlank()) {
            Text(check, fontSize = 12.5.sp, color = if (check.startsWith("ERROR")) Crimson else Silver)
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().glass(),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            items(rows, key = { it.id }) { r ->
                val isInstalled = r.id in installed
                val busy = Installer.busyId == r.id
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.id, fontSize = 17.sp, color = Ink)
                        Text(
                            "${r.type} · ${r.releasedAt.take(10)}",
                            fontSize = 12.sp, color = Muted,
                        )
                    }
                    if (isInstalled && !busy) {
                        Text(
                            "Uji kelas",
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !check.startsWith("Memeriksa")) {
                                scope.launch {
                                    check = "Memeriksa ${r.id}…"
                                    check = withContext(Dispatchers.IO) {
                                        JvmProbeService.run(ctx) { putExtra("version", r.id) }
                                    }
                                }
                            }.padding(horizontal = 10.dp, vertical = 6.dp),
                            fontSize = 13.5.sp, color = Muted,
                        )
                    }
                    val label = when {
                        busy -> "Mengunduh…"
                        isInstalled -> "Terpasang"
                        Installer.busyId != null -> "Tunggu"
                        else -> "Pasang"
                    }
                    val canClick = !busy && !isInstalled && Installer.busyId == null
                    Text(
                        label,
                        Modifier.padding(start = 12.dp).clip(RoundedCornerShape(9.dp))
                            .background(if (canClick) Color(0x26FFFFFF) else Color.Transparent)
                            .clickable(enabled = canClick) { Installer.start(ctx, r.id, r.url) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        fontSize = 15.sp,
                        color = when {
                            canClick -> Ink
                            isInstalled -> Silver
                            else -> Muted
                        },
                    )
                }
            }
        }
    }
}
