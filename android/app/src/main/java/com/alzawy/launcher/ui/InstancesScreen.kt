package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.Instances
import com.alzawy.launcher.Versions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InstancesScreen(onPlay: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var version by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf<List<String>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val v = withContext(Dispatchers.IO) { Versions.installed(ctx) }
        installed = v
        if (version !in v) version = v.firstOrNull().orEmpty()
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Instance")
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // ---------- Buat instance ----------
            Column(
                Modifier.width(360.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Instance Baru", fontSize = 18.sp, color = Ink)
                    Text(
                        "Instance memisahkan folder game (saves, mods, options) sementara file versi, " +
                            "library, dan aset tetap dipakai bersama sehingga tidak menggandakan unduhan.",
                        fontSize = 13.5.sp, color = Muted,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 64) name = it },
                        label = { Text("Nama instance, mis. Survival") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AlzawyDropdown(
                        label = "Versi Minecraft",
                        value = version,
                        options = installed.map { DropOption(it, it) },
                        onSelect = { version = it },
                        emptyText = "Belum ada versi terpasang",
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Loader:", fontSize = 14.sp, color = Muted)
                        Text(" Vanilla", fontSize = 14.sp, color = Silver)
                        Text("  (Fabric/Forge menyusul)", fontSize = 12.sp, color = Muted)
                    }
                    AlzawyButton(
                        "Buat Instance",
                        {
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { Instances.create(ctx, name, version) }
                                message = r
                                if (r.startsWith("OK")) name = ""
                            }
                        },
                        icon = Ic.Box,
                        enabled = name.isNotBlank() && version.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (message.isNotBlank()) {
                        Text(message, fontSize = 13.sp, color = if (message.startsWith("OK")) Silver else Crimson)
                    }
                    if (installed.isEmpty()) {
                        Text("Pasang versi dulu di layar Unduhan sebelum membuat instance.", fontSize = 12.5.sp, color = Muted)
                    }
                }
            }

            // ---------- Daftar instance ----------
            Column(
                Modifier.weight(1f).fillMaxHeight().glass().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("${Instances.items.size} instance", fontSize = 14.sp, color = Muted)
                if (Instances.items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Belum ada instance. Buat satu di panel kiri.", color = Muted, fontSize = 15.sp)
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Instances.items.forEach { inst ->
                            val selected = inst.id == Instances.selectedId
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                    .background(if (selected) Color(0x24FFFFFF) else Color(0x0FFFFFFF))
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(inst.name, fontSize = 17.sp, color = Ink, maxLines = 1)
                                    Text(
                                        "MC ${inst.version} · ${inst.loader}${if (inst.loaderVersion.isNotBlank()) " ${inst.loaderVersion}" else ""}",
                                        fontSize = 13.sp, color = Muted, maxLines = 1,
                                    )
                                }
                                if (selected) Text("Dipilih", fontSize = 13.sp, color = Silver, modifier = Modifier.padding(end = 6.dp))
                                Text(
                                    "Mainkan",
                                    Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                        Instances.select(ctx, inst.id)
                                        onPlay()
                                    }.padding(horizontal = 12.dp, vertical = 7.dp),
                                    fontSize = 14.sp, color = Ink,
                                )
                                if (confirmDelete == inst.id) {
                                    Text("Hapus?", fontSize = 13.sp, color = Crimson, modifier = Modifier.padding(start = 8.dp))
                                    Text(
                                        "Ya",
                                        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                            scope.launch(Dispatchers.IO) { Instances.remove(ctx, inst.id) }
                                            confirmDelete = null
                                        }.padding(horizontal = 8.dp, vertical = 7.dp),
                                        fontSize = 14.sp, color = Crimson,
                                    )
                                    Text(
                                        "Batal",
                                        Modifier.padding(start = 6.dp).clip(RoundedCornerShape(8.dp))
                                            .clickable { confirmDelete = null }
                                            .padding(horizontal = 8.dp, vertical = 7.dp),
                                        fontSize = 14.sp, color = Muted,
                                    )
                                } else {
                                    Text(
                                        "Hapus",
                                        Modifier.padding(start = 10.dp).clip(RoundedCornerShape(8.dp)).clickable { confirmDelete = inst.id }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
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
