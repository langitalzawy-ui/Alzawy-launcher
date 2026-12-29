package com.alzawy.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alzawy.launcher.nativebridge.NativeBridge
import kotlinx.coroutines.*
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

/**
 * Memasang satu versi Minecraft. Hidup selama proses aplikasi (tidak batal saat pindah halaman). Berkas yang sudah
 * cocok SHA-1 dilewati, jadi unduhan yang terputus bisa dilanjutkan dengan menekan Pasang lagi.
 */
object Installer {
    var status by mutableStateOf("")
        private set
    var busyId by mutableStateOf<String?>(null)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private class Item(val sha1: String, val size: Long, val path: String, val url: String)

    fun isInstalled(root: File, id: String) = File(root, "versions/$id/.installed").exists()

    fun cancel() { job?.cancel() }

    fun start(root: File, id: String, url: String) {
        if (busyId != null) return
        busyId = id
        status = "$id: menyiapkan…"
        job = scope.launch {
            try {
                val json = File(root, "versions/$id/$id.json")
                fetch(url, json)
                val files = parse(NativeBridge.planVersion(id, json.readText()))
                download(root, files, "$id (game dan library)")
                val index = files.first { it.path.startsWith("assets/indexes/") }
                download(root, parse(NativeBridge.planAssets(File(root, index.path).readText())), "$id (asset)")
                File(root, "versions/$id/.installed").writeText("ok")
                status = "OK $id terpasang."
            } catch (e: CancellationException) {
                status = "$id dibatalkan. Tekan Pasang lagi untuk melanjutkan."
                throw e
            } catch (e: Exception) {
                status = "ERROR $id: ${e.message}"
            } finally {
                busyId = null
            }
        }
    }

    private fun parse(plan: String?): List<Item> {
        if (plan == null || plan.startsWith("ERROR")) error(plan ?: "rencana kosong")
        return plan.lines().filter { it.isNotBlank() }.map { val p = it.split("|", limit = 4); Item(p[0], p[1].toLong(), p[2], p[3]) }
    }

    private suspend fun download(root: File, files: List<Item>, label: String) = coroutineScope {
        val next = AtomicInteger()
        val done = AtomicInteger()
        val mb = files.sumOf { it.size } / 1_048_576
        repeat(4) { // konkurensi dibatasi supaya ringan
            launch {
                while (true) {
                    ensureActive()
                    val f = files.getOrNull(next.getAndIncrement()) ?: break
                    val dest = File(root, f.path)
                    if (!(dest.length() == f.size && NativeBridge.verifySha1(dest.path, f.sha1))) fetch(f.url, dest, f.sha1)
                    val n = done.incrementAndGet()
                    if (n % 10 == 0 || n == files.size) status = "$label: $n/${files.size} berkas, total $mb MB"
                }
            }
        }
    }

    /** Unduh ke berkas .part, verifikasi, baru ganti nama. Dicoba sampai 3 kali. */
    private fun CoroutineScope.fetch(url: String, dest: File, sha1: String? = null) {
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        var last: Exception? = null
        repeat(3) {
            ensureActive()
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.inputStream.use { i -> part.outputStream().use { o -> i.copyTo(o) } }
                if (sha1 != null && !NativeBridge.verifySha1(part.path, sha1)) error("SHA-1 tidak cocok: ${dest.name}")
                if (!part.renameTo(dest)) error("gagal menyimpan ${dest.name}")
                return
            } catch (e: Exception) {
                last = e
                part.delete()
            }
        }
        throw last!!
    }
}
