package com.scrat.partnersincrime.ui.hud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.scrat.partnersincrime.data.RewardCategory
import kotlin.math.cos
import kotlin.math.sin

/** Map blips drawn in code: round badge with a category glyph, a player arrow and a partner dot. */
object Blips {
    private val cache = HashMap<String, Bitmap>()

    fun mission(cat: RewardCategory, sizePx: Int, mine: Boolean): Bitmap = cache.getOrPut("m${cat.key}$sizePx$mine") {
        val b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = sizePx / 2f
        p.color = 0xFF000000.toInt(); c.drawCircle(r, r, r, p)
        p.color = if (mine) cat.color.toInt() else (cat.color.toInt() and 0x00FFFFFF) or 0x99000000.toInt()
        c.drawCircle(r, r, r * 0.84f, p)
        p.color = 0xFF000000.toInt()
        glyph(c, cat, r, r, r * 0.52f, p)
        if (!mine) {
            p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.12f; p.color = 0xFFFFFFFF.toInt()
            c.drawCircle(r, r, r * 0.84f, p)
        }
        b
    }

    fun glyph(c: Canvas, cat: RewardCategory, cx: Float, cy: Float, s: Float, p: Paint) {
        p.style = Paint.Style.FILL
        when (cat) {
            RewardCategory.AFFECTION -> c.drawPath(heart(cx, cy, s), p)
            RewardCategory.TIME -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.28f; p.strokeCap = Paint.Cap.ROUND
                c.drawCircle(cx, cy, s * 0.82f, p)
                c.drawLine(cx, cy, cx, cy - s * 0.5f, p); c.drawLine(cx, cy, cx + s * 0.38f, cy + s * 0.2f, p)
            }
            RewardCategory.CHORES -> {
                val path = Path().apply {
                    moveTo(cx, cy - s); lineTo(cx + s, cy - s * 0.05f); lineTo(cx + s * 0.68f, cy - s * 0.05f)
                    lineTo(cx + s * 0.68f, cy + s * 0.85f); lineTo(cx - s * 0.68f, cy + s * 0.85f)
                    lineTo(cx - s * 0.68f, cy - s * 0.05f); lineTo(cx - s, cy - s * 0.05f); close()
                }
                c.drawPath(path, p)
            }
            RewardCategory.TREAT -> {
                c.drawPath(Path().apply {
                    moveTo(cx, cy - s); lineTo(cx + s * 0.8f, cy); lineTo(cx, cy + s); lineTo(cx - s * 0.8f, cy); close()
                }, p)
            }
            RewardCategory.CUSTOM -> c.drawPath(star(cx, cy, s), p)
        }
    }

    fun heart(cx: Float, cy: Float, s: Float) = Path().apply {
        moveTo(cx, cy + s * 0.85f)
        cubicTo(cx - s * 1.3f, cy - s * 0.05f, cx - s * 0.8f, cy - s * 1.15f, cx, cy - s * 0.45f)
        cubicTo(cx + s * 0.8f, cy - s * 1.15f, cx + s * 1.3f, cy - s * 0.05f, cx, cy + s * 0.85f)
        close()
    }

    fun star(cx: Float, cy: Float, s: Float) = Path().apply {
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) s else s * 0.45f
            val a = Math.toRadians(-90.0 + i * 36.0)
            val x = cx + (rr * cos(a)).toFloat(); val y = cy + (rr * sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** Arrow pointing up; rotate the canvas to the heading before drawing. */
    fun arrowPath(cx: Float, cy: Float, s: Float) = Path().apply {
        moveTo(cx, cy - s); lineTo(cx + s * 0.72f, cy + s * 0.8f); lineTo(cx, cy + s * 0.42f); lineTo(cx - s * 0.72f, cy + s * 0.8f); close()
    }

    fun partner(sizePx: Int): Bitmap = cache.getOrPut("p$sizePx") {
        val b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); val r = sizePx / 2f
        p.color = 0xFF000000.toInt(); c.drawCircle(r, r, r, p)
        p.color = 0xFFFF4F8B.toInt(); c.drawCircle(r, r, r * 0.78f, p)
        p.color = 0xFFFFFFFF.toInt(); c.drawPath(heart(r, r, r * 0.42f), p)
        b
    }

    fun pin(sizePx: Int): Bitmap = cache.getOrPut("pin$sizePx") {
        val b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); val r = sizePx / 2f
        p.color = 0xFF000000.toInt(); c.drawOval(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), p)
        p.color = 0xFFE040FB.toInt(); c.drawCircle(r, r, r * 0.78f, p)
        p.color = 0xFFFFFFFF.toInt(); c.drawCircle(r, r, r * 0.3f, p)
        b
    }
}
