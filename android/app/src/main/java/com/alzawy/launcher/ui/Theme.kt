package com.alzawy.launcher.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.alzawy.launcher.R

val Michroma = FontFamily(Font(R.font.michroma)) // judul dan wordmark
val Rajdhani = FontFamily(Font(R.font.rajdhani_medium)) // teks antarmuka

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
)

private fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun AlzawyTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = Typography().withFont(Rajdhani)) {
    // tanpa ini teks di luar Surface berwarna hitam di atas latar gelap
    CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
}
