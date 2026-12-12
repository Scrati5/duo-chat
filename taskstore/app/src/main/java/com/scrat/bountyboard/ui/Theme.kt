package com.scrat.bountyboard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object C {
    val Bg = Color(0xFF0E1220)
    val Panel = Color(0xFF171D33)
    val Panel2 = Color(0xFF1F2742)
    val Line = Color(0xFF2B3557)
    val Text = Color(0xFFEDEFF7)
    val Dim = Color(0xFF9AA3C0)
    val Gold = Color(0xFFFFC93C)
    val GoldDeep = Color(0xFFE8A317)
    val Green = Color(0xFF4ADE80)
    val Red = Color(0xFFFF6B6B)
    val Blue = Color(0xFF60A5FA)
    val Purple = Color(0xFFA78BFA)
    val wallet = Brush.linearGradient(listOf(Color(0xFF3B2F7A), Color(0xFF1E3A8A), Color(0xFF0F766E)))
    val gold = Brush.linearGradient(listOf(Gold, GoldDeep))
}

@Composable
fun BountyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Gold, onPrimary = Color(0xFF1A1300), secondary = C.Purple, background = C.Bg, onBackground = C.Text,
            surface = C.Panel, onSurface = C.Text, surfaceVariant = C.Panel2, onSurfaceVariant = C.Dim, outline = C.Line,
            surfaceContainer = C.Panel, surfaceContainerHigh = C.Panel2, surfaceContainerHighest = C.Panel2, error = C.Red,
        ),
        content = content,
    )
}

/** Emulator self-test: which screen the demo should open on. */
object DemoHooks { @Volatile var screen: String? = null }
