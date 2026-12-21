package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Dashboard() {
    val dbPath = LocalContext.current.filesDir.resolve("alzawy.db").path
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
    val ok = status.startsWith("OK")
    Column(Modifier.fillMaxSize().padding(start = 8.dp, top = 8.dp), verticalArrangement = Arrangement.Center) {
        Text("Alzawy", fontSize = 56.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = 4.sp)
        Text("Launcher Minecraft Java untuk Android", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        Spacer(Modifier.height(28.dp))
        Column(Modifier.widthIn(max = 380.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Belum ada instance", fontSize = 17.sp)
            Text("Versi, akun, dan Java muncul di sini setelah instance dibuat.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Text(
                if (runtimes > 0) "Runtime Java terpasang: $runtimes" else "Runtime Java belum terpasang",
                fontSize = 13.sp, color = if (runtimes > 0) Silver else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = {}, enabled = false, shape = RoundedCornerShape(12.dp), modifier = Modifier.width(180.dp).height(52.dp)) {
            Text("Main", fontSize = 18.sp)
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(if (ok) Silver else Crimson, CircleShape))
            Text(if (ok) "Rust core siap ($status)" else "Rust core bermasalah: $status", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
