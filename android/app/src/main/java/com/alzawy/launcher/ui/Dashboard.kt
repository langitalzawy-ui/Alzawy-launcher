package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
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
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().padding(start = 6.dp), verticalArrangement = Arrangement.Center) {
        Text("ALZAWY", style = TextStyle(fontFamily = Michroma, fontSize = 44.sp, letterSpacing = 8.sp, color = Ink))
        Text("LAUNCHER", style = TextStyle(fontFamily = Michroma, fontSize = 15.sp, letterSpacing = 14.sp, color = Silver))
        Spacer(Modifier.height(22.dp))
        Column(Modifier.widthIn(max = 400.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Belum ada instance", fontSize = 19.sp)
            Text("Buat instance untuk memilih versi Minecraft, akun, dan Java.", fontSize = 15.sp, color = muted)
            Text(
                if (runtimes > 0) "Runtime Java terpasang: $runtimes" else "Runtime Java belum terpasang",
                fontSize = 15.sp, color = if (runtimes > 0) Silver else muted,
            )
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {}, enabled = false, shape = RoundedCornerShape(10.dp), modifier = Modifier.width(200.dp).height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Silver, contentColor = Color(0xFF070809),
                disabledContainerColor = Color(0x33C8CDD3), disabledContentColor = Color(0x99F2F3F4),
            ),
        ) { Text("MAIN", style = TextStyle(fontFamily = Michroma, fontSize = 15.sp, letterSpacing = 5.sp)) }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(if (ok) Silver else Crimson, CircleShape))
            Text(if (ok) "Rust core siap ($status)" else "Rust core bermasalah: $status", fontSize = 13.sp, color = muted)
        }
    }
}
