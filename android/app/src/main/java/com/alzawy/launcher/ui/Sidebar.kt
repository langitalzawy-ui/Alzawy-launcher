package com.alzawy.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alzawy.launcher.R
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

private class NavItem(val route: String, val label: String, val icon: Ic)

// Dikelompokkan seperti referensi: utama, sistem, pengaturan. Akun ada di baris pengguna paling bawah.
private val groups = listOf(
    listOf(NavItem("dashboard", "Beranda", Ic.Home), NavItem("instances", "Instance", Ic.Box), NavItem("mods", "Mod & Modpack", Ic.Grid), NavItem("downloads", "Unduhan", Ic.Download)),
    listOf(NavItem("runtime", "Java", Ic.Java), NavItem("performance", "Performa", Ic.Gauge), NavItem("servers", "Server", Ic.Server)),
    listOf(NavItem("settings", "Pengaturan", Ic.Sliders)),
)
private val allItems = groups.flatten()

// Tinggi tetap di luar daftar: baris logo 44 + 3 pembatas (masing-masing 11) + baris pengguna 48
private val FIXED_DP = 44.dp + 33.dp + 48.dp

/**
 * Panel menu. expanded=false: rel ikon sempit (default, selalu ada). expanded=true: panel berlabel yang dipakai
 * sebagai overlay di atas konten. Lebar dipasang pada isi (bukan kolom luar) supaya area aman layar kiri tidak memakan ruang teks.
 * Tinggi baris menyesuaikan layar, jadi daftar tidak perlu di-scroll (scroll akan bentrok dengan geser lensa).
 */
@Composable
fun SidebarPanel(current: String, expanded: Boolean, onToggle: () -> Unit, onSelect: (String) -> Unit) {
    Column(
        Modifier.fillMaxHeight().background(Color(if (expanded) 0xF20A0B0D else 0xD90A0B0D))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
    ) {
        BoxWithConstraints(Modifier.width(if (expanded) 216.dp else 68.dp).fillMaxHeight()) {
            val rowH = ((maxHeight - FIXED_DP) / allItems.size).coerceIn(28.dp, 42.dp)
            Column(Modifier.fillMaxSize()) {
                LogoRow(expanded, onToggle)
                NavList(current, expanded, rowH, onSelect, Modifier.weight(1f))
                UserRow(expanded, current == "accounts") { onSelect("accounts") }
            }
        }
    }
}

@Composable
private fun LogoRow(expanded: Boolean, onToggle: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onToggle).padding(horizontal = if (expanded) 16.dp else 0.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
) {
    Image(painterResource(R.drawable.logo_mark), null, Modifier.size(30.dp).clip(CircleShape))
    if (expanded) {
        Text("ALZAWY", Modifier.padding(start = 10.dp).weight(1f), maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Michroma, fontSize = 12.sp, letterSpacing = 3.sp, color = Ink))
        Icon24(Ic.Left, Muted, 18.dp)
    } else {
        Icon24(Ic.Right, Muted, 12.dp)
    }
}

/**
 * Daftar menu dengan efek lensa kaca: tekan lalu geser (jari atau mouse), lensa mengikuti dengan pegas dan
 * membesarkan ikon di bawahnya; lepas untuk memilih item terdekat. Ketukan singkat juga memilih item.
 * Item asli dipotong di bawah lensa supaya isi lensa hanya satu lapis (tidak kembar). Posisi dan ukuran lensa
 * hanya dibaca di fase layout/gambar, jadi menggeser jari tidak memicu komposisi ulang.
 */
@Composable
private fun NavList(current: String, expanded: Boolean, rowH: Dp, onSelect: (String) -> Unit, modifier: Modifier) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val tops = remember { mutableStateMapOf<String, Float>() } // route -> posisi atas baris (px) di dalam daftar
    var listW by remember { mutableIntStateOf(0) }
    var listH by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf(false) }
    val fingerY = remember { mutableFloatStateOf(0f) }
    var anchor by remember { mutableStateOf<String?>(null) }
    val rowPx = with(density) { rowH.toPx() }
    val curState by rememberUpdatedState(current)
    val selectState by rememberUpdatedState(onSelect)

    fun centerOf(route: String) = (tops[route] ?: 0f) + rowPx / 2f
    fun nearest(y: Float) = allItems.minByOrNull { abs(centerOf(it.route) - y) }!!.route

    val lensY = remember { Animatable(0f) }
    LaunchedEffect(rowPx) {
        snapshotFlow {
            if (pressed) fingerY.floatValue.coerceIn(centerOf(allItems.first().route), centerOf(allItems.last().route))
            else centerOf(anchor ?: curState)
        }.collectLatest { lensY.animateTo(it, spring(0.8f, 450f)) }
    }
    val grow = animateFloatAsState(if (pressed) 1f else 0f, spring(0.7f, 500f), label = "lensGrow")
    val lensVisible by remember { derivedStateOf { grow.value > 0.01f } }

    Box(
        modifier.fillMaxWidth().pointerInput(rowPx) {
            awaitEachGesture {
                val down = awaitFirstDown()
                pressed = true
                fingerY.floatValue = down.position.y
                var hover = nearest(down.position.y)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    fingerY.floatValue = c.position.y
                    val n = nearest(c.position.y)
                    if (n != hover) { hover = n; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    c.consume()
                }
                pressed = false
                anchor = hover
                if (hover != curState) selectState(hover)
            }
        },
    ) {
        ItemsColumn(
            current, expanded, rowH, bright = false, onPos = { r, y -> tops[r] = y },
            modifier = Modifier.onGloballyPositioned { listW = it.size.width; listH = it.size.height }.drawWithContent {
                val g = grow.value
                if (g > 0.01f) {
                    val w = size.width - 4.dp.toPx() + 8.dp.toPx() * g
                    val h = rowPx + 10.dp.toPx() * g
                    val l = 2.dp.toPx()
                    val t = lensY.value - h / 2f
                    val cut = Path().apply { addRoundRect(RoundRect(l, t, l + w, t + h, CornerRadius(h / 2f))) }
                    clipPath(cut, ClipOp.Difference) { this@drawWithContent.drawContent() }
                } else drawContent()
            },
        )
        if (lensVisible && listW > 0) Lens(lensY.asState(), grow, listW, listH, rowPx, current, expanded, rowH)
    }
}

@Composable
private fun ItemsColumn(current: String, expanded: Boolean, rowH: Dp, bright: Boolean, onPos: ((String, Float) -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier) {
        groups.forEach { g ->
            Box(Modifier.padding(horizontal = 18.dp, vertical = 5.dp).fillMaxWidth().height(1.dp).background(if (bright) Color.Transparent else Color(0x1FFFFFFF)))
            g.forEach { ItemRow(it, it.route == current, expanded, rowH, bright, onPos) }
        }
    }
}

@Composable
private fun ItemRow(item: NavItem, selected: Boolean, expanded: Boolean, rowH: Dp, bright: Boolean, onPos: ((String, Float) -> Unit)?) {
    val tint = if (bright || selected) Ink else Muted
    Box(Modifier.fillMaxWidth().height(rowH).onGloballyPositioned { onPos?.invoke(item.route, it.positionInParent().y) }) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 1.dp).fillMaxSize().clip(RoundedCornerShape(9.dp))
                .background(if (selected && !bright) Color(0x24FFFFFF) else Color.Transparent)
                .padding(horizontal = if (expanded) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        ) {
            Icon24(item.icon, tint, 20.dp)
            if (expanded) Text(item.label, Modifier.padding(start = 12.dp), maxLines = 1, softWrap = false, fontSize = 15.sp, color = tint)
        }
        if (selected && !bright) Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(16.dp).background(Ink, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)))
    }
}

/** Lensa kaca monokrom: kapsul bening dengan tepi terang; isinya salinan daftar yang diperbesar dan sejajar dengan aslinya. */
@Composable
private fun Lens(lensY: State<Float>, grow: State<Float>, listW: Int, listH: Int, rowPx: Float, current: String, expanded: Boolean, rowH: Dp) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        Modifier
            .layout { measurable, _ ->
                val g = grow.value
                val w = (listW - 4.dp.toPx() + 8.dp.toPx() * g).roundToInt()
                val h = (rowPx + 10.dp.toPx() * g).roundToInt()
                val p = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { p.place(2.dp.roundToPx(), (lensY.value - h / 2f).roundToInt()) }
            }
            .graphicsLayer { alpha = grow.value.coerceIn(0f, 1f) }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x12FFFFFF))))
            .border(1.4.dp, Brush.linearGradient(listOf(Color(0xCCFFFFFF), Color(0x33FFFFFF), Color(0x99FFFFFF))), shape),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { val sc = 1f + 0.16f * grow.value; scaleX = sc; scaleY = sc }) {
            ItemsColumn(
                current, expanded, rowH, bright = true, onPos = null,
                // Penempatan manual: requiredSize/offset memusatkan isi yang lebih besar dari lensa sehingga ikon tidak sejajar.
                modifier = Modifier.layout { m, _ ->
                    val g = grow.value
                    val w = (listW - 4.dp.toPx() + 8.dp.toPx() * g).roundToInt()
                    val h = (rowPx + 10.dp.toPx() * g).roundToInt()
                    val p = m.measure(Constraints.fixed(listW, listH))
                    layout(w, h) { p.place(-2.dp.roundToPx(), -(lensY.value - h / 2f).roundToInt()) }
                },
            )
        }
    }
}

@Composable
private fun UserRow(expanded: Boolean, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) Color(0x24FFFFFF) else Color(0x0DFFFFFF)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Box(Modifier.size(32.dp).background(Color(0x26FFFFFF), CircleShape), contentAlignment = Alignment.Center) { Icon24(Ic.User, Muted, 18.dp) }
        if (expanded) {
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text("Guest", fontSize = 15.sp, color = Ink, maxLines = 1)
                Text("Masuk untuk akun", fontSize = 12.sp, color = Muted, maxLines = 1)
            }
            Icon24(Ic.Right, Muted, 16.dp)
        }
    }
}
