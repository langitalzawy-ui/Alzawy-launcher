package com.alzawy.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val scheme = darkColorScheme(
    background = Color(0xFF070809),
    surface = Color(0xFF101215),
    surfaceContainer = Color(0xFF171A1E),
    surfaceVariant = Color(0xFF20242A),
    onBackground = Color(0xFFF2F3F4),
    onSurface = Color(0xFFF2F3F4),
    onSurfaceVariant = Color(0xFF9299A2),
    outline = Color(0xFF30353C),
    primary = Color(0xFFC8CDD3),
    onPrimary = Color(0xFF070809),
    secondaryContainer = Color(0xFF20242A),
    onSecondaryContainer = Color(0xFFF2F3F4),
)

@Composable
fun AlzawyTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)
