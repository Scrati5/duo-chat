package com.duochat.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.duochat.app.data.AppSettings
import com.duochat.app.data.ThemeMode

@Composable
fun isDarkTheme(settings: AppSettings): Boolean = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private fun onColorFor(c: Color): Color = if (c.luminance() > 0.5f) Color(0xFF1C1B1F) else Color.White

fun schemeFromAccent(accent: Color, dark: Boolean): ColorScheme {
    return if (dark) {
        val primary = lerp(accent, Color.White, 0.35f)
        val surface = lerp(accent, Color(0xFF121212), 0.92f)
        darkColorScheme(
            primary = primary,
            onPrimary = onColorFor(primary),
            primaryContainer = lerp(accent, Color.Black, 0.45f),
            onPrimaryContainer = lerp(accent, Color.White, 0.85f),
            secondary = lerp(primary, Color.Gray, 0.4f),
            secondaryContainer = lerp(accent, Color(0xFF1C1B1F), 0.7f),
            onSecondaryContainer = lerp(accent, Color.White, 0.85f),
            background = surface,
            surface = surface,
            surfaceContainer = lerp(accent, Color(0xFF1E1E1E), 0.88f),
            surfaceContainerHigh = lerp(accent, Color(0xFF262626), 0.86f),
            surfaceTint = primary,
        )
    } else {
        val surface = lerp(accent, Color.White, 0.96f)
        lightColorScheme(
            primary = accent,
            onPrimary = onColorFor(accent),
            primaryContainer = lerp(accent, Color.White, 0.75f),
            onPrimaryContainer = lerp(accent, Color.Black, 0.6f),
            secondary = lerp(accent, Color.Gray, 0.4f),
            secondaryContainer = lerp(accent, Color.White, 0.85f),
            onSecondaryContainer = lerp(accent, Color.Black, 0.6f),
            background = surface,
            surface = surface,
            surfaceContainer = lerp(accent, Color.White, 0.9f),
            surfaceContainerHigh = lerp(accent, Color.White, 0.86f),
            surfaceTint = accent,
        )
    }
}

@Composable
fun DuoTheme(settings: AppSettings, dark: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var scheme = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        schemeFromAccent(Color(settings.accent), dark)
    }
    if (dark && settings.amoled) {
        scheme = scheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainer = Color(0xFF0E0E0E),
            surfaceContainerHigh = Color(0xFF161616),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

val fontFamilies: List<Pair<String, FontFamily>> = listOf(
    "Default" to FontFamily.Default,
    "Serif" to FontFamily.Serif,
    "Mono" to FontFamily.Monospace,
    "Cursive" to FontFamily.Cursive,
)

fun fontFamilyFor(index: Int): FontFamily = fontFamilies.getOrNull(index)?.second ?: FontFamily.Default

data class Wallpaper(val name: String, val light: List<Color>?, val dark: List<Color>?)

val wallpapers: List<Wallpaper> = listOf(
    Wallpaper("None", null, null),
    Wallpaper("Dawn", listOf(Color(0xFFFFE0D6), Color(0xFFFFF4E0)), listOf(Color(0xFF3A2320), Color(0xFF2A2418))),
    Wallpaper("Ocean", listOf(Color(0xFFD6ECFF), Color(0xFFE0FFF8)), listOf(Color(0xFF0D2236), Color(0xFF0D2A26))),
    Wallpaper("Forest", listOf(Color(0xFFDDF5D8), Color(0xFFF2F8E0)), listOf(Color(0xFF15281A), Color(0xFF22261A))),
    Wallpaper("Lavender", listOf(Color(0xFFEDE0FF), Color(0xFFFFE0F4)), listOf(Color(0xFF261A3A), Color(0xFF331A2C))),
    Wallpaper("Sunset", listOf(Color(0xFFFFD6E0), Color(0xFFFFE8C2)), listOf(Color(0xFF3A1A26), Color(0xFF3A2A14))),
    Wallpaper("Midnight", listOf(Color(0xFFCFD8E8), Color(0xFFE6E0F0)), listOf(Color(0xFF0A0F1E), Color(0xFF1A1030))),
)

fun wallpaperBrush(index: Int, dark: Boolean): Brush? {
    val wp = wallpapers.getOrNull(index) ?: return null
    val colors = (if (dark) wp.dark else wp.light) ?: return null
    return Brush.verticalGradient(colors)
}
