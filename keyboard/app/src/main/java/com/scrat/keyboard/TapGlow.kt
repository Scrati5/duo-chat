package com.scrat.keyboard

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import kotlin.random.Random

/**
 * Coloured ring drawn around pressed keys, like the charging ring around the screen.
 * "rainbow": a spinning rainbow sweep. "random": a different solid colour on every tap.
 */
class TapGlow(private val dp: Float) {
    var enabled = true
    var style = "custom"
    var colors: List<Int> = Prefs.DEFAULT_GLOW
    private var turn = 0
    var fadeMs = 500L
    var spinMs = 1100L

    private val rainbow = intArrayOf(
        0xFFFF3B30.toInt(), 0xFFFF9500.toInt(), 0xFFFFE620.toInt(), 0xFF34C759.toInt(),
        0xFF00D4FF.toInt(), 0xFF3D5AFE.toInt(), 0xFFD500F9.toInt(), 0xFFFF2D95.toInt(), 0xFFFF3B30.toInt(),
    )
    private val sweep = SweepGradient(0f, 0f, rainbow, null)
    private val m = Matrix()
    private val tmp = RectF()
    private val hsv = FloatArray(3)
    private var hue = Random.nextFloat() * 360f

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        ring.strokeWidth = 2.4f * dp
        halo.strokeWidth = 4f * dp
        halo.maskFilter = BlurMaskFilter(5f * dp, BlurMaskFilter.Blur.NORMAL)
        edge.strokeWidth = 4.2f * dp
    }

    /** Seed for the next tap: hue for "random", starting angle for "rainbow". Golden-angle steps keep neighbours different. */
    fun nextSeed(): Float {
        if (style == "custom") { turn = (turn + 1) % colors.size.coerceAtLeast(1); return turn.toFloat() }
        hue = (hue + 137.508f) % 360f
        return hue
    }

    fun draw(c: Canvas, r: RectF, radius: Float, seed: Float, alpha: Float, now: Long) {
        val a = alpha.coerceIn(0f, 1f)
        if (a <= 0f) return
        val out = 1.5f * dp
        tmp.set(r.left - out, r.top - out, r.right + out, r.bottom + out)
        if (style == "custom") {
            val col = colors.getOrElse(seed.toInt()) { colors.firstOrNull() ?: Color.WHITE } or 0xFF000000.toInt()
            ring.shader = null; halo.shader = null
            ring.color = col; halo.color = col
            // Light rings (white, pale colours) get a faint dark edge so they still show on white keys.
            if (androidx.core.graphics.ColorUtils.calculateLuminance(col) > 0.6) {
                edge.color = 0xFF000000.toInt(); edge.alpha = (130 * a).toInt()
                val rr0 = radius + out
                c.drawRoundRect(tmp, rr0, rr0, edge)
            }
        } else if (style == "random") {
            hsv[0] = seed; hsv[1] = 0.85f; hsv[2] = 1f
            val col = Color.HSVToColor(hsv)
            ring.shader = null; halo.shader = null
            ring.color = col; halo.color = col
        } else {
            m.setRotate(seed + (now % spinMs) * 360f / spinMs)
            m.postTranslate(tmp.centerX(), tmp.centerY())
            sweep.setLocalMatrix(m)
            ring.color = Color.WHITE; halo.color = Color.WHITE
            ring.shader = sweep; halo.shader = sweep
        }
        ring.alpha = (255 * a).toInt()
        halo.alpha = (170 * a).toInt()
        val rr = radius + out
        c.drawRoundRect(tmp, rr, rr, halo)
        c.drawRoundRect(tmp, rr, rr, ring)
    }

    /** Spinning styles need a redraw every frame while visible. */
    val animates get() = style == "rainbow"
}
