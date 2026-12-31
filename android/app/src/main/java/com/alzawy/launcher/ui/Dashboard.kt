package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alzawy.launcher.Accounts
import com.alzawy.launcher.Installer
import com.alzawy.launcher.Instances
import com.alzawy.launcher.Versions
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Dashboard(onOpen: (String) -> Unit, core: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var runtimeCount by remember { mutableStateOf(0) }
    var installedCount by remember { mutableStateOf(0) }
    var selectedVersion by remember { mutableStateOf(NativeBridge.getSetting("selected_version", "") ?: "") }

    fun reload() {
        scope.launch {
            val (rt, ver) = withContext(Dispatchers.IO) {
                NativeBridge.listRuntimes().orEmpty().lines().count { it.isNotBlank() } to
                    Versions.installed(ctx).size
            }
            runtimeCount = rt
            installedCount = ver
            selectedVersion = NativeBridge.getSetting("selected_version", "") ?: ""
        }
    }
    LaunchedEffect(core) { if (core.startsWith("OK")) reload() }
    DisposableEffect(lifecycleOwner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) reload() }
        lifecycleOwner.lifecycle.addObserver(o)
        onDispose { lifecycleOwner.lifecycle.removeObserver(o) }
    }

    val account = Accounts.active()
    val instance = Instances.selected()
    val coreOk = core.startsWith("OK")
    val busy = Installer.busyId

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // ---------- Hero ----------
        Column(Modifier.padding(top = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ALZAWY LAUNCHER",
                    style = TextStyle(fontFamily = Michroma, fontSize = 11.sp, letterSpacing = 4.sp, color = Muted),
                )
                Box(Modifier.padding(start = 14.dp).width(72.dp).height(1.dp).background(Color(0x33FFFFFF)))
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Minecraft Java,\nlebih ringan & cepat.",
                style = TextStyle(fontFamily = Michroma, fontSize = 30.sp, lineHeight = 36.sp, color = Ink),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Inti Rust, antarmuka modern landscape. Unduh semua versi, kelola akun, instance, " +
                    "dan runtime Java dalam satu tempat.",
                Modifier.widthIn(max = 560.dp),
                fontSize = 16.sp, color = Muted,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AlzawyButton("MAINKAN", { onOpen("play") }, primary = true, icon = Ic.Play,
                    modifier = Modifier.height(50.dp).widthIn(min = 170.dp))
                AlzawyButton("Unduh Versi", { onOpen("downloads") }, icon = Ic.Download,
                    modifier = Modifier.height(50.dp))
            }
        }

        // ---------- Kartu unduhan berjalan ----------
        if (busy != null) {
            val p = Installer.progress
            DashCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon24(Ic.Download, Silver, 20.dp)
                    Text("Mengunduh $busy", Modifier.padding(start = 10.dp).weight(1f), fontSize = 16.sp, color = Ink)
                    Text("Buka", Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x26FFFFFF))
                        .clickable { onOpen("downloads") }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                        fontSize = 14.sp, color = Ink)
                }
                if (p != null) {
                    if (p.fraction != null) LinearProgressIndicator(
                        progress = { p.fraction ?: 0f },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(5.dp)),
                    ) else LinearProgressIndicator(Modifier.fillMaxWidth().height(7.dp))
                    Text("${p.phase} · ${p.done}/${p.total} berkas · ${p.mbDone}/${p.mbTotal} MB",
                        fontSize = 12.5.sp, color = Muted)
                }
            }
        }

        // ---------- Dua kartu status ----------
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DashCard(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon24(Ic.Clock, Ink, 20.dp)
                    Text("Lanjutkan", Modifier.padding(start = 10.dp).weight(1f), fontSize = 17.sp, color = Ink)
                    Text("Buka Peluncur", Modifier.clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1FFFFFFF))
                        .clickable { onOpen("play") }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                        fontSize = 13.5.sp, color = Ink)
                }
                val versionLine = selectedVersion.ifBlank { "Belum ada versi dipilih" }
                InfoLine("Versi", versionLine)
                InfoLine("Akun", account?.name ?: "Belum ada akun")
                InfoLine("Profil", instance?.name ?: "Default")
                if (installedCount == 0 || account == null) {
                    Text(
                        if (account == null) "Tambah akun offline dulu sebelum bermain."
                        else "Belum ada versi terpasang. Buka Unduhan.",
                        fontSize = 13.sp, color = Muted,
                    )
                }
            }
            DashCard(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon24(Ic.Pulse, Ink, 20.dp)
                    Text("Status Sistem", Modifier.padding(start = 10.dp), fontSize = 17.sp, color = Ink)
                }
                InfoLine("Inti Rust", if (coreOk) "siap" else "bermasalah", coreOk)
                InfoLine("Runtime Java", if (runtimeCount > 0) "$runtimeCount terpasang" else "belum ada", runtimeCount > 0)
                InfoLine("Versi terpasang", "$installedCount")
                InfoLine("Akun tersimpan", "${Accounts.items.size}")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AlzawyButton("Java", { onOpen("runtime") }, modifier = Modifier.weight(1f))
                    AlzawyButton("Pengaturan", { onOpen("settings") }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DashCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.glass(RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun InfoLine(label: String, value: String, ok: Boolean? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, color = Muted)
        if (ok != null) {
            Box(Modifier.padding(end = 8.dp).size(7.dp).background(if (ok) MintAccent else Crimson, RoundedCornerShape(50)))
        }
        Text(value, fontSize = 14.sp, color = Ink, maxLines = 1)
    }
}
