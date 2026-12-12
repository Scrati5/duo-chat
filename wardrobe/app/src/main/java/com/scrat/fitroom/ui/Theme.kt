package com.scrat.fitroom.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF15121A)
val Panel = Color(0xFF221C2A)
val Panel2 = Color(0xFF2E2638)
val Accent = Color(0xFFFF7A59)
val Accent2 = Color(0xFFB34AD8)
val TextDim = Color(0xFFB9AFC6)
val Good = Color(0xFF63D297)
val Warn = Color(0xFFFFC145)
val Bad = Color(0xFFFF5C6C)
val Loose = Color(0xFF6FB6FF)

@Composable
fun FitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = Color.White, secondary = Accent2, background = Bg, surface = Panel,
            surfaceVariant = Panel2, onSurface = Color.White, onBackground = Color.White, onSurfaceVariant = TextDim,
        ),
        content = content,
    )
}

fun noteColor(level: Int) = when (level) { -2 -> Bad; -1 -> Warn; 0 -> Good; 1 -> Loose; else -> Accent2 }
