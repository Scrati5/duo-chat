package com.scrat.lprhud

import android.content.Context
import android.content.SharedPreferences
import kotlin.random.Random

class Prefs(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("lprhud", Context.MODE_PRIVATE)

    var apiKey: String
        get() = p.getString("api_key", "") ?: ""
        set(v) = p.edit().putString("api_key", v.trim()).apply()

    var model: String
        get() = p.getString("model", DEFAULT_MODEL)?.ifBlank { DEFAULT_MODEL } ?: DEFAULT_MODEL
        set(v) = p.edit().putString("model", v.trim()).apply()

    /** "gemini" (free tier) or "claude" */
    var provider: String
        get() = p.getString("provider", "gemini") ?: "gemini"
        set(v) = p.edit().putString("provider", v).apply()

    var geminiKey: String
        get() = p.getString("gemini_key", "") ?: ""
        set(v) = p.edit().putString("gemini_key", v.trim()).apply()

    var geminiModel: String
        get() = p.getString("gemini_model", DEFAULT_GEMINI_MODEL)?.ifBlank { DEFAULT_GEMINI_MODEL } ?: DEFAULT_GEMINI_MODEL
        set(v) = p.edit().putString("gemini_model", v.trim()).apply()

    /** Calls made today (local date), used to stay under the free-tier daily cap. */
    fun callsToday(): Int {
        val today = java.time.LocalDate.now().toString()
        return if (p.getString("calls_day", "") == today) p.getInt("calls_n", 0) else 0
    }

    fun countCall() {
        val today = java.time.LocalDate.now().toString()
        val n = callsToday() + 1
        p.edit().putString("calls_day", today).putInt("calls_n", n).apply()
    }

    /** HUD text scale, percent. */
    var textScale: Int
        get() = p.getInt("text_scale", 140)
        set(v) = p.edit().putInt("text_scale", v.coerceIn(70, 250)).apply()

    var autoId: Boolean
        get() = p.getBoolean("auto_id", true)
        set(v) = p.edit().putBoolean("auto_id", v).apply()

    var fahrenheit: Boolean
        get() = p.getBoolean("fahrenheit", true)
        set(v) = p.edit().putBoolean("fahrenheit", v).apply()

    var accurateDetector: Boolean
        get() = p.getBoolean("accurate_det", true)
        set(v) = p.edit().putBoolean("accurate_det", v).apply()

    var unitNumber: Int
        get() {
            val n = p.getInt("unit", -1)
            if (n > 0) return n
            val r = Random.nextInt(1000, 9999)
            p.edit().putInt("unit", r).apply()
            return r
        }
        set(v) = p.edit().putInt("unit", v).apply()

    var hostAnchorX: Float
        get() = p.getFloat("host_x", 0.5f)
        set(v) = p.edit().putFloat("host_x", v).apply()

    var hostAnchorY: Float
        get() = p.getFloat("host_y", 0.80f)
        set(v) = p.edit().putFloat("host_y", v).apply()

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
        /** Tried in order if the configured Gemini model 404s. */
        val GEMINI_FALLBACKS = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest", "gemini-flash-latest")
        /** Free tier for flash-lite is about 15 RPM / 500 RPD; stay under both. */
        const val GEMINI_MIN_INTERVAL_MS = 5_000L
        const val GEMINI_DAILY_CAP = 450
    }
}
