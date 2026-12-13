package com.example.geolens.ui.theme

import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Forest, onPrimary = Paper,
    primaryContainer = Color(0xFFD9E7D8), onPrimaryContainer = Forest,
    secondary = Shale, onSecondary = Paper,
    secondaryContainer = Sand, onSecondaryContainer = Ink,
    tertiary = AmberInk, onTertiary = Paper,
    tertiaryContainer = Color(0xFFF1DFC0), onTertiaryContainer = AmberInk,
    background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink,
    surfaceVariant = Quartz, onSurfaceVariant = Shale, surfaceTint = Forest,
    surfaceContainer = Quartz, surfaceContainerHigh = Sand, surfaceContainerLow = Color(0xFFF2EDDF),
    surfaceContainerLowest = Color(0xFFFFFBF1), surfaceContainerHighest = Color(0xFFE1D8C6),
    outline = Rule, outlineVariant = Color(0xFFCDC6B6),
    inverseSurface = Night, inverseOnSurface = Paper, inversePrimary = Lichen,
    error = Color(0xFF9A352C), onError = Color.White,
)

internal val DarkColors = darkColorScheme(
    primary = Lichen, onPrimary = Forest,
    primaryContainer = Forest, onPrimaryContainer = Lichen,
    secondary = Color(0xFFBCC9BD), onSecondary = Night,
    secondaryContainer = Color(0xFF36443B), onSecondaryContainer = Paper,
    tertiary = PaleAmber, onTertiary = Night,
    tertiaryContainer = Color(0xFF48311B), onTertiaryContainer = PaleAmber,
    background = Night, onBackground = Paper, surface = Night, onSurface = Paper,
    surfaceVariant = QuietNight, onSurfaceVariant = Color(0xFFC7CEC3), surfaceTint = Lichen,
    surfaceContainer = QuietNight, surfaceContainerHigh = Color(0xFF29382F),
    surfaceContainerLow = Color(0xFF1D2822), surfaceContainerLowest = Color(0xFF111A15),
    surfaceContainerHighest = Color(0xFF344138), outline = Color(0xFFA4B1A5),
    outlineVariant = Color(0xFF4D5F52),
    inverseSurface = Paper, inverseOnSurface = Ink, inversePrimary = Forest,
)
