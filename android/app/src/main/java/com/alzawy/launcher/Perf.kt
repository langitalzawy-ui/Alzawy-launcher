package com.alzawy.launcher

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * Pengukuran startup + RAM proses untuk target performa (logcat: `adb logcat -s AlzawyPerf`).
 * Nilai terakhir juga disimpan di SharedPreferences supaya bisa dilihat di layar Pengaturan tanpa adb.
 */
object Perf {
    private const val TAG = "AlzawyPerf"
    private const val PREFS = "alzawy_perf"
    private var firstFrameLogged = false

    /** Waktu sejak proses dibuat sampai sekarang (ms). Process.getStartUptimeMillis tersedia sejak Android 8 (minSdk 26). */
    fun sinceProcessStartMs(): Long = (SystemClock.uptimeMillis() - Process.getStartUptimeMillis()).coerceAtLeast(0L)

    /** Total PSS proses launcher dalam MB (RAM nyata yang dipakai aplikasi). */
    fun pssMb(ctx: Context): Int = runCatching {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.getProcessMemoryInfo(intArrayOf(Process.myPid())).firstOrNull()?.totalPss?.div(1024) ?: -1
    }.getOrDefault(-1)

    /** Dipanggil setelah frame pertama digambar. */
    fun logFirstFrame(ctx: Context) {
        if (firstFrameLogged) return
        firstFrameLogged = true
        val ms = sinceProcessStartMs()
        val mb = pssMb(ctx)
        Log.i(TAG, "first_frame_ms=$ms pss_mb=$mb")
        runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong("first_frame_ms", ms).putInt("pss_mb", mb).apply()
        }
    }

    /** Lama inisialisasi Rust core (buka DB + migrasi). */
    fun logCoreReady(ctx: Context, ms: Long) {
        Log.i(TAG, "core_init_ms=$ms pss_mb=${pssMb(ctx)}")
        runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("core_init_ms", ms).apply()
        }
    }

    fun summary(ctx: Context): String {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ff = p.getLong("first_frame_ms", -1L)
        val pss = p.getInt("pss_mb", -1)
        val core = p.getLong("core_init_ms", -1L)
        if (ff < 0 && pss < 0 && core < 0) return "Belum ada data. Tutup lalu buka ulang aplikasi."
        return "Frame pertama $ff ms • RAM (PSS) $pss MB • init core $core ms"
    }
}
