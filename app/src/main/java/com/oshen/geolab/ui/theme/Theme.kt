package com.oshen.geolab.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val GeoLabColors = darkColorScheme(
    primary = Amber,
    onPrimary = Ink,
    primaryContainer = AmberDeep,
    onPrimaryContainer = Sand,
    secondary = Sand,
    onSecondary = Ink,
    background = Ink,
    onBackground = Sand,
    surface = Ink2,
    onSurface = Sand,
    surfaceVariant = Ink3,
    onSurfaceVariant = SandDim,
    outline = Line,
    error = Clay
)

@Composable
fun GeoLabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GeoLabColors,
        typography = GeoLabTypography,
        content = content
    )
}
