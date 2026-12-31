package com.alzawy.launcher.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alzawy.launcher.R

val Ink = Color(0xFFF2F3F4)
val Muted = Color(0xFF9299A2)
val Silver = Color(0xFFC8CDD3)
val Crimson = Color(0xFFB3434A) // aksen redup untuk error

// Aksen gradien modern (dipakai Sidebar, tombol utama, progress).
val DuskViolet = Color(0xFF7668F6)
val Sakura = Color(0xFFD65BA8)
val MintAccent = Color(0xFF5EEAD4)

/** Smoked glass: permukaan grafit semi-transparan dengan tepi tipis dan highlight halus. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(14.dp)): Modifier = this
    .clip(shape)
    .background(Color(0x990B0C0E))
    .border(1.dp, Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x0FFFFFFF), Color(0x26FFFFFF))), shape)

@Composable
fun ScreenTitle(text: String) = Text(text, style = TextStyle(fontFamily = Michroma, fontSize = 22.sp, letterSpacing = 3.sp, color = Ink))

/**
 * Latar black hole. Gambar diam selalu ada (juga sebagai poster sebelum video siap); video hanya dipasang kalau
 * animasi dinyalakan, jadi kalau dimatikan tidak ada decoder yang berjalan sama sekali.
 */
@Composable
fun GalaxyBackground(animated: Boolean) {
    Box(Modifier.fillMaxSize().background(Color(0xFF070809))) {
        Image(painterResource(R.drawable.bg_galaxy_still), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (animated) VideoLayer()
        // gelapkan sisi kiri supaya teks tetap terbaca
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.0f to Color(0x99070809), 0.45f to Color(0x33070809), 1.0f to Color.Transparent)))
    }
}

@Composable
private fun VideoLayer() {
    val ctx = LocalContext.current
    val view = remember { LoopingVideoView(ctx, R.raw.bg_galaxy) }
    DisposableEffect(Unit) {
        val lc = (ctx as ComponentActivity).lifecycle
        val o = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> view.pausePlayback()
                Lifecycle.Event.ON_RESUME -> view.resumePlayback()
                else -> {}
            }
        }
        lc.addObserver(o)
        onDispose { lc.removeObserver(o) }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
}
