package com.scrat.lovequests.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Rose = Color(0xFFE8506E)
val RoseDeep = Color(0xFFC2185B)
val Cream = Color(0xFFFFF6F3)
val Ink = Color(0xFF33202A)
val Muted = Color(0xFF8A6F78)
val Leaf = Color(0xFF4CAF50)
val CardBg = Color.White

@Composable
fun LoveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Rose,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFD9E0),
            onPrimaryContainer = Color(0xFF3F0016),
            secondary = Color(0xFF8E6CEF),
            secondaryContainer = Color(0xFFEDE5FF),
            background = Cream,
            onBackground = Ink,
            surface = Cream,
            onSurface = Ink,
            surfaceVariant = Color(0xFFF6E7EA),
            onSurfaceVariant = Muted,
            surfaceContainer = Color(0xFFFFEEF0),
            outline = Color(0xFFD9BFC6),
        ),
        content = content,
    )
}
