package com.alzawy.launcher

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.Process
import com.alzawy.launcher.nativebridge.NativeBridge
import java.io.File

/**
 * Menguji start JVM di proses terpisah (:jvm). HotSpot tidak bisa dibuat ulang di proses yang sama,
 * jadi proses ini dibunuh setelah hasil ditulis ke jvm-probe/result.txt.
 */
class JvmProbeService : Service() {
    companion object {
        /** Jalankan service di proses :jvm dan tunggu hasilnya (maks. 45 detik). Panggil dari thread latar. */
        fun run(ctx: Context, extras: Intent.() -> Unit): String {
            val dir = File(ctx.filesDir, "jvm-probe").apply { deleteRecursively(); mkdirs() }
            ctx.startService(Intent(ctx, JvmProbeService::class.java).apply(extras))
            val res = File(dir, "result.txt")
            var waited = 0
            while (res.length() == 0L && waited < 45_000) { Thread.sleep(500); waited += 500 }
            fun tail(f: String) = File(dir, f).let { if (it.exists()) it.readText().takeLast(500) else "" }
            return if (res.length() > 0L) res.readText()
            else "ERROR proses JVM berhenti tanpa hasil (kemungkinan crash). Log: ${tail("jvm.log")} ${tail("hs_err.log")}".trim()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra("id", -1L) ?: -1L
        val version = intent?.getStringExtra("version")
        Thread {
            val work = File(filesDir, "jvm-probe").apply { mkdirs() }
            val result = runCatching {
                NativeBridge.init(File(filesDir, "alzawy.db").path)
                val r = if (version != null) NativeBridge.checkGame(File(filesDir, "minecraft").path, version, work.path) else NativeBridge.probeJvm(id, work.path)
                r ?: "ERROR hasil null"
            }.getOrElse { "ERROR ${it.message}" }
            File(work, "result.txt").writeText(result)
            Process.killProcess(Process.myPid())
        }.start()
        return START_NOT_STICKY
    }
}
