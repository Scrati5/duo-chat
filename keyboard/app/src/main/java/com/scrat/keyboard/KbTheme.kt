package com.scrat.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser

class KbTheme(
    val dark: Boolean,
    val bg: Int,
    val key: Int,
    val keyPressed: Int,
    val mod: Int,
    val modPressed: Int,
    val text: Int,
    val subText: Int,
    val accent: Int,
    val onAccent: Int,
    val popup: Int,
    val shadow: Int,
    val borders: Boolean,
) {
    companion object {
        val ACCENTS = listOf("dynamic", "blue", "green", "purple", "orange", "pink", "red")

        fun accentColor(ctx: Context, name: String, dark: Boolean): Int = when (name) {
            "green" -> if (dark) 0xFF81C995.toInt() else 0xFF188038.toInt()
            "purple" -> if (dark) 0xFFC58AF9.toInt() else 0xFF8430CE.toInt()
            "orange" -> if (dark) 0xFFFCAD70.toInt() else 0xFFE8710A.toInt()
            "pink" -> if (dark) 0xFFFF8BCB.toInt() else 0xFFD01884.toInt()
            "red" -> if (dark) 0xFFF28B82.toInt() else 0xFFD93025.toInt()
            "dynamic" -> if (Build.VERSION.SDK_INT >= 31)
                ctx.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
            else accentColor(ctx, "blue", dark)
            else -> if (dark) 0xFF8AB4F8.toInt() else 0xFF1A73E8.toInt()
        }

        fun from(ctx: Context, p: Prefs): KbTheme {
            val sysDark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val mode = when (p.theme) { "system" -> if (sysDark) "dark" else "light"; else -> p.theme }
            val dark = mode != "light"
            val acc = accentColor(ctx, p.accent, dark)
            val onAcc = if (ColorUtils.calculateLuminance(acc) > 0.45) 0xFF10141A.toInt() else Color.WHITE
            return when (mode) {
                "light" -> KbTheme(false, 0xFFE3E6EA.toInt(), Color.WHITE, 0xFFC9CDD2.toInt(), 0xFFCDD1D6.toInt(),
                    0xFFB4B9BF.toInt(), 0xFF1F1F1F.toInt(), 0xFF5F6368.toInt(), acc, onAcc, Color.WHITE,
                    0x33000000, p.keyBorders)
                "black" -> KbTheme(true, Color.BLACK, 0xFF1C1C1E.toInt(), 0xFF3A3A3C.toInt(), 0xFF111113.toInt(),
                    0xFF2C2C2E.toInt(), 0xFFEDEDED.toInt(), 0xFF8E8E93.toInt(), acc, onAcc, 0xFF3A3A3C.toInt(),
                    0x00000000, p.keyBorders)
                else -> KbTheme(true, 0xFF1B1C1F.toInt(), 0xFF3B3D42.toInt(), 0xFF5A5D63.toInt(), 0xFF2A2C30.toInt(),
                    0xFF45484D.toInt(), 0xFFE8EAED.toInt(), 0xFF9AA0A6.toInt(), acc, onAcc, 0xFF4A4D53.toInt(),
                    0x40000000, p.keyBorders)
            }
        }
    }
}

/** Material-style icons as 24x24 path data, drawn straight onto canvases. */
object Icons {
    const val BACKSPACE = "M22,3H7c-0.69,0 -1.23,0.35 -1.59,0.88L0,12l5.41,8.11c0.36,0.53 0.9,0.89 1.59,0.89h15c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM22,19H7.07L2.4,12l4.66,-7H22v14zM10.41,17L14,13.41 17.59,17 19,15.59 15.41,12 19,8.41 17.59,7 14,10.59 10.41,7 9,8.41 12.59,12 9,15.59z"
    const val SHIFT = "M12,3.8L3,13.8h5.2v6.4h7.6v-6.4H21L12,3.8zM14.2,12.2v6.4H9.8v-6.4H6.6L12,6.2l5.4,6z"
    const val SHIFT_ON = "M12,3.8L3,13.8h5.2v6.4h7.6v-6.4H21z"
    const val SHIFT_LOCK = "M12,2.5L3,12.5h5.2v5h7.6v-5H21zM8.2,19.5h7.6v2H8.2z"
    const val RETURN = "M19,7v4H5.83l3.58,-3.59L8,6l-6,6 6,6 1.41,-1.41L5.83,13H21V7z"
    const val SEARCH = "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z"
    const val SEND = "M2.01,21L23,12 2.01,3 2,10l15,2 -15,2z"
    const val ARROW = "M12,4l-1.41,1.41L16.17,11H4v2h12.17l-5.58,5.59L12,20l8,-8z"
    const val BACK = "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z"
    const val CHECK = "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z"
    const val CLOSE = "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"
    const val CLIPBOARD = "M19,2h-4.18C14.4,0.84 13.3,0 12,0c-1.3,0 -2.4,0.84 -2.82,2H5c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM12,2c0.55,0 1,0.45 1,1s-0.45,1 -1,1 -1,-0.45 -1,-1 0.45,-1 1,-1zM19,20H5V4h2v3h10V4h2v16z"
    const val SETTINGS = "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z"
    const val EMOJI = "M15.5,9.5m-1.5,0a1.5,1.5 0,1 1,3 0a1.5,1.5 0,1 1,-3 0M8.5,9.5m-1.5,0a1.5,1.5 0,1 1,3 0a1.5,1.5 0,1 1,-3 0M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8zM12,17.5c2.33,0 4.31,-1.46 5.11,-3.5L6.89,14c0.8,2.04 2.78,3.5 5.11,3.5z"
    const val HIDE = "M7.41,8.59L12,13.17l4.59,-4.58L18,10l-6,6 -6,-6 1.41,-1.41z"
    const val CLOCK = "M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8zM12.5,7H11v6l5.25,3.15 0.75,-1.23 -4.5,-2.67z"
    const val PIN = "M16,9V4h1c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H7C6.45,2 6,2.45 6,3s0.45,1 1,1h1v5c0,1.66 -1.34,3 -3,3v2h5.97v7l1,1 1,-1v-7H19v-2c-1.66,0 -3,-1.34 -3,-3z"
    const val DELETE = "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z"

    private val cache = HashMap<String, Path>()

    fun path(d: String): Path = cache.getOrPut(d) {
        PathParser.createPathFromPathData(d).also { it.fillType = Path.FillType.EVEN_ODD }
    }

    /** Draws icon [d] (24x24 viewport) centred in [r] at [size] px. */
    fun draw(c: Canvas, d: String, cx: Float, cy: Float, size: Float, paint: Paint) {
        val p = path(d)
        val s = size / 24f
        c.save()
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(s, s)
        c.drawPath(p, paint)
        c.restore()
    }

    fun draw(c: Canvas, d: String, r: RectF, size: Float, paint: Paint) = draw(c, d, r.centerX(), r.centerY(), size, paint)
}
