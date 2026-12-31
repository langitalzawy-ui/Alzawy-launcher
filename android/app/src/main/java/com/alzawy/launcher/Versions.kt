package com.alzawy.launcher

import android.content.Context
import com.alzawy.launcher.nativebridge.NativeBridge
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class VersionRow(val id: String, val type: String, val releasedAt: String, val url: String)

/** Sumber data versi Minecraft: manifest resmi Mojang + cermin BMCLAPI, dengan cache offline. */
object Versions {
    const val MANIFEST_URL = "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json"
    private const val MANIFEST_MIRROR = "https://bmclapi2.bangbang93.com/mc/game/version_manifest_v2.json"

    fun gameRoot(ctx: Context): File = File(ctx.filesDir, "minecraft")
    private fun manifestCache(ctx: Context) = File(ctx.filesDir, "version_manifest.json")

    /** Ambil manifest (Mojang lalu BMCLAPI), simpan cache; offline pakai cache. */
    fun fetchManifest(ctx: Context): String {
        var last: Exception? = null
        for (u in listOf(MANIFEST_URL, MANIFEST_MIRROR)) {
            try {
                val c = (URL(u).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "AlzawyLauncher/0.7 (Android)")
                }
                val text = c.inputStream.use { it.readBytes().decodeToString() }
                if (text.contains("\"versions\"")) {
                    runCatching { manifestCache(ctx).writeText(text) }
                    return text
                }
            } catch (e: Exception) {
                last = e
            }
        }
        val cache = manifestCache(ctx)
        if (cache.exists()) return cache.readText()
        throw last ?: IllegalStateException("Manifest versi tidak dapat diambil.")
    }

    /**
     * Parsing lewat filter Rust. [kind] = release/snapshot/all. [group] = "all" atau "classic"
     * (classic = old_beta/old_alpha). [query] menyaring id di sisi Kotlin.
     */
    fun parseRows(json: String, kind: String, group: String, query: String): List<VersionRow> {
        val effectiveKind = if (group == "classic") "all" else kind
        val filtered = NativeBridge.listVersions(json, "", effectiveKind).orEmpty()
        if (filtered.startsWith("ERROR")) return emptyList()
        val q = query.trim().lowercase()
        return filtered.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split("|")
            if (p.size >= 4) VersionRow(p[0], p[1], p[2], p[3]) else null
        }.filter { row ->
            val groupOk = when (group) {
                "classic" -> row.type == "old_beta" || row.type == "old_alpha"
                else -> true
            }
            groupOk && (q.isEmpty() || row.id.lowercase().contains(q))
        }.toList()
    }

    /** Versi dengan penanda .installed + JSON lengkap; yang baru dipasang di atas. */
    fun installed(ctx: Context): List<String> {
        val vdir = File(gameRoot(ctx), "versions")
        return vdir.listFiles { f -> f.isDirectory }?.mapNotNull { d ->
            if (File(d, ".installed").exists() && File(d, "${d.name}.json").exists())
                d.name to d.lastModified()
            else null
        }?.sortedByDescending { it.second }?.map { it.first } ?: emptyList()
    }
}
