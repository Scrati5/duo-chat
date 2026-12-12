package com.scrat.partnersincrime.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.scrat.partnersincrime.R

object Hud {
    val Bg = Color(0xFF0B0F14)
    val Panel = Color(0xE6101418)
    val PanelSolid = Color(0xFF14191F)
    val Stroke = Color(0x33FFFFFF)
    val Gold = Color(0xFFFFC93C)
    val Pink = Color(0xFFFF4F8B)
    val Green = Color(0xFF57D163)
    val Blue = Color(0xFF4AA8FF)
    val Route = Color(0xFFE040FB)
    val Text = Color(0xFFF2F2F2)
    val Dim = Color(0xFF9AA4AE)
    val Red = Color(0xFFFF5252)

    val Display = FontFamily(Font(R.font.anton))

    /** Heavy condensed caps with a hard drop shadow: the HUD look without any game's actual font. */
    fun display(size: Int, color: Color = Text) = TextStyle(
        fontFamily = Display, fontSize = size.sp, color = color, letterSpacing = 1.sp,
        shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(3f, 3f), 2f),
    )
    fun label(size: Int = 12, color: Color = Dim) = TextStyle(fontSize = size.sp, color = color, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
}

@Composable
fun PicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Hud.Gold, onPrimary = Color.Black,
            secondary = Hud.Pink, tertiary = Hud.Blue,
            background = Hud.Bg, surface = Hud.PanelSolid, surfaceVariant = Color(0xFF1C232B),
            onBackground = Hud.Text, onSurface = Hud.Text,
            surfaceContainer = Hud.PanelSolid, surfaceContainerHigh = Color(0xFF1A2027), surfaceContainerHighest = Color(0xFF222A33),
        ),
        content = content,
    )
}
