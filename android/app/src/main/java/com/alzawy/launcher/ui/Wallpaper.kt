package com.alzawy.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.alzawy.launcher.nativebridge.NativeBridge
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Sumber & status wallpaper. Disimpan di SQLite lewat NativeBridge. */
object WallpaperStore {
    var source by mutableStateOf("galaxy") // galaxy | anime | custom
    var animeUrl by mutableStateOf("")
    var animeCat by mutableStateOf("TRENDING_DESC")
    var customPath by mutableStateOf("")
    var dim by mutableStateOf(42) // 0..100
    var animeLoading by mutableStateOf(false)
    var note by mutableStateOf("")

    val categories = listOf(
        "Trending" to "TRENDING_DESC",
        "Populer" to "POPULARITY_DESC",
        "Skor Tertinggi" to "SCORE_DESC",
    )

    fun load(ctx: Context) {
        source = NativeBridge.getSetting("wp_source", "galaxy") ?: "galaxy"
        animeUrl = NativeBridge.getSetting("wp_anime_url", "") ?: ""
        animeCat = NativeBridge.getSetting("wp_anime_cat", "TRENDING_DESC") ?: "TRENDING_DESC"
        customPath = NativeBridge.getSetting("wp_custom_path", "") ?: ""
        dim = (NativeBridge.getSetting("wp_dim", "42") ?: "42").toIntOrNull()?.coerceIn(0, 100) ?: 42
    }

    // NB: jangan dinamai setSource/setDim — bentrok dengan setter properti Compose state.
    fun chooseSource(s: String) {
        source = s
        NativeBridge.setSetting("wp_source", s)
    }

    fun updateDim(v: Int) {
        dim = v
    }

    /** Simpan tingkat redup ke DB (panggil saat slider selesai digeser). */
    fun saveDim() {
        NativeBridge.setSetting("wp_dim", dim.toString())
    }

    fun setCat(sort: String) {
        animeCat = sort
        NativeBridge.setSetting("wp_anime_cat", sort)
    }

    /** Blokir: ambil banner anime landscape acak (AniList), cadangan nekos.best. Panggil di thread IO. */
    fun refreshAnime() {
        animeLoading = true
        note = "Mencari wallpaper anime…"
        try {
            val url = runCatching { aniListBanner(animeCat) }.getOrNull()
                ?: runCatching { nekosImage() }.getOrNull()
            if (url.isNullOrBlank()) {
                note = "Gagal mengambil wallpaper (jaringan?). Coba lagi."
            } else {
                animeUrl = url
                NativeBridge.setSetting("wp_anime_url", url)
                note = "Wallpaper anime diperbarui."
            }
        } finally {
            animeLoading = false
        }
    }

    /** Blokir: salin gambar pilihan pengguna ke folder internal. Panggil di thread IO. */
    fun setCustomFromUri(ctx: Context, uri: android.net.Uri): Boolean {
        val dir = File(ctx.filesDir, "wallpaper").apply { mkdirs() }
        val out = File(dir, "custom.img")
        return try {
            ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { i.copyTo(it) } }
                ?: return false
            customPath = out.absolutePath
            NativeBridge.setSetting("wp_custom_path", out.absolutePath)
            true
        } catch (e: Exception) {
            note = "Gagal memuat gambar: ${e.message}"
            false
        }
    }

    private fun aniListBanner(sort: String): String? {
        // sort hanya berasal dari daftar konstanta di atas, jadi aman disisipkan.
        val query = "{ Page(perPage:25){ media(sort:$sort, type:ANIME, isAdult:false){ bannerImage } } }"
        val conn = (URL("https://graphql.anilist.co").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(JSONObject().put("query", query).toString().toByteArray()) }
        val resp = conn.inputStream.use { it.readBytes().decodeToString() }
        val media = JSONObject(resp).getJSONObject("data").getJSONObject("Page").getJSONArray("media")
        val banners = (0 until media.length()).mapNotNull {
            media.getJSONObject(it).optString("bannerImage").takeIf { s -> s.isNotBlank() }
        }
        return banners.randomOrNull()
    }

    private fun nekosImage(): String? {
        val conn = (URL("https://nekos.best/api/v2/neko").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
        }
        val resp = conn.inputStream.use { it.readBytes().decodeToString() }
        return JSONObject(resp).getJSONArray("results").getJSONObject(0).getString("url")
    }
}

/** Cache bitmap di memori (1/8 heap) + decode ter-sampling supaya wallpaper tidak membengkakkan RAM. */
private object BitmapCache {
    val mem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(4 * 1024 * 1024)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
}

private fun decodeSampled(file: File, maxEdge: Int = 2160): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    var sample = 1
    val largest = maxOf(opts.outWidth, opts.outHeight)
    while (largest / sample > maxEdge) sample *= 2
    return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}

private fun loadWallpaperBitmap(ctx: Context, model: String): Bitmap? {
    if (model.isBlank()) return null
    BitmapCache.mem.get(model)?.let { return it }
    return try {
        val bmp = if (model.startsWith("http://") || model.startsWith("https://")) {
            val dir = File(ctx.filesDir, "wallpaper/cache").apply { mkdirs() }
            val cache = File(dir, model.hashCode().toString() + ".img")
            if (!cache.exists() || cache.length() == 0L) {
                val conn = (URL(model).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000; readTimeout = 30_000
                    setRequestProperty("User-Agent", "AlzawyLauncher/0.7")
                }
                conn.inputStream.use { i -> cache.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
            }
            decodeSampled(cache)
        } else {
            val f = File(model)
            if (f.exists()) decodeSampled(f) else null
        }
        if (bmp != null) BitmapCache.mem.put(model, bmp)
        bmp
    } catch (e: Exception) {
        null
    }
}

@Composable
private fun rememberWallpaperBitmap(model: String?): Bitmap? {
    val ctx = LocalContext.current
    val key = model.orEmpty()
    var bmp by remember(key) { mutableStateOf(if (key.isNotBlank()) BitmapCache.mem.get(key) else null) }
    LaunchedEffect(key) {
        if (key.isBlank()) { bmp = null; return@LaunchedEffect }
        BitmapCache.mem.get(key)?.let { bmp = it; return@LaunchedEffect }
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { loadWallpaperBitmap(ctx, key) }
        if (loaded != null) bmp = loaded
    }
    return bmp
}

/**
 * Latar seluruh aplikasi. Galaxy = video/gambar bawaan; anime/custom = bitmap dengan lapisan
 * gelap + gradien kiri supaya teks tetap terbaca.
 */
@Composable
fun WallpaperBackground(animatedGalaxy: Boolean) {
    when (WallpaperStore.source) {
        "anime", "custom" -> {
            val model = if (WallpaperStore.source == "anime") WallpaperStore.animeUrl else WallpaperStore.customPath
            val bmp = rememberWallpaperBitmap(model)
            Box(Modifier.fillMaxSize().background(Color(0xFF070809))) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                val dark = 0.18f + (WallpaperStore.dim / 100f) * 0.62f
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dark)))
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xB3070809),
                            0.45f to Color(0x40070809),
                            1.0f to Color.Transparent,
                        ),
                    ),
                )
            }
        }
        else -> GalaxyBackground(animatedGalaxy)
    }
}
