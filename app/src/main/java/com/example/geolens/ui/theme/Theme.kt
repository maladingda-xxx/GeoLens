package com.example.geolens.ui.theme

import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Forest, onPrimary = Paper,
    primaryContainer = Color(0xFFDDF3EB), onPrimaryContainer = Forest,
    secondary = Shale, onSecondary = Paper,
    secondaryContainer = Sand, onSecondaryContainer = Ink,
    tertiary = AmberInk, onTertiary = Paper,
    tertiaryContainer = Color(0xFFFFF0D9), onTertiaryContainer = AmberInk,
    background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink,
    surfaceVariant = Quartz, onSurfaceVariant = Shale, surfaceTint = Forest,
    surfaceContainer = Quartz, surfaceContainerHigh = Sand, surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFDDE1E6),
    outline = Rule, outlineVariant = Color(0xFFDADDE2),
    inverseSurface = Night, inverseOnSurface = Paper, inversePrimary = Lichen,
    error = Color(0xFFB3312A), onError = Color.White,
)

internal val DarkColors = darkColorScheme(
    primary = Lichen, onPrimary = Night,
    primaryContainer = Color(0xFF19382E), onPrimaryContainer = Lichen,
    secondary = Color(0xFFC4C9D0), onSecondary = Night,
    secondaryContainer = Color(0xFF303638), onSecondaryContainer = Paper,
    tertiary = PaleAmber, onTertiary = Night,
    tertiaryContainer = Color(0xFF523720), onTertiaryContainer = PaleAmber,
    background = Night, onBackground = Paper, surface = Night, onSurface = Paper,
    surfaceVariant = QuietNight, onSurfaceVariant = Color(0xFFCCD0D5), surfaceTint = Lichen,
    surfaceContainer = QuietNight, surfaceContainerHigh = Color(0xFF292A30),
    surfaceContainerLow = Color(0xFF17181A), surfaceContainerLowest = Color(0xFF0B0C0F),
    surfaceContainerHighest = Color(0xFF393A40), outline = Color(0xFF989AA2),
    outlineVariant = Color(0xFF383A3F),
    inverseSurface = Paper, inverseOnSurface = Ink, inversePrimary = Forest,
)
