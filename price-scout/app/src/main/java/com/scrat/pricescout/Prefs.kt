package com.scrat.pricescout

import android.content.Context
import java.time.LocalDate

class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = p.getString("gemini_key", "") ?: ""
        set(v) = p.edit().putString("gemini_key", v.trim()).apply()

    var geminiModel: String
        get() = p.getString("gemini_model", DEFAULT_MODEL)?.ifBlank { DEFAULT_MODEL } ?: DEFAULT_MODEL
        set(v) = p.edit().putString("gemini_model", v.trim()).apply()

    /** First 3 characters are enough for flyers (Flipp localises by FSA). */
    var postalCode: String
        get() = p.getString("postal", "M5V 3L9") ?: "M5V 3L9"
        set(v) = p.edit().putString("postal", v.trim().uppercase()).apply()

    /** Gemini + Google Search: covers every store, but uses the key's search-grounding allowance. */
    var aiSearch: Boolean
        get() = p.getBoolean("ai_search", true)
        set(v) = p.edit().putBoolean("ai_search", v).apply()

    var aiReadCharts: Boolean
        get() = p.getBoolean("ai_charts", true)
        set(v) = p.edit().putBoolean("ai_charts", v).apply()

    fun sourceOn(id: String) = p.getBoolean("src_$id", true)
    fun setSource(id: String, on: Boolean) = p.edit().putBoolean("src_$id", on).apply()

    /** Floating bubble over shopping apps (needs the Accessibility service turned on). */
    var overlayOn: Boolean
        get() = p.getBoolean("overlay_on", true)
        set(v) = p.edit().putBoolean("overlay_on", v).apply()
    var overlayEverywhere: Boolean
        get() = p.getBoolean("overlay_all", false)
        set(v) = p.edit().putBoolean("overlay_all", v).apply()
    /** CI only: auto-tap the bubble once. */
    var overlayAutotest: Boolean
        get() = p.getBoolean("overlay_autotest", false)
        set(v) = p.edit().putBoolean("overlay_autotest", v).apply()
    /** Diagnostic line shown in Settings: what the bubble service last saw. */
    var overlaySeen: String
        get() = p.getString("overlay_seen", "") ?: ""
        set(v) = p.edit().putString("overlay_seen", v).apply()
    /** 36 small / 44 medium / 54 large */
    var bubbleSizeDp: Int
        get() = p.getInt("bubble_size", 40)
        set(v) = p.edit().putInt("bubble_size", v).apply()
    var bubbleX: Int
        get() = p.getInt("bubble_x", -1)
        set(v) = p.edit().putInt("bubble_x", v).apply()
    var bubbleY: Int
        get() = p.getInt("bubble_y", -1)
        set(v) = p.edit().putInt("bubble_y", v).apply()

    var lastQuery: String
        get() = p.getString("last_q", "") ?: ""
        set(v) = p.edit().putString("last_q", v).apply()

    // ---- simple per-day counter so the UI can show how much of the free Gemini quota was used
    fun countGemini(kind: String) {
        val k = "g_${kind}_${LocalDate.now()}"
        p.edit().putInt(k, p.getInt(k, 0) + 1).apply()
    }
    fun geminiToday(kind: String) = p.getInt("g_${kind}_${LocalDate.now()}", 0)

    var groundingBlockedUntil: Long
        get() = p.getLong("ground_block", 0)
        set(v) = p.edit().putLong("ground_block", v).apply()

    companion object {
        const val FLASH = "gemini-3.8-flash"
        const val LITE = "gemini-3.5-flash-lite"
        const val DEFAULT_MODEL = LITE
        val MODELS = listOf(LITE, FLASH)

        /** Tried in order if a model name 404s (retired / renamed). */
        fun fallbacksFor(model: String) =
            if (model.contains("lite")) listOf(model, "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest")
            else listOf(model, "gemini-3.8-flash", "gemini-3.6-flash", "gemini-flash-latest")
    }
}
