package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val PanelShape = RoundedCornerShape(20.dp)
val ControlShape = RoundedCornerShape(14.dp)

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Ic? = null,
) {
    val shape = ControlShape
    val background = if (enabled) {
        Brush.horizontalGradient(listOf(Color(0xFF7668F6), Color(0xFFD65BA8)))
    } else {
        SolidColor(Color(0x24FFFFFF))
    }
    Row(
        modifier
            .clip(shape)
            .background(background, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon24(icon, if (enabled) Color.White else Muted, 18.dp)
        Text(
            text,
            Modifier.padding(start = if (icon != null) 9.dp else 0.dp),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) Color.White else Muted,
            maxLines = 1,
        )
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Ic? = null,
    danger: Boolean = false,
) {
    val content = when {
        !enabled -> Muted
        danger -> Color(0xFFFF8A93)
        else -> Ink
    }
    Row(
        modifier
            .clip(ControlShape)
            .background(Color(0x12FFFFFF))
            .border(1.dp, Color(0x26FFFFFF), ControlShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon24(icon, content, 17.dp)
        Text(
            text,
            Modifier.padding(start = if (icon != null) 8.dp else 0.dp),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(if (selected) Color(0xFFF4F5FF) else Color(0x14FFFFFF))
            .border(1.dp, if (selected) Color(0xFFF4F5FF) else Color(0x24FFFFFF), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color(0xFF11131F) else Muted,
            maxLines = 1,
        )
    }
}

@Composable
fun TypeBadge(type: String, modifier: Modifier = Modifier) {
    val (label, color) = when (type) {
        "release" -> "RILIS" to MintAccent
        "snapshot" -> "SNAPSHOT" to Color(0xFF8EC5FF)
        "old_beta" -> "BETA KLASIK" to Color(0xFFF6C177)
        "old_alpha" -> "ALPHA KLASIK" to Sakura
        else -> type.uppercase() to Silver
    }
    Box(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.34f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
    }
}

@Composable
fun ThinProgress(progress: Float, modifier: Modifier = Modifier) {
    val p = progress.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(CircleShape)
            .background(Color(0x1FFFFFFF)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(p)
                .background(Brush.horizontalGradient(listOf(DuskViolet, Sakura, MintAccent))),
        )
    }
}

@Composable
fun StatusDot(ok: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (ok) MintAccent else Color(0xFFFF7A85)),
    )
}
