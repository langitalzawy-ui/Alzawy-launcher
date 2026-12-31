package com.alzawy.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class DropOption(val id: String, val label: String)

/** Tombol utama/sekunder dengan bahasa visual yang sama di seluruh aplikasi. */
@Composable
fun AlzawyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    danger: Boolean = false,
    icon: Ic? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    val content = when {
        !enabled -> Muted
        primary -> Color.White
        danger -> Color(0xFFFF8A93)
        else -> Ink
    }
    Row(
        modifier
            .clip(shape)
            .then(
                when {
                    primary && enabled -> Modifier.background(
                        Brush.horizontalGradient(listOf(DuskViolet, Sakura)),
                    )
                    danger -> Modifier.background(Color(0x33B3434A))
                    else -> Modifier.background(Color(0x1FFFFFFF))
                },
            )
            .border(1.dp, if (primary && enabled) Color(0x55FFFFFF) else Color(0x2EFFFFFF), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon24(icon, content, 18.dp)
        Text(
            text,
            Modifier.padding(start = if (icon != null) 10.dp else 0.dp),
            fontSize = 16.sp,
            color = content,
            maxLines = 1,
        )
    }
}

/** Dropdown sederhana bergaya glass; menu memakai warna surface gelap dari tema. */
@Composable
fun AlzawyDropdown(
    label: String,
    value: String,
    options: List<DropOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emptyText: String = "Belum ada pilihan",
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 13.sp, color = Muted)
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(11.dp))
                    .clickable(enabled = enabled && options.isNotEmpty()) { open = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    value.ifBlank { if (options.isEmpty()) emptyText else "Pilih…" },
                    Modifier.weight(1f),
                    fontSize = 16.sp,
                    color = if (value.isBlank()) Muted else Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon24(Ic.Right, Muted, 15.dp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o.label, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = { onSelect(o.id); open = false },
                    )
                }
            }
        }
    }
}

/** Baris info kecil dengan titik status. */
@Composable
fun StatusLine(label: String, value: String, ok: Boolean? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, color = Muted)
        if (ok != null) {
            Box(
                Modifier.padding(end = 8.dp).size(7.dp)
                    .background(if (ok) Silver else Crimson, RoundedCornerShape(50)),
            )
        }
        Text(value, fontSize = 14.sp, color = Ink, maxLines = 1)
    }
}
