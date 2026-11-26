package com.duochat.app.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val amoled: Boolean = false,
    val accent: Long = 0xFF6750A4,
    val myBubble: Long = 0xFF6750A4,
    val myText: Long = 0xFFFFFFFF,
    val theirBubble: Long = 0xFFE8DEF8,
    val theirText: Long = 0xFF1D1B20,
    val fontScale: Float = 1f,
    val fontFamily: Int = 0,
    val bubbleRadius: Int = 20,
    val wallpaper: Int = 0,
    val showTimestamps: Boolean = true,
    val enterToSend: Boolean = false,
    val imageQuality: Int = 85,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val amoled = booleanPreferencesKey("amoled")
        val accent = longPreferencesKey("accent")
        val myBubble = longPreferencesKey("my_bubble")
        val myText = longPreferencesKey("my_text")
        val theirBubble = longPreferencesKey("their_bubble")
        val theirText = longPreferencesKey("their_text")
        val fontScale = floatPreferencesKey("font_scale")
        val fontFamily = intPreferencesKey("font_family")
        val radius = intPreferencesKey("bubble_radius")
        val wallpaper = intPreferencesKey("wallpaper")
        val timestamps = booleanPreferencesKey("timestamps")
        val enterToSend = booleanPreferencesKey("enter_to_send")
        val quality = intPreferencesKey("image_quality")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            prefs.write(transform(prefs.toSettings()))
        }
    }

    suspend fun reset() {
        context.dataStore.edit { it.clear() }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = this[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            dynamicColor = this[K.dynamic] ?: d.dynamicColor,
            amoled = this[K.amoled] ?: d.amoled,
            accent = this[K.accent] ?: d.accent,
            myBubble = this[K.myBubble] ?: d.myBubble,
            myText = this[K.myText] ?: d.myText,
            theirBubble = this[K.theirBubble] ?: d.theirBubble,
            theirText = this[K.theirText] ?: d.theirText,
            fontScale = this[K.fontScale] ?: d.fontScale,
            fontFamily = this[K.fontFamily] ?: d.fontFamily,
            bubbleRadius = this[K.radius] ?: d.bubbleRadius,
            wallpaper = this[K.wallpaper] ?: d.wallpaper,
            showTimestamps = this[K.timestamps] ?: d.showTimestamps,
            enterToSend = this[K.enterToSend] ?: d.enterToSend,
            imageQuality = this[K.quality] ?: d.imageQuality,
        )
    }

    private fun MutablePreferences.write(s: AppSettings) {
        this[K.theme] = s.themeMode.name
        this[K.dynamic] = s.dynamicColor
        this[K.amoled] = s.amoled
        this[K.accent] = s.accent
        this[K.myBubble] = s.myBubble
        this[K.myText] = s.myText
        this[K.theirBubble] = s.theirBubble
        this[K.theirText] = s.theirText
        this[K.fontScale] = s.fontScale
        this[K.fontFamily] = s.fontFamily
        this[K.radius] = s.bubbleRadius
        this[K.wallpaper] = s.wallpaper
        this[K.timestamps] = s.showTimestamps
        this[K.enterToSend] = s.enterToSend
        this[K.quality] = s.imageQuality
    }
}
