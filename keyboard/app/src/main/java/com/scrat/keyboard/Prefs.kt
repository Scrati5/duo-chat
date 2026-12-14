package com.scrat.keyboard

import android.content.Context
import android.content.SharedPreferences

/** All user settings. The setup screen writes them; the keyboard reads them on every show. */
class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("tapline", Context.MODE_PRIVATE)

    var theme: String get() = sp.getString("theme", "system")!!; set(v) = put("theme", v)   // system|light|dark|black
    var accent: String get() = sp.getString("accent", "dynamic")!!; set(v) = put("accent", v)
    var keyHeightDp: Int get() = sp.getInt("key_height", 54); set(v) = put("key_height", v)
    var numberRow: Boolean get() = sp.getBoolean("number_row", false); set(v) = put("number_row", v)
    var symbolHints: Boolean get() = sp.getBoolean("symbol_hints", true); set(v) = put("symbol_hints", v)
    var keyBorders: Boolean get() = sp.getBoolean("key_borders", true); set(v) = put("key_borders", v)
    var popupOnPress: Boolean get() = sp.getBoolean("popup", true); set(v) = put("popup", v)
    var sound: Boolean get() = sp.getBoolean("sound", false); set(v) = put("sound", v)
    var vibration: Int get() = sp.getInt("vibration", 1); set(v) = put("vibration", v)  // 0 off 1 light 2 medium 3 strong
    var autoCap: Boolean get() = sp.getBoolean("autocap", true); set(v) = put("autocap", v)
    var doubleSpace: Boolean get() = sp.getBoolean("double_space", true); set(v) = put("double_space", v)
    var suggestions: Boolean get() = sp.getBoolean("suggestions", true); set(v) = put("suggestions", v)
    var autocorrect: Boolean get() = sp.getBoolean("autocorrect", true); set(v) = put("autocorrect", v)
    var longPressMs: Int get() = sp.getInt("longpress", 300); set(v) = put("longpress", v)
    var tapGlow: Boolean get() = sp.getBoolean("tap_glow", true); set(v) = put("tap_glow", v)
    var glowStyle: String get() = sp.getString("glow_style", "custom")!!; set(v) = put("glow_style", v)  // custom|rainbow|random
    /** Custom glow colours, used in turn, one per tap. */
    var glowColors: List<Int>
        get() = sp.getString("glow_colors", null)?.split(',')?.mapNotNull { it.toLongOrNull(16)?.toInt() }
            ?.takeIf { it.isNotEmpty() } ?: DEFAULT_GLOW
        set(v) = put("glow_colors", v.joinToString(",") { "%08X".format(it) })
    var glowFadeMs: Int get() = sp.getInt("glow_fade", 500); set(v) = put("glow_fade", v)
    var clipboardHistory: Boolean get() = sp.getBoolean("clip_history", true); set(v) = put("clip_history", v)

    /** Changes whenever a setting that affects the keyboard's look/layout changes. */
    val layoutStamp: String
        get() = listOf(theme, accent, keyHeightDp, numberRow, symbolHints, keyBorders).joinToString("|")

    fun learnedWords(): Set<String> = sp.getStringSet("learned", emptySet())!!
    fun addLearned(w: String) {
        val s = learnedWords().toMutableSet(); if (s.add(w)) sp.edit().putStringSet("learned", s).apply()
    }
    fun clearLearned() = sp.edit().remove("learned").apply()

    fun recents(): List<String> = sp.getString("emoji_recents", "")!!.split('\u0001').filter { it.isNotEmpty() }
    fun pushRecent(e: String) {
        val l = recents().toMutableList(); l.remove(e); l.add(0, e)
        sp.edit().putString("emoji_recents", l.take(32).joinToString("\u0001")).apply()
    }

    fun toneFor(base: String): String? =
        sp.getString("tone_" + base, null)
    fun setTone(base: String, toned: String) = put("tone_" + base, toned)

    companion object {
        val DEFAULT_GLOW = listOf(0xFFFFFFFF.toInt(), 0xFFFF3B30.toInt(), 0xFF9E9E9E.toInt())  // white, red, gray
    }

    private fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) {
            is String -> e.putString(k, v); is Int -> e.putInt(k, v); is Boolean -> e.putBoolean(k, v)
        }
        e.apply()
    }
}
