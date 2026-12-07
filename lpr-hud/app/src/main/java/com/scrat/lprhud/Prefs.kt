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
        get() = p.getString("gemini_model2", DEFAULT_GEMINI_MODEL)?.ifBlank { DEFAULT_GEMINI_MODEL } ?: DEFAULT_GEMINI_MODEL
        set(v) = p.edit().putString("gemini_model2", v.trim()).apply()

    /** When Flash's small free daily quota is used up, keep going on Flash-Lite. */
    var geminiAutoLite: Boolean
        get() = p.getBoolean("gemini_auto_lite", true)
        set(v) = p.edit().putBoolean("gemini_auto_lite", v).apply()

    /** Marks a model as out of free quota for the rest of today. */
    fun markExhausted(model: String) {
        p.edit().putString("exhausted_$model", java.time.LocalDate.now().toString()).apply()
    }

    fun isExhausted(model: String) = p.getString("exhausted_$model", "") == java.time.LocalDate.now().toString()

    /** Calls made today (local date), used to stay under the free-tier daily cap. */
    fun callsToday(model: String): Int {
        val today = java.time.LocalDate.now().toString()
        return if (p.getString("calls_day_$model", "") == today) p.getInt("calls_n_$model", 0) else 0
    }

    fun countCall(model: String) {
        val today = java.time.LocalDate.now().toString()
        val n = callsToday(model) + 1
        p.edit().putString("calls_day_$model", today).putInt("calls_n_$model", n).apply()
    }

    /** HUD text scale, percent. */
    var textScale: Int
        get() = p.getInt("text_scale", 140)
        set(v) = p.edit().putInt("text_scale", v.coerceIn(70, 250)).apply()

    /** GPU detector state: "untested", "trial" (in progress), "ok", "bad" (app died during GPU detection). */
    var gpuState: String
        get() = p.getString("gpu_state", "untested") ?: "untested"
        set(v) = p.edit().putString("gpu_state", v).commit().let { }

    var useGpu: Boolean
        get() = p.getBoolean("use_gpu2", false)
        set(v) = p.edit().putBoolean("use_gpu2", v).apply()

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

    /** HOST anchor, kept separately for portrait and landscape framing. */
    fun hostAnchor(landscape: Boolean): Pair<Float, Float> {
        val s = if (landscape) "_land" else ""
        return p.getFloat("host_x$s", 0.5f) to p.getFloat("host_y$s", if (landscape) 0.85f else 0.80f)
    }

    fun setHostAnchor(landscape: Boolean, x: Float, y: Float) {
        val s = if (landscape) "_land" else ""
        p.edit().putFloat("host_x$s", x).putFloat("host_y$s", y).apply()
    }

    /** "auto" (follow the phone), "portrait" or "landscape". */
    var orientation: String
        get() = p.getString("orientation", "auto") ?: "auto"
        set(v) = p.edit().putString("orientation", v).apply()

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
        const val GEMINI_FLASH = "gemini-3.8-flash"
        const val GEMINI_LITE = "gemini-3.5-flash-lite"
        const val DEFAULT_GEMINI_MODEL = GEMINI_FLASH

        fun isLite(model: String) = model.contains("lite")

        /** Tried in order if a Gemini model name 404s (retired / renamed). */
        fun fallbacksFor(model: String) =
            if (isLite(model)) listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest")
            else listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-flash-latest")

        /**
         * Free-tier readings (late 2026): Flash ~5 RPM / ~20 RPD, Flash-Lite ~15 RPM / ~500 RPD.
         * Spacing and daily caps stay just under those.
         */
        fun minIntervalMs(model: String) = if (isLite(model)) 5_000L else 13_000L
        fun dailyCap(model: String) = if (isLite(model)) 450 else 18
    }
}
