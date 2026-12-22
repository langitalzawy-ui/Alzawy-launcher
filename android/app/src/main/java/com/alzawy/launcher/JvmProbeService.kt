package com.alzawy.launcher

import android.app.Service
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
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra("id", -1L) ?: -1L
        Thread {
            val work = File(filesDir, "jvm-probe").apply { mkdirs() }
            val result = runCatching {
                NativeBridge.init(File(filesDir, "alzawy.db").path)
                NativeBridge.probeJvm(id, work.path) ?: "ERROR hasil null"
            }.getOrElse { "ERROR ${it.message}" }
            File(work, "result.txt").writeText(result)
            Process.killProcess(Process.myPid())
        }.start()
        return START_NOT_STICKY
    }
}
