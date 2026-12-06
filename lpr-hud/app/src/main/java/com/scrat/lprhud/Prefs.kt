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
    }
}
