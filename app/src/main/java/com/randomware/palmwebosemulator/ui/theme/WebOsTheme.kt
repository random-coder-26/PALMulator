package com.randomware.palmwebosemulator.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.randomware.palmwebosemulator.core.profile.WebOsProfile

@Composable
fun PalmulatorTheme(
    profile: WebOsProfile,
    content: @Composable () -> Unit,
) {
    val colorScheme = darkColorScheme(
        primary = profile.accentColor,
        secondary = profile.secondaryAccent,
        background = Color(0xFF0A0D12),
        surface = Color(0xFF141A22),
        surfaceVariant = Color(0xFF1E2733),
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
