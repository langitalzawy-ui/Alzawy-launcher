package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.Accounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AccountsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    val accounts = Accounts.items
    val active = Accounts.activeUuid

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Akun Pemain")
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // ---------- Tambah akun ----------
            Column(
                Modifier.width(360.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Akun Offline", fontSize = 18.sp, color = Ink)
                    Text(
                        "Cukup nama pemain untuk bermain mode offline. UUID dibuat resmi dari nama " +
                            "(sama dengan launcher lain), jadi world dan identitas tetap konsisten.",
                        fontSize = 13.5.sp, color = Muted,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 16) name = it },
                        label = { Text("Nama pemain") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AlzawyButton(
                        "Tambah & Pakai",
                        {
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { Accounts.addOffline(ctx, name) }
                                message = r
                                if (r.startsWith("OK")) name = ""
                            }
                        },
                        icon = Ic.User,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (message.isNotBlank()) {
                        Text(message, fontSize = 13.sp, color = if (message.startsWith("OK")) Silver else Crimson)
                    }
                }
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Akun Microsoft", fontSize = 18.sp, color = Ink)
                    Text(
                        "Login Microsoft (device code + Xbox Live + Minecraft) sedang disiapkan. " +
                            "Akun offline sudah bisa dipakai untuk world lokal dan server offline-mode.",
                        fontSize = 13.5.sp, color = Muted,
                    )
                    AlzawyButton("Login Microsoft (segera)", {}, enabled = false, modifier = Modifier.fillMaxWidth())
                }
            }

            // ---------- Daftar akun ----------
            Column(
                Modifier.weight(1f).fillMaxHeight().glass().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Tersimpan di perangkat ini", fontSize = 14.sp, color = Muted)
                if (accounts.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Belum ada akun. Tambah akun offline di panel kiri.", color = Muted, fontSize = 15.sp)
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.forEach { a ->
                            val isActive = a.uuid == active
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                    .background(if (isActive) Color(0x24FFFFFF) else Color(0x0FFFFFFF))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(42.dp).clip(CircleShape).background(Color(0x26FFFFFF)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(a.name.take(1).uppercase(), fontSize = 19.sp, color = Ink, fontWeight = FontWeight.Bold)
                                }
                                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                    Text(a.name, fontSize = 17.sp, color = Ink, maxLines = 1)
                                    Text("${a.displayKind} · ${a.uuid.take(8)}…", fontSize = 12.5.sp, color = Muted, maxLines = 1)
                                }
                                if (isActive) {
                                    Text("Aktif", fontSize = 13.sp, color = Silver, modifier = Modifier.padding(end = 8.dp))
                                } else {
                                    Text(
                                        "Pakai",
                                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { Accounts.select(ctx, a.uuid) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        fontSize = 14.sp, color = Ink,
                                    )
                                }
                                if (confirmDelete == a.uuid) {
                                    Text("Hapus?", fontSize = 13.sp, color = Crimson, modifier = Modifier.padding(start = 8.dp))
                                    Text(
                                        "Ya",
                                        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                            scope.launch(Dispatchers.IO) { Accounts.remove(ctx, a.uuid) }
                                            confirmDelete = null
                                        }.padding(horizontal = 8.dp, vertical = 6.dp),
                                        fontSize = 14.sp, color = Crimson,
                                    )
                                    Text(
                                        "Batal",
                                        Modifier.padding(start = 6.dp).clip(RoundedCornerShape(8.dp))
                                            .clickable { confirmDelete = null }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        fontSize = 14.sp, color = Muted,
                                    )
                                } else {
                                    Text(
                                        "Hapus",
                                        Modifier.padding(start = 10.dp).clip(RoundedCornerShape(8.dp))
                                            .clickable { confirmDelete = a.uuid }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        fontSize = 14.sp, color = Muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
