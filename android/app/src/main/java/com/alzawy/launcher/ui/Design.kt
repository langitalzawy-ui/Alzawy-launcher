package com.alzawy.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alzawy.launcher.R

val Ink = Color(0xFFF2F3F4)
val Muted = Color(0xFF9299A2)
val Silver = Color(0xFFC8CDD3)
val Crimson = Color(0xFFB3434A) // aksen redup untuk error

/** Smoked glass: permukaan grafit semi-transparan, tepi tipis dengan highlight bevel di sudut kiri atas. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(14.dp)): Modifier = this
    .clip(shape)
    .background(Color(0x990B0C0E))
    .border(1.dp, Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x0FFFFFFF), Color(0x26FFFFFF))), shape)

// Cincin cakram akresi: transparan di dalam, terang di tepi dalam, memudar ke luar.
private fun diskBrush(c: Offset, outer: Float) = Brush.radialGradient(
    colorStops = arrayOf(
        0.00f to Color.Transparent, 0.47f to Color.Transparent,
        0.52f to Color(0xF2F2F3F4), 0.66f to Color(0x99C8CDD3),
        0.85f to Color(0x33C8CDD3), 1.00f to Color.Transparent,
    ),
    center = c, radius = outer,
)

private fun DrawScope.disk(c: Offset, r: Float) {
    val outer = r * 2.7f
    withTransform({ scale(1f, 0.2f, pivot = c) }) { drawCircle(diskBrush(c, outer), radius = outer, center = c) }
}

/** Black hole digambar dengan kode: tanpa aset, tanpa masalah lisensi, statis supaya hemat baterai. */
@Composable
fun BlackHoleBackground() {
    Canvas(Modifier.fillMaxSize().background(Color(0xFF070809))) {
        val c = Offset(size.width * 0.72f, size.height * 0.5f)
        val r = size.minDimension * 0.19f
        // cahaya samar di sekitar
        drawCircle(Brush.radialGradient(listOf(Color(0x2EC8CDD3), Color.Transparent), c, r * 5f), radius = r * 5f, center = c)
        // lensing: bayangan sisi belakang cakram melengkung di atas dan bawah lubang
        withTransform({ scale(1f, 1.0f, pivot = c) }) {
            drawCircle(
                Brush.radialGradient(0.80f to Color.Transparent, 0.90f to Color(0x66C8CDD3), 1.0f to Color.Transparent, center = c, radius = r * 1.7f),
                radius = r * 1.7f, center = c,
            )
        }
        clipRect(bottom = c.y) { disk(c, r) }           // cakram sisi belakang
        drawCircle(Color.Black, radius = r, center = c) // horizon peristiwa
        drawCircle(Brush.sweepGradient(listOf(Color(0xFFF2F3F4), Color(0x66C8CDD3), Color(0xFFF2F3F4)), c), radius = r * 1.015f, center = c, style = Stroke(r * 0.02f)) // cincin foton
        clipRect(top = c.y) { disk(c, r) }              // cakram sisi depan melintasi lubang
        // gelapkan sisi kiri supaya teks tetap terbaca
        drawRect(Brush.horizontalGradient(0.0f to Color(0xE6070809), 0.55f to Color(0x66070809), 1.0f to Color.Transparent))
    }
}

@Composable
fun ScreenTitle(text: String) = Text(text, style = TextStyle(fontFamily = Michroma, fontSize = 22.sp, letterSpacing = 3.sp, color = Ink))

/** Video galaksi hitam-putih; Canvas black hole di bawahnya jadi cadangan kalau video belum siap/gagal. Pause saat aplikasi di latar belakang. */
@Composable
fun GalaxyBackground() {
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
    Box(Modifier.fillMaxSize()) {
        BlackHoleBackground()
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        // gelapkan sisi kiri supaya teks tetap terbaca
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.0f to Color(0x99070809), 0.45f to Color(0x33070809), 1.0f to Color.Transparent)))
    }
}
