package com.alzawy.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/** Runtime Java bawaan APK (assets/runtimes) dipasang sekali saat pertama dibuka. Panggil dari thread latar. */
fun installBundledRuntimes(ctx: Context) {
    for (name in ctx.assets.list("runtimes").orEmpty()) {
        val key = "bundled_$name"
        if (NativeBridge.getSetting(key, "") == "1") continue
        val tmp = File(ctx.cacheDir, name)
        runCatching {
            ctx.assets.open("runtimes/$name").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            val r = NativeBridge.importRuntime(tmp.path, File(ctx.filesDir, "runtimes").path, "", "GPLv2 with Classpath Exception").orEmpty()
            if (r.startsWith("OK") || "sudah terpasang" in r) NativeBridge.setSetting(key, "1")
        }
        tmp.delete()
    }
}

data class InstallProgress(
    val phase: String,
    val done: Int,
    val total: Int,
    val bytesDone: Long,
    val bytesTotal: Long,
) {
    /** 0..1 untuk progress bar; null kalau total tidak diketahui. */
    val fraction: Float? get() = if (total > 0) done.toFloat() / total.coerceAtLeast(1) else null
    val mbDone: Int get() = (bytesDone / 1_048_576L).toInt()
    val mbTotal: Int get() = (bytesTotal / 1_048_576L).toInt()
}

/**
 * Memasang satu versi Minecraft. Hidup selama proses aplikasi (tidak batal saat pindah halaman).
 * Berkas yang sudah ada dan ukurannya cocok dilewati (jalur cepat); unduhan memakai berkas .part,
 * verifikasi SHA-1 opsional, cermin BMCLAPI sebagai cadangan, dan konkurensi yang bisa diatur.
 */
object Installer {
    var status by mutableStateOf("")
        private set
    var busyId by mutableStateOf<String?>(null)
        private set
    var progress by mutableStateOf<InstallProgress?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private class Item(val sha1: String, val size: Long, val path: String, val url: String)

    fun isInstalled(root: File, id: String) = File(root, "versions/$id/.installed").exists()

    fun cancel() {
        job?.cancel()
        status = "Membatalkan…"
    }

    fun start(ctx: Context, id: String, versionJsonUrl: String) {
        val root = Versions.gameRoot(ctx)
        if (busyId != null) return
        busyId = id
        status = "$id: menyiapkan…"
        progress = InstallProgress("Menyiapkan", 0, 1, 0, 0)
        job = scope.launch {
            try {
                val jsonFile = File(root, "versions/$id/$id.json")
                jsonFile.parentFile?.mkdirs()
                jsonFile.writeText(fetchText(versionJsonUrl))
                val json = jsonFile.readText()

                val workers = threads(ctx)
                val files = parse(NativeBridge.planVersion(id, json))
                val totalBytes = files.sumOf { it.size.coerceAtLeast(0L) }
                downloadPhase(root, files, "$id: game & pustaka", totalBytes, workers)

                val indexLine = files.firstOrNull { it.path.startsWith("assets/indexes/") }
                if (indexLine != null) {
                    val indexFile = File(root, indexLine.path)
                    val assets = parse(NativeBridge.planAssets(indexFile.readText()))
                    downloadPhase(root, assets, "$id: aset", assets.sumOf { it.size.coerceAtLeast(0L) }, workers)
                }

                File(root, "versions/$id/.installed").writeText("ok")
                status = "OK $id terpasang. Siap dimainkan."
                progress = InstallProgress("Selesai", 1, 1, totalBytes, totalBytes)
            } catch (e: CancellationException) {
                status = "$id dibatalkan. Tekan Pasang lagi untuk melanjutkan."
                throw e
            } catch (e: Exception) {
                status = "ERROR $id: ${e.message ?: "unduhan gagal"}"
                progress = null
            } finally {
                busyId = null
            }
        }
    }

    private fun parse(plan: String?): List<Item> {
        if (plan == null || plan.startsWith("ERROR")) error(plan ?: "rencana kosong")
        return plan.lines().filter { it.isNotBlank() }.map {
            val p = it.split("|", limit = 4)
            if (p.size < 4) error("baris rencana rusak: $it")
            Item(p[0], p[1].toLongOrNull() ?: 0L, p[2], p[3])
        }
    }

    private fun threads(ctx: Context): Int =
        (NativeBridge.getSetting("dl_threads", "4")?.toIntOrNull() ?: 4).coerceIn(2, 12)

    private suspend fun downloadPhase(root: File, files: List<Item>, label: String, bytesTotal: Long, workers: Int) = coroutineScope {
        if (files.isEmpty()) return@coroutineScope
        val next = AtomicInteger()
        val done = AtomicInteger()
        val bytesDone = AtomicInteger() // MB yang selesai, supaya update state tidak terlalu sering
        repeat(workers.coerceIn(2, 12)) {
            launch {
                while (true) {
                    ensureActive()
                    val f = files.getOrNull(next.getAndIncrement()) ?: break
                    val dest = File(root, f.path)
                    val ready = dest.isFile && dest.length() > 0 && (f.size <= 0L || dest.length() == f.size)
                    if (!ready) fetchFile(f.url, dest, f.sha1.ifBlank { null })
                    val n = done.incrementAndGet()
                    val mb = (f.size / 1_048_576L).toInt().coerceAtLeast(0)
                    val b = bytesDone.addAndGet(mb)
                    status = "$label: $n/${files.size} berkas"
                    progress = InstallProgress(label, n, files.size, b.toLong() * 1_048_576L, bytesTotal)
                }
            }
        }
    }

    /** Unduh teks kecil (version JSON) dengan cadangan mirror. */
    private fun fetchText(url: String): String {
        var last: Exception? = null
        for (cand in candidates(url)) {
            repeat(2) {
                try {
                    val c = (URL(cand).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "AlzawyLauncher/0.7 (Android)")
                    }
                    return c.inputStream.use { it.readBytes().decodeToString() }
                } catch (e: Exception) {
                    last = e
                }
            }
        }
        throw last ?: IllegalStateException("gagal mengunduh $url")
    }

    /** Unduh satu berkas ke .part, verifikasi SHA-1 (bila ada), lalu rename atomik. */
    private fun fetchFile(url: String, dest: File, sha1: String?) {
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        var last: Exception? = null
        for (cand in candidates(url)) {
            repeat(3) { attempt ->
                try {
                    val c = (URL(cand).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 45_000
                        setRequestProperty("User-Agent", "AlzawyLauncher/0.7 (Android)")
                    }
                    c.inputStream.use { i -> part.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
                    if (!sha1.isNullOrBlank() && !NativeBridge.verifySha1(part.path, sha1)) {
                        error("SHA-1 tidak cocok untuk ${dest.name}")
                    }
                    if (!part.renameTo(dest)) {
                        // rename bisa gagal antar-mount; salin lalu hapus
                        part.copyTo(dest, overwrite = true)
                        part.delete()
                    }
                    return
                } catch (e: Exception) {
                    last = e
                    part.delete()
                    if (e is CancellationException) throw e
                    Thread.sleep(200L * (attempt + 1))
                }
            }
        }
        throw last ?: IllegalStateException("gagal mengunduh ${dest.name}")
    }

    /** Pemetaan mirror BMCLAPI (port dari download.rs / Nux Launcher). */
    private fun candidates(url: String): List<String> {
        val out = mutableListOf(url)
        val maps = listOf(
            "https://piston-data.mojang.com" to "https://bmclapi2.bangbang93.com",
            "https://piston-meta.mojang.com" to "https://bmclapi2.bangbang93.com",
            "https://launchermeta.mojang.com" to "https://bmclapi2.bangbang93.com",
            "https://libraries.minecraft.net" to "https://bmclapi2.bangbang93.com/libraries",
            "https://resources.download.minecraft.net" to "https://bmclapi2.bangbang93.com/assets",
        )
        for ((from, to) in maps) {
            if (url.startsWith(from)) {
                out.add(to + url.substring(from.length))
                break
            }
        }
        return out
    }
}
