package com.alzawy.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Ic { Home, Box, Grid, Download, Java, Gauge, Server, Sliders, User, Left, Right, Play, Clock, Pulse, Search, Check, Close, Image, Folder, Trash }

/** Satu set ikon garis (grid 24, tebal sama) supaya konsisten; digambar dengan Canvas, tanpa dependensi ikon. */
@Composable
fun Icon24(kind: Ic, tint: Color, boxSize: Dp = 22.dp) {
    Canvas(Modifier.size(boxSize)) {
        val k = size.minDimension / 24f
        val st = Stroke(width = 1.7f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun o(x: Float, y: Float) = Offset(x * k, y * k)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, o(x1, y1), o(x2, y2), strokeWidth = st.width, cap = StrokeCap.Round)
        fun poly(vararg p: Pair<Float, Float>, closed: Boolean = false) {
            val path = Path().apply {
                moveTo(p[0].first * k, p[0].second * k)
                for (i in 1 until p.size) lineTo(p[i].first * k, p[i].second * k)
                if (closed) close()
            }
            drawPath(path, tint, style = st)
        }
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float) = drawRoundRect(tint, o(x, y), Size(w * k, h * k), CornerRadius(r * k), style = st)
        when (kind) {
            Ic.Home -> { poly(4f to 11f, 12f to 4f, 20f to 11f); poly(6f to 10f, 6f to 20f, 18f to 20f, 18f to 10f); poly(10f to 20f, 10f to 14f, 14f to 14f, 14f to 20f) }
            Ic.Box -> { poly(12f to 3f, 20f to 7.5f, 20f to 16.5f, 12f to 21f, 4f to 16.5f, 4f to 7.5f, closed = true); poly(4f to 7.5f, 12f to 12f, 20f to 7.5f); line(12f, 12f, 12f, 21f) }
            Ic.Grid -> { box(4f, 4f, 7f, 7f, 1.6f); box(13f, 4f, 7f, 7f, 1.6f); box(4f, 13f, 7f, 7f, 1.6f); box(13f, 13f, 7f, 7f, 1.6f) }
            Ic.Download -> { line(12f, 4f, 12f, 15f); poly(7.5f to 10.5f, 12f to 15f, 16.5f to 10.5f); line(5f, 19.5f, 19f, 19.5f) }
            Ic.Java -> { box(5f, 9f, 11f, 10f, 2.5f); poly(16f to 11f, 19f to 11f, 19f to 15f, 16f to 15f); line(8.5f, 4f, 8.5f, 6.5f); line(12f, 4f, 12f, 6.5f) }
            Ic.Gauge -> { line(6f, 19f, 6f, 13f); line(12f, 19f, 12f, 5f); line(18f, 19f, 18f, 9f) }
            Ic.Server -> { box(4f, 4f, 16f, 6f, 2f); box(4f, 14f, 16f, 6f, 2f); drawCircle(tint, 0.9f * k, o(8f, 7f)); drawCircle(tint, 0.9f * k, o(8f, 17f)) }
            Ic.Sliders -> {
                line(4f, 8f, 6.6f, 8f); line(11.4f, 8f, 20f, 8f); drawCircle(tint, 2.4f * k, o(9f, 8f), style = st)
                line(4f, 16f, 12.6f, 16f); line(17.4f, 16f, 20f, 16f); drawCircle(tint, 2.4f * k, o(15f, 16f), style = st)
            }
            Ic.User -> {
                drawCircle(tint, 3.6f * k, o(12f, 8.5f), style = st)
                val p = Path().apply {
                    moveTo(5f * k, 20f * k); cubicTo(5f * k, 15.5f * k, 8f * k, 14f * k, 12f * k, 14f * k)
                    cubicTo(16f * k, 14f * k, 19f * k, 15.5f * k, 19f * k, 20f * k)
                }
                drawPath(p, tint, style = st)
            }
            Ic.Left -> poly(14.5f to 6f, 9f to 12f, 14.5f to 18f)
            Ic.Right -> poly(9.5f to 6f, 15f to 12f, 9.5f to 18f)
            Ic.Play -> drawPath(Path().apply { moveTo(8f * k, 5f * k); lineTo(19f * k, 12f * k); lineTo(8f * k, 19f * k); close() }, tint)
            Ic.Clock -> { drawCircle(tint, 8.5f * k, o(12f, 12f), style = st); poly(12f to 7f, 12f to 12f, 15.5f to 14f) }
            Ic.Pulse -> poly(3f to 12f, 8f to 12f, 10.5f to 5f, 13.5f to 19f, 16f to 12f, 21f to 12f)
            Ic.Search -> { drawCircle(tint, 6.6f * k, o(10.4f, 10.4f), style = st); line(15.3f, 15.3f, 20.2f, 20.2f) }
            Ic.Check -> poly(5f to 12.6f, 10.1f to 17.4f, 19.2f to 6.8f)
            Ic.Close -> { line(6.5f, 6.5f, 17.5f, 17.5f); line(17.5f, 6.5f, 6.5f, 17.5f) }
            Ic.Image -> {
                box(4f, 5f, 16f, 14f, 2.2f)
                drawCircle(tint, 1.7f * k, o(9f, 10f))
                poly(5.5f to 17f, 10f to 12.5f, 13.2f to 15.7f, 15.2f to 13.8f, 18.5f to 17f)
            }
            Ic.Folder -> poly(3f to 7f, 9f to 7f, 11f to 9f, 21f to 9f, 21f to 19f, 3f to 19f, closed = true)
            Ic.Trash -> {
                poly(4f to 7f, 20f to 7f)
                poly(9f to 7f, 9f to 4f, 15f to 4f, 15f to 7f)
                box(6f, 7f, 12f, 13f, 2f)
                line(10f, 11f, 10f, 16f); line(14f, 11f, 14f, 16f)
            }
        }
    }
}
