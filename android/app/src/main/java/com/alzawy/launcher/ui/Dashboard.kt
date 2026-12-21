package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Dashboard(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val dbPath = ctx.filesDir.resolve("alzawy.db").path
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "-" }
    var status by remember { mutableStateOf("memuat…") }
    var runtimes by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        // runCatching juga menangkap UnsatisfiedLinkError kalau .so gagal dimuat
        status = withContext(Dispatchers.IO) {
            runCatching { NativeBridge.init(dbPath) ?: "ERROR hasil null" }.getOrElse { "ERROR ${it.message}" }
        }
        if (status.startsWith("OK")) {
            runtimes = withContext(Dispatchers.IO) { NativeBridge.listRuntimes().orEmpty().lines().count { it.isNotBlank() } }
        }
    }
    val coreOk = status.startsWith("OK")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.padding(top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ALZAWY LAUNCHER", style = TextStyle(fontFamily = Michroma, fontSize = 11.sp, letterSpacing = 4.sp, color = Muted))
                Box(Modifier.padding(start = 14.dp).width(64.dp).height(1.dp).background(Color(0x33FFFFFF)))
            }
            Spacer(Modifier.height(14.dp))
            Text("Alzawy Launcher", style = TextStyle(fontFamily = Michroma, fontSize = 34.sp, color = Ink))
            Spacer(Modifier.height(10.dp))
            Text("Mainkan Minecraft dengan lebih mudah, lebih cepat, dan lebih baik.", Modifier.widthIn(max = 560.dp), fontSize = 18.sp, color = Muted)
            Spacer(Modifier.height(24.dp))
            // belum ada instance, jadi tombol utama dibuat nonaktif dan jujur soal alasannya
            Row(
                Modifier.alpha(0.5f).clip(RoundedCornerShape(12.dp)).background(Color(0x1AFFFFFF)).border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon24(Ic.Play, Ink, 18.dp)
                Text("Mulai Bermain", Modifier.padding(horizontal = 14.dp), fontSize = 18.sp, color = Ink)
                Icon24(Ic.Right, Muted, 16.dp)
            }
            Text("Buat instance dan pasang Java dulu.", Modifier.padding(top = 8.dp), fontSize = 13.sp, color = Muted)
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(Modifier.weight(1f), Ic.Clock, "Instance Terakhir", "Lihat Semua", { onOpen("instances") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Belum ada instance", fontSize = 17.sp, color = Ink)
                        Text("Instance muncul di sini setelah dibuat.", fontSize = 14.sp, color = Muted)
                    }
                    Text(
                        "Pasang Java", Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x1FFFFFFF)).clickable { onOpen("runtime") }.padding(horizontal = 16.dp, vertical = 10.dp),
                        fontSize = 15.sp, color = Ink,
                    )
                }
            }
            Card(Modifier.weight(1f), Ic.Pulse, "Status Sistem", null, {}) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Info("Inti Rust", if (coreOk) "siap" else "bermasalah", if (coreOk) Silver else Crimson)
                    Info("Runtime Java", if (runtimes > 0) "$runtimes terpasang" else "belum ada", null)
                    Info("Versi aplikasi", version, null)
                }
            }
        }
    }
}

@Composable
private fun Card(modifier: Modifier, icon: Ic, title: String, link: String?, onLink: () -> Unit, content: @Composable () -> Unit) {
    Column(modifier.fillMaxHeight().glass(RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon24(icon, Ink, 20.dp)
            Text(title, Modifier.padding(start = 10.dp).weight(1f), fontSize = 17.sp, color = Ink)
            if (link != null) Text(link, Modifier.clickable(onClick = onLink), fontSize = 13.sp, color = Muted, textDecoration = TextDecoration.Underline)
        }
        content()
    }
}

@Composable
private fun Info(label: String, value: String, dot: Color?) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), fontSize = 14.sp, color = Muted)
    if (dot != null) Box(Modifier.padding(end = 8.dp).size(7.dp).background(dot, CircleShape))
    Text(value, fontSize = 14.sp, color = Ink)
}
