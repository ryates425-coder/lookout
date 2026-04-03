package com.lookoutbelow.tetris.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Teal = Color(0xFF26A69A)
private val Deep = Color(0xFF0D1117)
private val Panel = Color(0xFF161B22)

private val DarkColors =
    darkColorScheme(
        primary = Teal,
        onPrimary = Color.White,
        background = Deep,
        surface = Panel,
        onBackground = Color.White,
        onSurface = Color.White,
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF00796B),
        onPrimary = Color.White,
        background = Color(0xFFF5F5F5),
        surface = Color.White,
        onBackground = Color(0xFF212121),
        onSurface = Color(0xFF212121),
    )

@Composable
fun LookOutTetrisTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
