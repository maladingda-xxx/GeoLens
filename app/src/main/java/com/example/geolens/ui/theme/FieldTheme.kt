package com.example.geolens.ui.theme

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalReducedMotion = staticCompositionLocalOf { false }

object FieldSpace {
    val compact = 8.dp
    val gap = 16.dp
    val gutter = 18.dp
    val section = 32.dp
    val touchTarget = 48.dp
}

@Composable
fun FieldTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemReduced = Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()
    CompositionLocalProvider(LocalReducedMotion provides (reduceMotion || systemReduced)) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = Shapes(
                small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp),
            ),
            typography = FieldTypography,
            content = content,
        )
    }
}
