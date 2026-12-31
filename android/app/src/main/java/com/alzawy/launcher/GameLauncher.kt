package com.alzawy.launcher

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.alzawy.launcher.nativebridge.NativeBridge
import java.io.File
import java.io.RandomAccessFile

/** State peluncuran + ekor log yang bisa diamati Compose. Hidup di level objek (tidak ikut layar). */
object GameLauncher {
    var running by mutableStateOf(false)
        private set
    var activeVersion by mutableStateOf("")
        private set
    var log by mutableStateOf("")
        private set
    var result by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tailJob: Job? = null
    private var deadTicks = 0

    private fun workDir(ctx: Context) = File(ctx.filesDir, "jvm-run")
    private fun logFile(ctx: Context) = File(workDir(ctx), "launch.log")
    private fun resultFile(ctx: Context) = File(workDir(ctx), "result.txt")

    fun memoryMb(ctx: Context): Int =
        NativeBridge.getSetting("mem_mb", "2048")?.toIntOrNull()?.coerceIn(512, 16_384) ?: 2048

    fun setMemoryMb(ctx: Context, mb: Int) {
        NativeBridge.setSetting("mem_mb", mb.toString())
    }

    fun launch(ctx: Context, version: String, account: Account, memoryMb: Int, gameDir: String) {
        tailJob?.cancel()
        result = ""
        log = ""
        deadTicks = 0
        activeVersion = version
        running = true
        // bersihkan log lama supaya ekor tidak menampilkan sesi sebelumnya
        runCatching { logFile(ctx).delete() }
        GameLaunchService.start(ctx, version, account, memoryMb, gameDir)
        tail(ctx.applicationContext)
    }

    fun stop(ctx: Context) {
        GameLaunchService.stop(ctx)
        tailJob?.cancel()
        running = false
        if (result.isBlank()) result = "Dihentikan oleh pengguna."
    }

    private fun readTail(f: File, maxBytes: Int = 20_000): String {
        if (!f.exists() || f.length() == 0L) return ""
        return try {
            val len = f.length()
            val start = (len - maxBytes).coerceAtLeast(0L)
            RandomAccessFile(f, "r").use { raf ->
                raf.seek(start)
                val n = (len - start).toInt().coerceAtMost(maxBytes)
                val buf = ByteArray(n)
                raf.readFully(buf)
                String(buf)
            }
        } catch (e: Exception) {
            ""
        }
    }

    private fun jvmProcessAlive(ctx: Context): Boolean = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.runningAppProcesses?.any { it.processName == "${ctx.packageName}:jvm" } == true
    } catch (e: Exception) {
        true // kalau tidak bisa membaca, jangan nyatakan mati
    }

    private fun tail(ctx: Context) {
        tailJob = scope.launch {
            val lf = logFile(ctx)
            val rf = resultFile(ctx)
            val started = System.currentTimeMillis()
            while (isActive) {
                delay(900)
                val tail = withContext(Dispatchers.IO) { readTail(lf) }
                if (tail.isNotBlank()) log = tail
                if (rf.exists()) {
                    result = withContext(Dispatchers.IO) { runCatching { rf.readText() }.getOrDefault("") }
                    log = withContext(Dispatchers.IO) { readTail(lf, 40_000) }
                    running = false
                    break
                }
                // Deteksi crash native: proses :jvm hilang tanpa result.txt
                val graceOver = System.currentTimeMillis() - started > 9_000
                if (graceOver && !jvmProcessAlive(ctx)) {
                    deadTicks++
                    if (deadTicks >= 3) {
                        result = "ERROR Proses JVM/game berhenti mendadak (kemungkinan crash native). Salin log untuk diagnostik."
                        log = withContext(Dispatchers.IO) { readTail(lf, 40_000) }
                        running = false
                        break
                    }
                } else {
                    deadTicks = 0
                }
            }
        }
    }
}
