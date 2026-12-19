package com.velo.wear.theme

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val VeloWearColorScheme = ColorScheme(
    primary = YuzuPrimary,
    onPrimary = YuzuOnPrimary,
    background = OledBlack,
    onBackground = TimeWhite,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    onSurface = TimeWhite,
    onSurfaceVariant = OnSurfaceVariant
)

@Composable
fun VeloWearTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VeloWearColorScheme,
        content = content
    )
}
