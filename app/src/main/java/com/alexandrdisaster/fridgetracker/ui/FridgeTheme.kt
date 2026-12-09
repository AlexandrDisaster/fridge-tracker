package com.alexandrdisaster.fridgetracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

private val CookbookLight = lightColorScheme(
    primary = Color(0xFF526C59),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE8D9),
    onPrimaryContainer = Color(0xFF1D3524),
    secondary = Color(0xFFB85F45),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFFAA7A20),
    background = Color(0xFFF6F0E4),
    onBackground = Color(0xFF292D27),
    surface = Color(0xFFFFFCF5),
    onSurface = Color(0xFF292D27),
    surfaceVariant = Color(0xFFEAE5D8),
    onSurfaceVariant = Color(0xFF565B53),
)

private val CookbookDark = darkColorScheme(
    primary = Color(0xFFB6D0B5),
    onPrimary = Color(0xFF203627),
    primaryContainer = Color(0xFF3A5540),
    onPrimaryContainer = Color(0xFFD5E9D2),
    secondary = Color(0xFFFFB59D),
    onSecondary = Color(0xFF5B2111),
    tertiary = Color(0xFFE7C16E),
    background = Color(0xFF191D19),
    onBackground = Color(0xFFE3E3D9),
    surface = Color(0xFF222722),
    onSurface = Color(0xFFE3E3D9),
    surfaceVariant = Color(0xFF414740),
    onSurfaceVariant = Color(0xFFC1C8BE),
)

@Composable
fun FridgeTheme(content: @Composable () -> Unit) {
    val base = Typography()
    val type = base.copy(
        displaySmall = base.displaySmall.copy(fontFamily = FontFamily.Serif),
        headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif),
        headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.Serif),
        headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.Serif),
        titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif),
        titleMedium = base.titleMedium.copy(fontFamily = FontFamily.Serif),
    )
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) CookbookDark else CookbookLight,
        typography = type,
        content = content,
    )
}
