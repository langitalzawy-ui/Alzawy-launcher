package com.alzawy.launcher

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.Process
import com.alzawy.launcher.nativebridge.NativeBridge
import java.io.File

/**
 * Menjalankan JVM + Minecraft di proses terpisah `:jvm`. HotSpot hanya boleh dibuat sekali per
 * proses, jadi setelah selesai (atau gagal) proses ini dibunuh. Log JVM/game ditulis Rust ke
 * filesDir/jvm-run/launch.log; hasil akhir ke result.txt.
 */
class GameLaunchService : Service() {
    companion object {
        private const val ACTION_STOP = "com.alzawy.launcher.STOP_GAME"

        fun start(ctx: Context, version: String, account: Account, memoryMb: Int, gameDir: String) {
            val i = Intent(ctx, GameLaunchService::class.java).apply {
                putExtra("version", version)
                putExtra("username", account.name)
                putExtra("uuid", account.uuid)
                // Akun offline memakai token "0" & userType legacy; akun MSA menyusul.
                putExtra("token", "0")
                putExtra("userType", if (account.kind == "msa") "msa" else "legacy")
                putExtra("memory", memoryMb)
                putExtra("gameDir", gameDir)
            }
            ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, GameLaunchService::class.java).setAction(ACTION_STOP))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Process.killProcess(Process.myPid())
            return START_NOT_STICKY
        }
        val version = intent?.getStringExtra("version")
        if (version.isNullOrBlank()) return START_NOT_STICKY
        val username = intent.getStringExtra("username") ?: "Player"
        val uuid = intent.getStringExtra("uuid") ?: ""
        val token = intent.getStringExtra("token") ?: "0"
        val userType = intent.getStringExtra("userType") ?: "legacy"
        val memory = intent.getIntExtra("memory", 2048)
        val gameDir = intent.getStringExtra("gameDir") ?: ""

        Thread {
            val work = File(filesDir, "jvm-run").apply { mkdirs() }
            File(work, "result.txt").delete()
            val root = File(filesDir, "minecraft").path
            val result = runCatching {
                NativeBridge.init(File(filesDir, "alzawy.db").path)
                NativeBridge.launchGame(root, version, username, uuid, token, userType, memory, gameDir, work.path)
                    ?: "ERROR hasil null dari inti Rust"
            }.getOrElse { "ERROR ${it.javaClass.simpleName}: ${it.message}" }
            File(work, "result.txt").writeText(result)
            Process.killProcess(Process.myPid())
        }.start()
        return START_NOT_STICKY
    }
}
