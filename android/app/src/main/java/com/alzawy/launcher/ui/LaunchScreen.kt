package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alzawy.launcher.Accounts
import com.alzawy.launcher.GameLauncher
import com.alzawy.launcher.Instances
import com.alzawy.launcher.Installer
import com.alzawy.launcher.Versions
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun LaunchScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var installed by remember { mutableStateOf<List<String>>(emptyList()) }
    var runtimeCount by remember { mutableStateOf(0) }
    var version by remember { mutableStateOf(NativeBridge.getSetting("selected_version", "") ?: "") }
    var memory by remember { mutableIntStateOf(GameLauncher.memoryMb(ctx)) }

    fun reload() {
        scope.launch {
            val (vers, rt) = withContext(Dispatchers.IO) {
                Versions.installed(ctx) to NativeBridge.listRuntimes().orEmpty().lines().count { it.isNotBlank() }
            }
            installed = vers
            runtimeCount = rt
            if (version !in vers) version = vers.firstOrNull().orEmpty()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) reload() }
        lifecycleOwner.lifecycle.addObserver(o)
        onDispose { lifecycleOwner.lifecycle.removeObserver(o) }
    }
    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(Installer.busyId) { if (Installer.busyId == null) reload() }

    val account = Accounts.active()
    val instance = Instances.selected()
    val gameDir = remember(instance?.id) {
        if (instance != null) File(ctx.filesDir, "instances/${instance.id}/minecraft").absolutePath else ""
    }
    val running = GameLauncher.running

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Mainkan")
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // ---------- Panel kontrol kiri ----------
            Column(
                Modifier.width(372.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    AlzawyDropdown(
                        label = "Versi Minecraft",
                        value = version,
                        options = installed.map { DropOption(it, it) },
                        onSelect = { version = it; NativeBridge.setSetting("selected_version", it) },
                        emptyText = "Belum ada versi terpasang",
                    )
                    if (installed.isEmpty()) {
                        AlzawyButton("Unduh versi dulu", { onOpen("downloads") }, icon = Ic.Download, modifier = Modifier.fillMaxWidth())
                    }
                    AlzawyDropdown(
                        label = "Akun pemain",
                        value = account?.name.orEmpty(),
                        options = Accounts.items.map { DropOption(it.uuid, "${it.name} · ${it.displayKind}") },
                        onSelect = { Accounts.select(ctx, it) },
                        emptyText = "Belum ada akun",
                    )
                    if (Accounts.items.isEmpty()) {
                        AlzawyButton("Tambah akun offline", { onOpen("accounts") }, icon = Ic.User, modifier = Modifier.fillMaxWidth())
                    }
                    AlzawyDropdown(
                        label = "Profil / folder game",
                        value = instance?.name ?: "Default (folder bersama)",
                        options = buildList {
                            add(DropOption("default", "Default (folder bersama)"))
                            Instances.items.forEach { add(DropOption(it.id, it.name)) }
                        },
                        onSelect = { if (it == "default") Instances.select(ctx, "") else Instances.select(ctx, it) },
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Memori JVM: $memory MB", fontSize = 14.sp, color = Silver)
                        Slider(
                            value = memory.toFloat(),
                            onValueChange = { v -> memory = (v / 256f).roundToInt() * 256 },
                            onValueChangeFinished = { GameLauncher.setMemoryMb(ctx, memory) },
                            valueRange = 512f..8192f,
                        )
                    }

                    StatusLine(
                        "Runtime Java",
                        if (runtimeCount > 0) "$runtimeCount terpasang" else "belum ada",
                        ok = runtimeCount > 0,
                    )
                    Text(
                        "Java dipilih otomatis sesuai kebutuhan versi (Java 8/17/21/25).",
                        fontSize = 12.sp, color = Muted,
                    )
                    AlzawyButton("Kelola Java Runtime", { onOpen("runtime") }, modifier = Modifier.fillMaxWidth())

                    if (running) {
                        AlzawyButton("Hentikan Game", { GameLauncher.stop(ctx) }, danger = true, modifier = Modifier.fillMaxWidth())
                    } else {
                        AlzawyButton(
                            "MAINKAN",
                            {
                                val acc = Accounts.active()
                                if (version.isNotBlank() && acc != null) {
                                    GameLauncher.launch(ctx, version, acc, memory, gameDir)
                                }
                            },
                            primary = true,
                            icon = Ic.Play,
                            enabled = version.isNotBlank() && account != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Kartu status unduhan bila sedang berjalan
                val p = Installer.progress
                if (Installer.busyId != null && p != null) {
                    Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Mengunduh ${Installer.busyId}", fontSize = 15.sp, color = Ink)
                        if (p.fraction != null) LinearProgressIndicator(
                            progress = { p.fraction ?: 0f },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                        ) else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp))
                        Text(
                            "${p.phase} · ${p.done}/${p.total} berkas · ${p.mbDone}/${p.mbTotal} MB",
                            fontSize = 12.sp, color = Muted,
                        )
                    }
                }

                Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Catatan engine", fontSize = 14.sp, color = Silver)
                    Text(
                        "Launcher sudah menyiapkan berkas game, classpath, argumen, dan menjalankan JVM " +
                            "lewat proses terpisah. Bila game berhenti di LWJGL/EGL, itu lapisan grafis Android " +
                            "(engine PHASE 4) yang sedang dikembangkan — semua log-nya terlihat di konsol kanan.",
                        fontSize = 12.5.sp, color = Muted,
                    )
                }
            }

            // ---------- Konsol kanan ----------
            Column(
                Modifier.weight(1f).fillMaxHeight().glass().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(8.dp).clip(RoundedCornerShape(50))
                            .background(if (running) Silver else if (GameLauncher.result.startsWith("ERROR")) Crimson else Muted),
                    )
                    Text(
                        if (running) "Game berjalan — ${GameLauncher.activeVersion}" else "Konsol Peluncuran",
                        Modifier.padding(start = 10.dp).weight(1f),
                        fontSize = 16.sp, color = Ink,
                    )
                    Text(
                        "Salin log",
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            clipboard.setText(AnnotatedString(GameLauncher.log + "\n\n" + GameLauncher.result))
                        }.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 13.sp, color = Silver,
                    )
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x66050607))
                        .padding(12.dp),
                ) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(GameLauncher.log) {
                        if (GameLauncher.log.isNotEmpty()) scroll.scrollTo(scroll.maxValue)
                    }
                    if (GameLauncher.log.isBlank() && GameLauncher.result.isBlank()) {
                        Text(
                            "Log JVM dan Minecraft akan muncul di sini setelah menekan MAINKAN.\n\n" +
                                "Tips: pasang versi di layar Unduhan, buat akun offline, lalu tekan MAINKAN.",
                            fontSize = 13.sp, color = Muted,
                        )
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(
                                GameLauncher.log,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFB9C2CC),
                            )
                        }
                    }
                }
                if (GameLauncher.result.isNotBlank()) {
                    val err = GameLauncher.result.startsWith("ERROR")
                    Text(
                        GameLauncher.result,
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (err) Color(0x26B3434A) else Color(0x1FFFFFFF))
                            .padding(12.dp),
                        fontSize = 13.sp,
                        color = if (err) Crimson else Silver,
                    )
                }
            }
        }
    }
}
