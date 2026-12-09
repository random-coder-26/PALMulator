package com.randomware.palmwebosemulator.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun PalmulatorTheme(
    accentColor: Color,
    content: @Composable () -> Unit,
) {
    val colorScheme = darkColorScheme(
        primary = accentColor,
        secondary = Color(0xFF4CC9F0),
        background = Color(0xFF070A0F),
        surface = Color(0xFF10161E),
        surfaceVariant = Color(0xFF1A2330),
        onPrimary = Color.White,
        onSecondary = Color.Black,
        onBackground = Color(0xFFF0F4F8),
        onSurface = Color(0xFFF0F4F8),
        onSurfaceVariant = Color(0xFFAAB8C5),
    )

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
