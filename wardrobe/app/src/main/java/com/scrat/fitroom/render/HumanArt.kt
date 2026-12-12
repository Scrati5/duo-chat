package com.scrat.fitroom.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.scrat.fitroom.data.Look
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Paints a realistic-looking (illustrated, softly shaded) human in a front view: one smooth body silhouette,
 * rim shading and soft anatomy shadows, tapered arms with hands, a detailed face and strand-textured hair.
 * All coordinates are body centimetres mapped through [X]/[Y]; drawn on a CPU canvas so blur filters work.
 */
class HumanArt(private val c: Canvas, private val b: BodyModel, private val s: Float, private val ox: Float, private val oy: Float) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun X(cm: Float) = ox + cm * s
    private fun Y(cm: Float) = oy + cm * s
    private fun S(cm: Float) = cm * s
    private val hw = b.headW / 2f
    private val hh = b.headH

    // ------------------------------------------------------------------ helpers

    /** Smooth closed (or open) path through points in cm, Catmull-Rom converted to cubic Béziers. */
    private fun smooth(pts: List<Pair<Float, Float>>, closed: Boolean = true, t: Float = 0.5f): Path {
        val path = Path()
        if (pts.size < 2) return path
        val n = pts.size
        fun pt(i: Int): Pair<Float, Float> = if (closed) pts[(i + n) % n] else pts[i.coerceIn(0, n - 1)]
        path.moveTo(X(pts[0].first), Y(pts[0].second))
        val last = if (closed) n else n - 1
        for (i in 0 until last) {
            val p0 = pt(i - 1); val p1 = pt(i); val p2 = pt(i + 1); val p3 = pt(i + 2)
            val c1x = p1.first + (p2.first - p0.first) * t / 3f; val c1y = p1.second + (p2.second - p0.second) * t / 3f
            val c2x = p2.first - (p3.first - p1.first) * t / 3f; val c2y = p2.second - (p3.second - p1.second) * t / 3f
            path.cubicTo(X(c1x), Y(c1y), X(c2x), Y(c2y), X(p2.first), Y(p2.second))
        }
        if (closed) path.close()
        return path
    }

    private fun reset() { p.shader = null; p.maskFilter = null; p.style = Paint.Style.FILL; p.alpha = 255; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND }

    /** Soft line (shadow or highlight) in cm. */
    private fun softLine(path: Path, color: Int, widthCm: Float, blurCm: Float) {
        reset(); p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = S(widthCm)
        if (blurCm > 0) p.maskFilter = BlurMaskFilter(max(0.5f, S(blurCm)), BlurMaskFilter.Blur.NORMAL)
        c.drawPath(path, p); reset()
    }

    private fun softBlob(cx: Float, cy: Float, rx: Float, ry: Float, color: Int, blurCm: Float) {
        reset(); p.color = color; p.maskFilter = BlurMaskFilter(max(0.5f, S(blurCm)), BlurMaskFilter.Blur.NORMAL)
        c.drawOval(RectF(X(cx - rx), Y(cy - ry), X(cx + rx), Y(cy + ry)), p); reset()
    }

    private fun line(vararg cm: Float): Path { val path = Path(); path.moveTo(X(cm[0]), Y(cm[1])); var i = 2; while (i + 1 < cm.size) { path.lineTo(X(cm[i]), Y(cm[i + 1])); i += 2 }; return path }
    private fun curve(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float): Path { val path = Path(); path.moveTo(X(x0), Y(y0)); path.quadTo(X(cx), Y(cy), X(x1), Y(y1)); return path }

    /** Fill a skin shape with base colour, rim shadow inside the edge and a soft key light from the upper left. */
    private fun skinShape(path: Path, skin: Int, rim: Float = 2.4f, lightLeft: Float = -25f, lightRight: Float = 25f) {
        reset(); p.color = skin; c.drawPath(path, p)
        c.save(); c.clipPath(path)
        softLine(path, withA(shadowOf(skin), 150), rim, rim * 0.7f)
        p.shader = LinearGradient(X(lightLeft), 0f, X(lightRight), 0f, intArrayOf(withA(Color.WHITE, 26), withA(Color.WHITE, 0), withA(shadowOf(skin), 40)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p); reset()
        c.restore()
    }

    // ------------------------------------------------------------------ body

    fun body(skin: Int) {
        val sh = shadowOf(skin)
        // torso + legs as one silhouette
        val right = ArrayList<Pair<Float, Float>>()
        right += b.neckW / 2f * 0.8f to b.chinY - b.headH * 0.32f   // starts hidden behind the jaw
        right += b.neckW / 2f * 0.84f to b.chinY + 0.5f
        right += b.neckW / 2f * 0.88f to (b.chinY + b.shoulderY) / 2f - 1.5f
        right += b.neckW / 2f * 1.04f to b.shoulderY - 4.2f
        right += b.neckW / 2f + (b.shoulderOuterW / 2f - b.neckW / 2f) * 0.5f to b.shoulderY - 1.8f
        right += b.shoulderOuterW / 2f - 2.2f to b.shoulderY - 0.4f
        right += b.tube(b.armpitY).width / 2f to b.armpitY - 1f
        var y = b.armpitY + 3f
        while (y < b.crotchY - 2f) { right += b.tube(y).width / 2f to y; y += 3.5f }
        right += b.tube(b.crotchY).width / 2f to b.crotchY
        y = b.crotchY + 4f
        while (y < b.ankleY) { right += (b.legCenterAt(y) + b.legWidthAt(y) / 2f) to y; y += 5f }
        val fc = b.legCenterAt(b.floorY) + 1f
        right += fc + b.ankleW * 0.55f to b.ankleY + 0.5f
        right += fc + b.ankleW * 0.85f to b.floorY - 1.2f
        right += fc + b.ankleW * 0.6f to b.floorY
        right += fc - b.ankleW * 0.45f to b.floorY
        right += fc - b.ankleW * 0.6f to b.floorY - 1.5f
        right += b.legCenterAt(b.ankleY) - b.ankleW * 0.5f to b.ankleY
        y = b.ankleY - 5f
        while (y > b.crotchY + 4f) { right += max(0.25f, b.legCenterAt(y) - b.legWidthAt(y) / 2f) to y; y -= 5f }
        right += max(0.25f, b.legCenterAt(b.crotchY + 3f) - b.legWidthAt(b.crotchY + 3f) / 2f) to b.crotchY + 3f
        val pts = right + listOf(0f to b.crotchY + 1.2f) + right.reversed().map { -it.first to it.second }
        val body = smooth(pts)
        skinShape(body, skin, rim = 2.6f, lightLeft = -b.hipW / 2, lightRight = b.hipW / 2)

        c.save(); c.clipPath(body)
        val dark = withA(sh, 120); val dark2 = withA(sh, 80); val light = withA(Color.WHITE, 60)
        // neck: tendons and the hollow at the base
        softLine(line(-b.neckW * 0.22f, b.chinY + 1f, -b.neckW * 0.08f, b.shoulderY - 1.5f), dark2, 0.5f, 0.5f)
        softLine(line(b.neckW * 0.22f, b.chinY + 1f, b.neckW * 0.08f, b.shoulderY - 1.5f), dark2, 0.5f, 0.5f)
        softBlob(0f, b.shoulderY - 0.8f, 1.1f, 0.7f, dark, 0.5f)
        // collarbones with highlight above
        for (sd in intArrayOf(-1, 1)) {
            softLine(curve(sd * 1.2f, b.shoulderY - 0.3f, sd * b.shoulderOuterW * 0.2f, b.shoulderY + 0.9f, sd * b.shoulderOuterW * 0.36f, b.shoulderY - 0.6f), dark2, 0.45f, 0.4f)
            softLine(curve(sd * 1.5f, b.shoulderY - 1.0f, sd * b.shoulderOuterW * 0.2f, b.shoulderY + 0.1f, sd * b.shoulderOuterW * 0.34f, b.shoulderY - 1.3f), light, 0.5f, 0.5f)
        }
        if (b.female) {
            // bust: soft underside shadow and cleavage
            val bw = b.chestW * 0.24f
            for (sd in intArrayOf(-1, 1)) {
                softLine(curve(sd * 1.2f, b.chestY + 2.2f, sd * bw, b.underbustY + 0.8f, sd * b.chestW * 0.46f, b.chestY + 0.5f), dark, 1.0f, 0.8f)
                softBlob(sd * bw * 0.95f, b.chestY - 1.5f, bw * 0.6f, 2.2f, light, 1.6f)
            }
            softLine(line(0f, b.chestY - 2.5f, 0f, b.chestY + 1.5f), dark2, 0.6f, 0.6f)
        } else {
            // chest plates and a hint of the abdomen
            val pw = b.chestW * 0.42f
            for (sd in intArrayOf(-1, 1)) {
                softLine(curve(sd * 0.6f, b.chestY + 2.5f, sd * pw * 0.55f, b.chestY + 4.2f, sd * pw, b.chestY + 0.5f), dark, 0.8f, 0.8f)
                softBlob(sd * pw * 0.55f, b.chestY - 1.5f, pw * 0.4f, 2.4f, light, 1.6f)
                softLine(line(sd * b.waistW * 0.18f, b.underbustY + 2f, sd * b.waistW * 0.2f, b.waistY + 5f), withA(sh, 50), 0.5f, 0.7f)
            }
            softLine(line(0f, b.chestY + 2f, 0f, b.waistY + 3f), withA(sh, 60), 0.4f, 0.5f)
        }
        // waist and hips
        softBlob(0f, b.waistY + 2.4f, 0.45f, 0.6f, withA(sh, 170), 0.25f) // navel
        for (sd in intArrayOf(-1, 1)) {
            softLine(curve(sd * b.waistW * 0.38f, b.waistY + 3f, sd * b.hipW * 0.3f, b.hipY + 1f, sd * b.hipW * 0.12f, b.crotchY - 1f), withA(sh, 60), 0.6f, 0.8f)
            // knees and shins
            val kx = sd * b.legCenterAt(b.kneeY)
            softLine(curve(kx - b.kneeW * 0.32f, b.kneeY - 1.5f, kx, b.kneeY + 2.2f, kx + b.kneeW * 0.32f, b.kneeY - 1.5f), dark2, 0.5f, 0.6f)
            softBlob(kx, b.kneeY - 1f, b.kneeW * 0.25f, 1.6f, withA(Color.WHITE, 40), 0.9f)
            softLine(line(sd * (b.legCenterAt(b.crotchY + 4f) - b.legWidthAt(b.crotchY + 4f) * 0.45f), b.crotchY + 3f, sd * (b.legCenterAt(b.kneeY - 6f) - b.kneeW * 0.45f), b.kneeY - 6f), withA(sh, 70), 1.2f, 1.2f)
            val ax = sd * b.legCenterAt(b.ankleY)
            softBlob(ax + sd * b.ankleW * 0.35f, b.ankleY + 0.6f, 0.5f, 0.6f, dark2, 0.4f)
            // toes
            val fx = sd * fc
            for (t in 0..3) softLine(line(fx + sd * (-b.ankleW * 0.3f + t * b.ankleW * 0.28f), b.floorY - 1.0f, fx + sd * (-b.ankleW * 0.3f + t * b.ankleW * 0.28f), b.floorY - 0.2f), withA(sh, 90), 0.15f, 0.1f)
        }
        c.restore()
        arms(skin)
    }

    private fun arms(skin: Int) {
        val sh = shadowOf(skin)
        val u = b.upperArmW()
        val arm = b.body.armCm
        val prof = listOf(0f to 1.12f, 0.08f to 1.1f, 0.2f to 1.04f, 0.36f to 0.98f, 0.5f to 0.8f, 0.62f to 0.86f, 0.8f to 0.72f, 0.97f to 0.56f, 1.0f to 0.54f)
        val a = Math.toRadians(b.armAngleDeg.toDouble())
        for (side in intArrayOf(-1, 1)) {
            val nx = cos(a).toFloat(); val ny = -side * sin(a).toFloat()
            val outer = ArrayList<Pair<Float, Float>>(); val inner = ArrayList<Pair<Float, Float>>()
            for ((f, wf) in prof) {
                val (x, y) = b.armPoint(side, f * arm)
                val w = u * wf / 2f
                outer += (x + side * nx * w) to (y + ny * w * side * side)
                inner += (x - side * nx * w) to (y - ny * w * side * side)
            }
            val (jx, jy) = b.armPoint(side, 0f)
            val cap = (0..4).map { k ->
                val t = Math.PI * (k / 4.0)
                (jx - side * cos(t).toFloat() * u * 0.56f) to (jy - sin(t).toFloat() * min(u * 0.62f, jy - b.shoulderY + 0.6f))
            }
            val pts = cap + outer.drop(1) + inner.drop(1).reversed()
            val path = smooth(pts)
            val (ex, ey) = b.armPoint(side, arm * 0.5f)
            skinShape(path, skin, rim = 1.6f, lightLeft = ex - u, lightRight = ex + u)
            c.save(); c.clipPath(path)
            softLine(curve(ex - u * 0.3f, ey - 0.5f, ex, ey + 0.6f, ex + u * 0.3f, ey - 0.5f), withA(sh, 90), 0.4f, 0.4f)
            val (dx, dy) = b.armPoint(side, arm * 0.16f)
            softLine(curve(dx - side * u * 0.5f, dy - 3f, dx - side * u * 0.1f, dy + 1.5f, dx + side * u * 0.3f, dy + 2.5f), withA(sh, 70), 0.6f, 0.6f)
            softBlob(jx, jy - u * 0.25f, u * 0.3f, u * 0.25f, withA(Color.WHITE, 45), 1f)
            c.restore()
            hand(side, skin)
        }
    }

    private fun hand(side: Int, skin: Int) {
        val arm = b.body.armCm
        val hl = b.handLen
        val ww = b.armWidthAt(arm) * 0.5f
        val (wx, wy) = b.armPoint(side, arm - 0.5f)
        c.save(); c.rotate(-side * b.armAngleDeg * 0.7f, X(wx), Y(wy))
        val pts = listOf(
            wx - ww to wy, wx + ww to wy,
            wx + ww * 1.12f to wy + hl * 0.4f, wx + ww * 0.85f to wy + hl * 0.8f, wx + ww * 0.35f to wy + hl,
            wx - ww * 0.25f to wy + hl * 0.97f, wx - ww * 0.8f to wy + hl * 0.78f, wx - ww * 1.15f to wy + hl * 0.38f,
        )
        val path = smooth(pts)
        skinShape(path, shade(skin, 0.98f), rim = 1.0f, lightLeft = wx - ww, lightRight = wx + ww)
        c.save(); c.clipPath(path)
        for (k in 1..3) {
            val fx = wx - ww * 0.7f + k * ww * 0.45f
            softLine(line(fx, wy + hl * 0.6f, fx + 0.1f, wy + hl * 0.97f), withA(shadowOf(skin), 110), 0.18f, 0.1f)
        }
        // thumb in front, towards the body
        val tx = wx - side * ww * 0.55f
        softLine(curve(tx, wy + hl * 0.15f, tx - side * ww * 0.35f, wy + hl * 0.45f, tx - side * ww * 0.05f, wy + hl * 0.62f), withA(shadowOf(skin), 120), 0.25f, 0.15f)
        c.restore(); c.restore()
    }

    // ------------------------------------------------------------------ underwear

    fun underwear(showBottom: Boolean, showTop: Boolean) {
        val col = if (b.female) 0xFFE8E2EA.toInt() else 0xFF343A46.toInt()
        val sh = shade(col, 0.75f)
        if (showBottom) {
            val top = b.hipY - (if (b.female) 2.5f else 3.5f)
            val wTop = b.tube(top).width / 2f + 0.15f
            val legY = b.crotchY + (if (b.female) 1.8f else 5f)
            val outerLeg = b.legCenterAt(legY) + b.legWidthAt(legY) / 2f + 0.15f
            val pts = listOf(
                -wTop to top, 0f to top + 0.6f, wTop to top,
                b.tube(b.crotchY - 2f).width / 2f + 0.2f to b.crotchY - 2f, outerLeg to legY,
                b.legCenterAt(legY) - b.legWidthAt(legY) * 0.25f to legY + 0.5f, 0f to b.crotchY + 2f,
                -(b.legCenterAt(legY) - b.legWidthAt(legY) * 0.25f) to legY + 0.5f, -outerLeg to legY,
                -(b.tube(b.crotchY - 2f).width / 2f + 0.2f) to b.crotchY - 2f,
            )
            val path = smooth(pts, t = 0.25f)
            reset(); p.shader = LinearGradient(X(-wTop), 0f, X(wTop), 0f, intArrayOf(sh, col, col, sh), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(path, p); reset()
            softLine(line(-wTop + 0.3f, top + 1.1f, 0f, top + 1.7f, wTop - 0.3f, top + 1.1f), withA(sh, 160), 0.25f, 0.1f)
        }
        if (showTop && b.female) {
            val w = b.chestW / 2f + 0.2f
            val y0 = b.chestY - 4.5f; val y1 = b.underbustY + 0.6f
            val pts = listOf(-w to y0 + 2f, -w * 0.55f to y0 - 0.8f, -0.6f to y0 + 2.5f, 0.6f to y0 + 2.5f, w * 0.55f to y0 - 0.8f, w to y0 + 2f, b.underbustW / 2f + 0.4f to y1, -b.underbustW / 2f - 0.4f to y1)
            val path = smooth(pts, t = 0.3f)
            reset(); p.shader = RadialGradient(X(0f), Y(b.chestY - 2f), S(b.chestW * 0.6f), col, sh, Shader.TileMode.CLAMP)
            c.drawPath(path, p); reset()
            for (sd in intArrayOf(-1, 1)) {
                softLine(line(sd * w * 0.72f, y0 + 0.2f, sd * b.neckW * 0.75f, b.shoulderY - 0.5f), col, 0.6f, 0f)
                softLine(curve(sd * 0.7f, y0 + 2.6f, sd * w * 0.5f, b.chestY + 1.8f, sd * w * 0.95f, y0 + 2.2f), withA(sh, 140), 0.3f, 0.2f)
            }
        }
    }

    // ------------------------------------------------------------------ head

    fun head(look: Look) {
        val skin = look.skin
        val sh = shadowOf(skin)
        // ears behind the face edge
        for (sd in intArrayOf(-1, 1)) {
            val ex = sd * hw
            val ear = smooth(listOf(ex - sd * 0.4f to hh * 0.42f, ex + sd * 1.1f to hh * 0.4f, ex + sd * 1.4f to hh * 0.5f, ex + sd * 0.9f to hh * 0.66f, ex - sd * 0.3f to hh * 0.68f))
            skinShape(ear, shade(skin, 0.96f), rim = 0.6f, lightLeft = ex - 1.5f, lightRight = ex + 1.5f)
            softLine(curve(ex + sd * 0.3f, hh * 0.45f, ex + sd * 1.0f, hh * 0.52f, ex + sd * 0.3f, hh * 0.62f), withA(sh, 140), 0.25f, 0.15f)
        }
        val jaw = if (b.female) 0.72f else 0.8f
        val chin = if (b.female) 0.26f else 0.32f
        val headPts = listOf(
            0f to -0.1f, hw * 0.7f to hh * 0.06f, hw * 0.97f to hh * 0.3f, hw to hh * 0.5f, hw * 0.92f to hh * 0.7f,
            hw * jaw to hh * 0.85f, hw * chin to hh * 0.98f, 0f to hh,
            -hw * chin to hh * 0.98f, -hw * jaw to hh * 0.85f, -hw * 0.92f to hh * 0.7f, -hw to hh * 0.5f, -hw * 0.97f to hh * 0.3f, -hw * 0.7f to hh * 0.06f,
        )
        val face = smooth(headPts)
        // shadow the head casts on the neck
        c.save(); softBlob(0f, hh + 1.0f, b.neckW * 0.36f, 1.4f, withA(sh, 150), 0.9f); c.restore()
        skinShape(face, skin, rim = 1.8f, lightLeft = -hw, lightRight = hw)
        c.save(); c.clipPath(face)
        val ey = hh * 0.52f; val ex = hw * 0.4f
        // eye sockets, cheekbones, temples, chin
        for (sd in intArrayOf(-1, 1)) {
            softBlob(sd * ex, ey - hh * 0.03f, hw * 0.3f, hh * 0.07f, withA(sh, 70), 0.9f)
            softBlob(sd * hw * 0.55f, hh * 0.66f, hw * 0.28f, hh * 0.05f, withA(Color.WHITE, 40), 0.9f)
            softLine(curve(sd * hw * 0.88f, hh * 0.62f, sd * hw * 0.7f, hh * 0.8f, sd * hw * 0.4f, hh * 0.93f), withA(sh, 70), 0.9f, 0.9f)
            softBlob(sd * hw * 0.55f, hh * 0.7f, hw * 0.2f, hh * 0.05f, withA(0xFFE06060.toInt(), if (b.female) 46 else 18), 1.0f)
        }
        softBlob(0f, hh * 0.2f, hw * 0.45f, hh * 0.08f, withA(Color.WHITE, 40), 1.4f)
        softBlob(0f, hh * 0.93f, hw * 0.18f, hh * 0.03f, withA(Color.WHITE, 40), 0.5f)
        eyes(look, ey, ex)
        nose(skin)
        mouth(look)
        c.restore()
        facialHair(look)
    }

    private fun eyes(look: Look, ey: Float, ex: Float) {
        val ew = hw * 0.25f
        val eh = hw * (if (b.female) 0.125f else 0.105f)
        val sh = shadowOf(look.skin)
        for (sd in intArrayOf(-1, 1)) {
            val cx = sd * ex
            val inner = (cx - sd * ew) to (ey + eh * 0.15f)
            val outer = (cx + sd * ew) to (ey - eh * 0.15f)
            val almond = Path()
            almond.moveTo(X(inner.first), Y(inner.second))
            almond.cubicTo(X(cx - sd * ew * 0.45f), Y(ey - eh * 1.45f), X(cx + sd * ew * 0.55f), Y(ey - eh * 1.4f), X(outer.first), Y(outer.second))
            almond.cubicTo(X(cx + sd * ew * 0.45f), Y(ey + eh * 1.05f), X(cx - sd * ew * 0.45f), Y(ey + eh * 1.1f), X(inner.first), Y(inner.second))
            almond.close()
            reset(); p.color = 0xFFF4EEE8.toInt(); c.drawPath(almond, p)
            c.save(); c.clipPath(almond)
            val ir = eh * 0.98f
            p.shader = RadialGradient(X(cx), Y(ey), S(ir), intArrayOf(shade(look.eyes, 1.35f), look.eyes, shade(look.eyes, 0.45f)), floatArrayOf(0.15f, 0.7f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(X(cx), Y(ey), S(ir), p); reset()
            p.color = 0xFF0E0A0A.toInt(); c.drawCircle(X(cx), Y(ey), S(ir * 0.42f), p)
            softLine(line(cx - ew * 1.2f, ey - eh * 1.05f, cx + ew * 1.2f, ey - eh * 1.05f), withA(Color.BLACK, 110), eh * 0.9f, eh * 0.4f) // lid shadow
            p.color = withA(Color.WHITE, 230); c.drawCircle(X(cx + eh * 0.3f), Y(ey - eh * 0.35f), S(ir * 0.2f), p)
            c.restore()
            // upper lid line, lashes, crease, lower lid
            val lid = Path(); lid.moveTo(X(inner.first), Y(inner.second))
            lid.cubicTo(X(cx - sd * ew * 0.45f), Y(ey - eh * 1.45f), X(cx + sd * ew * 0.55f), Y(ey - eh * 1.4f), X(outer.first + sd * 0.15f), Y(outer.second - 0.05f))
            reset(); p.style = Paint.Style.STROKE; p.color = 0xFF231816.toInt(); p.strokeWidth = S(if (b.female) 0.26f else 0.18f); c.drawPath(lid, p)
            if (b.female) for (k in 0..5) {
                val f = 0.45f + k * 0.1f
                val lx = inner.first + (outer.first - inner.first) * f
                val ly = ey - eh * (1.05f - (f - 0.7f) * (f - 0.7f) * 2f)
                c.drawLine(X(lx), Y(ly), X(lx + sd * 0.25f), Y(ly - 0.35f), p)
            }
            reset()
            softLine(curve(cx - sd * ew * 0.8f, ey - eh * 1.25f, cx, ey - eh * 2.3f, cx + sd * ew * 0.9f, ey - eh * 1.3f), withA(sh, 110), 0.18f, 0.12f)
            softLine(curve(cx - sd * ew * 0.6f, ey + eh * 1.0f, cx, ey + eh * 1.35f, cx + sd * ew * 0.8f, ey + eh * 0.6f), withA(sh, 70), 0.14f, 0.1f)
            // eyebrow: many short hair strokes along a curve
            val by = ey - eh - hh * 0.075f
            val thick = 0.25f + look.brows * 0.16f
            val bc = shade(look.hairColor, 0.85f)
            reset(); p.style = Paint.Style.STROKE; p.color = withA(bc, 200); p.strokeWidth = S(0.09f)
            val rnd = Random(sd * 31 + look.brows)
            for (k in 0..40) {
                val f = k / 40f
                val bx = cx - sd * ew * 1.05f + sd * f * ew * 2.25f
                val arch = by + 0.35f - sin(f * Math.PI.toFloat() * 0.85f) * 0.75f
                val tw = thick * (1.25f - f * 0.7f)
                val yy = arch + (rnd.nextFloat() - 0.5f) * tw
                c.drawLine(X(bx), Y(yy + tw * 0.4f), X(bx + sd * 0.35f), Y(yy - tw * 0.3f), p)
            }
            reset()
        }
    }

    private fun nose(skin: Int) {
        val sh = shadowOf(skin)
        val top = hh * 0.55f; val tip = hh * 0.73f
        softLine(curve(-hw * 0.09f, top, -hw * 0.12f, (top + tip) / 2, -hw * 0.16f, tip - 0.3f), withA(sh, 120), 0.45f, 0.4f)
        softLine(line(hw * 0.05f, top, hw * 0.06f, tip - 1f), withA(Color.WHITE, 60), 0.5f, 0.4f)
        softBlob(0f, tip - 0.4f, hw * 0.12f, hh * 0.025f, withA(Color.WHITE, 60), 0.4f)
        softBlob(0f, tip + 0.5f, hw * 0.2f, hh * 0.02f, withA(sh, 120), 0.4f)
        for (sd in intArrayOf(-1, 1)) {
            softBlob(sd * hw * 0.09f, tip + 0.15f, hw * 0.05f, hh * 0.013f, withA(0xFF3A2220.toInt(), 170), 0.12f)
            softLine(curve(sd * hw * 0.18f, tip - 0.8f, sd * hw * 0.24f, tip, sd * hw * 0.13f, tip + 0.3f), withA(sh, 140), 0.18f, 0.12f)
        }
    }

    private fun mouth(look: Look) {
        val my = hh * 0.84f; val mw = hw * (if (b.female) 0.31f else 0.33f)
        val up = if (b.female) 0.85f else 0.6f
        val low = if (b.female) 1.1f else 0.8f
        val upper = Path()
        upper.moveTo(X(-mw), Y(my))
        upper.cubicTo(X(-mw * 0.6f), Y(my - up * 0.7f), X(-mw * 0.25f), Y(my - up), X(0f), Y(my - up * 0.7f))
        upper.cubicTo(X(mw * 0.25f), Y(my - up), X(mw * 0.6f), Y(my - up * 0.7f), X(mw), Y(my))
        upper.quadTo(X(0f), Y(my + 0.15f), X(-mw), Y(my)); upper.close()
        val lower = Path()
        lower.moveTo(X(-mw * 0.95f), Y(my + 0.05f))
        lower.quadTo(X(0f), Y(my + 0.25f), X(mw * 0.95f), Y(my + 0.05f))
        lower.cubicTo(X(mw * 0.6f), Y(my + low * 1.1f), X(-mw * 0.6f), Y(my + low * 1.1f), X(-mw * 0.95f), Y(my + 0.05f)); lower.close()
        reset(); p.color = shade(look.lips, 0.85f); c.drawPath(upper, p)
        p.shader = LinearGradient(0f, Y(my), 0f, Y(my + low), look.lips, shade(look.lips, 0.8f), Shader.TileMode.CLAMP)
        c.drawPath(lower, p); reset()
        softBlob(0f, my + low * 0.4f, mw * 0.35f, low * 0.18f, withA(Color.WHITE, 70), 0.25f)
        softLine(curve(-mw, my, 0f, my + 0.2f, mw, my), withA(0xFF2A1414.toInt(), 200), 0.14f, 0.05f)
        softBlob(0f, my + low + 0.8f, mw * 0.5f, 0.35f, withA(shadowOf(look.skin), 90), 0.4f)
    }

    private fun facialHair(look: Look) {
        val kind = look.facialHair
        if (kind == "none") return
        val color = look.hairColor
        val jawPath = smooth(listOf(
            -hw * 0.98f to hh * 0.55f, -hw * 0.9f to hh * 0.75f, -hw * 0.6f to hh * 0.95f, 0f to hh * 1.05f, hw * 0.6f to hh * 0.95f, hw * 0.9f to hh * 0.75f,
            hw * 0.98f to hh * 0.55f, hw * 0.8f to hh * 0.66f, hw * 0.45f to hh * 0.77f, 0f to hh * 0.765f, -hw * 0.45f to hh * 0.77f, -hw * 0.8f to hh * 0.66f,
        ), t = 0.4f)
        val my = hh * 0.84f; val mw = hw * 0.36f
        val moustache = smooth(listOf(-mw to my + 0.1f, -mw * 0.6f to my - 1.1f, 0f to my - 1.0f, mw * 0.6f to my - 1.1f, mw to my + 0.1f, 0f to my - 0.35f), t = 0.4f)
        val rnd = Random(7)
        fun stipple(clip: Path, density: Int, alpha: Int, len: Float) {
            c.save(); c.clipPath(clip)
            reset(); p.style = Paint.Style.STROKE; p.strokeWidth = S(0.07f); p.color = withA(color, alpha)
            val bx0 = -hw; val bx1 = hw
            repeat(density) {
                val x = bx0 + rnd.nextFloat() * (bx1 - bx0); val y = hh * 0.5f + rnd.nextFloat() * hh * 0.6f
                c.drawLine(X(x), Y(y), X(x + (rnd.nextFloat() - 0.5f) * len * 0.6f), Y(y + len), p)
            }
            c.restore(); reset()
        }
        when (kind) {
            "stubble" -> { stipple(jawPath, 900, 120, 0.12f); stipple(moustache, 250, 130, 0.12f) }
            "mustache" -> { reset(); p.color = withA(color, 230); c.drawPath(moustache, p); stipple(moustache, 300, 255, 0.35f) }
            "goatee" -> {
                val g = smooth(listOf(-mw * 0.7f to hh * 0.88f, mw * 0.7f to hh * 0.88f, mw * 0.55f to hh * 1.02f, 0f to hh * 1.07f, -mw * 0.55f to hh * 1.02f), t = 0.4f)
                reset(); p.color = withA(color, 230); c.drawPath(g, p); c.drawPath(moustache, p)
                stipple(g, 300, 255, 0.4f); stipple(jawPath, 400, 70, 0.1f)
            }
            "short_beard", "full_beard" -> {
                val beard = Path(jawPath)
                if (kind == "full_beard") beard.addOval(RectF(X(-hw * 0.62f), Y(hh * 0.85f), X(hw * 0.62f), Y(hh * 1.18f)), Path.Direction.CW)
                reset(); p.color = withA(color, if (kind == "full_beard") 245 else 190); c.drawPath(beard, p); c.drawPath(moustache, p)
                stipple(beard, 900, 255, if (kind == "full_beard") 0.7f else 0.35f)
                softLine(beard, withA(shade(color, 0.6f), 120), 0.8f, 0.6f)
                // lips stay visible
                reset(); p.color = shade(look.lips, 0.8f)
                c.drawOval(RectF(X(-mw * 0.7f), Y(my - 0.15f), X(mw * 0.7f), Y(my + 0.8f)), p)
            }
        }
    }

    // ------------------------------------------------------------------ hair

    private fun hairFill(path: Path, color: Int, seed: Int, crownY: Float, bottomY: Float, curly: Boolean, flowDown: Boolean = true) {
        reset()
        p.shader = LinearGradient(X(-hw * 1.4f), 0f, X(hw * 1.4f), 0f, intArrayOf(shade(color, 0.7f), color, shade(color, 1.12f), color, shade(color, 0.72f)), null, Shader.TileMode.CLAMP)
        c.drawPath(path, p); reset()
        c.save(); c.clipPath(path)
        val rnd = Random(seed)
        reset(); p.style = Paint.Style.STROKE
        val n = 140
        for (k in 0 until n) {
            val light = rnd.nextBoolean()
            p.color = if (light) withA(shade(color, 1.45f), 55) else withA(shade(color, 0.55f), 70)
            p.strokeWidth = S(0.06f + rnd.nextFloat() * 0.12f)
            val x0 = (rnd.nextFloat() - 0.5f) * hw * 3.2f
            val path2 = Path()
            if (flowDown) {
                val y0 = crownY + rnd.nextFloat() * 2f
                path2.moveTo(X(x0 * 0.3f), Y(y0))
                val wig = if (curly) 1.6f else 0.4f
                val segs = 6
                var px = x0 * 0.3f; var py = y0
                for (q in 1..segs) {
                    val ty = y0 + (bottomY - y0) * q / segs
                    val tx = x0 * (0.3f + 0.7f * min(1f, q / 2f)) + (rnd.nextFloat() - 0.5f) * wig
                    path2.quadTo(X((px + tx) / 2 + (if (curly) (if (q % 2 == 0) wig else -wig) else 0f)), Y((py + ty) / 2), X(tx), Y(ty))
                    px = tx; py = ty
                }
            } else {
                path2.moveTo(X(x0 * 0.2f), Y(crownY))
                path2.quadTo(X(x0 * 0.8f), Y(crownY + (bottomY - crownY) * 0.3f), X(x0), Y(bottomY))
            }
            c.drawPath(path2, p)
        }
        reset()
        softBlob(-hw * 0.25f, crownY + (bottomY - crownY) * 0.18f, hw * 0.55f, hh * 0.06f, withA(Color.WHITE, 55), 1.0f) // sheen
        softLine(path, withA(shade(color, 0.45f), 120), 1.2f, 0.9f)
        c.restore()
    }

    private fun backBottomY(st: HairStyle) = b.chinY + (st.length ?: -99f)

    fun hairBack(st: HairStyle, color: Int) {
        when (st.extra) {
            Extra.PONYTAIL -> {
                val t = smooth(listOf(hw * 0.4f to hh * 0.3f, hw * 1.5f to hh * 0.45f, hw * 1.45f to hh * 1.3f, hw * 1.05f to hh * 1.95f, hw * 1.15f to hh * 1.2f, hw * 0.5f to hh * 0.6f))
                hairFill(t, color, 11, hh * 0.3f, hh * 1.9f, st.texture != Texture.STRAIGHT)
            }
            Extra.BUN_LOW -> hairFill(smooth((0..7).map { k -> val a = k * Math.PI / 4; (hw * 0.75f + cos(a).toFloat() * hw * 0.42f) to (hh * 0.85f + sin(a).toFloat() * hw * 0.38f) }), color, 12, hh * 0.6f, hh * 1.1f, true, false)
            else -> {}
        }
        val len = st.length ?: return
        val bottom = backBottomY(st)
        val wTop = hw + st.sides
        val wBot = if (len > 12) min(b.shoulderOuterW * 0.45f, wTop * 1.18f) + st.sides * 0.3f else wTop * 0.98f
        val pts = ArrayList<Pair<Float, Float>>()
        pts += -wTop to hh * 0.35f
        pts += -wTop * 0.75f to -st.volume * 0.85f
        pts += 0f to -st.volume - hh * 0.04f
        pts += wTop * 0.75f to -st.volume * 0.85f
        pts += wTop to hh * 0.35f
        val steps = 8
        for (k in 1..steps) {
            val f = k / steps.toFloat()
            val wob = when (st.texture) { Texture.WAVY -> sin(f * 9f) * 0.9f; Texture.CURLY, Texture.COILY -> if (k % 2 == 0) 1.1f else -0.2f; else -> 0f }
            pts += (wTop + (wBot - wTop) * f + wob) to (hh * 0.35f + (bottom - hh * 0.35f) * f)
        }
        val tips = if (st.texture == Texture.STRAIGHT || st.texture == Texture.LOCS) 3 else 6
        for (k in 1 until tips) pts += (wBot - 2 * wBot * k / tips) to bottom + (if (k % 2 == 0) 1.6f else 0.4f)
        for (k in steps downTo 1) {
            val f = k / steps.toFloat()
            val wob = when (st.texture) { Texture.WAVY -> sin(f * 9f + 1f) * 0.9f; Texture.CURLY, Texture.COILY -> if (k % 2 == 0) 1.1f else -0.2f; else -> 0f }
            pts += -(wTop + (wBot - wTop) * f + wob) to (hh * 0.35f + (bottom - hh * 0.35f) * f)
        }
        val path = smooth(pts, t = 0.45f)
        hairFill(path, shade(color, 0.85f), st.id.hashCode(), -st.volume, bottom, st.texture == Texture.CURLY || st.texture == Texture.COILY)
        if (st.texture == Texture.LOCS) {
            c.save(); c.clipPath(path); reset(); p.style = Paint.Style.STROKE; p.strokeWidth = S(0.25f); p.color = withA(shade(color, 0.5f), 160)
            var x = -wBot + 1.2f
            while (x < wBot - 1f) { c.drawLine(X(x * 0.95f), Y(hh * 0.5f), X(x), Y(bottom - 0.5f), p); x += 1.5f }
            c.restore(); reset()
        }
    }

    fun hairFront(st: HairStyle, color: Int) {
        if (st.id == "bald") return
        val vol = st.volume
        val earY = hh * (if (st.length != null && st.length >= -3f) 0.6f else 0.47f)
        val tight = st.extra == Extra.UNDERCUT || st.extra == Extra.MOHAWK
        val outer = hw + if (tight) 0.15f else st.sides * 0.7f + 0.3f

        if (st.close || tight) {
            // buzzed: stippled hair shadow following the hairline
            val cap = cap(hw + 0.12f, 0.25f, hh * 0.5f, Fringe.NONE)
            reset(); p.color = withA(color, if (st.close) 110 else 80); c.drawPath(cap, p)
            c.save(); c.clipPath(cap); reset(); p.style = Paint.Style.STROKE; p.strokeWidth = S(0.06f); p.color = withA(shade(color, 0.7f), 160)
            val rnd = Random(5)
            repeat(900) { val x = (rnd.nextFloat() - 0.5f) * hw * 2.2f; val y = -0.5f + rnd.nextFloat() * hh * 0.55f; c.drawLine(X(x), Y(y), X(x), Y(y + 0.15f), p) }
            c.restore(); reset()
            if (st.close) return
        }
        if (st.extra == Extra.MOHAWK) {
            val m = smooth(listOf(-1.8f to hh * 0.3f, -1.5f to -vol * 0.7f, 0f to -vol, 1.5f to -vol * 0.7f, 1.8f to hh * 0.3f), t = 0.35f)
            hairFill(m, color, 3, -vol, hh * 0.3f, false, false)
            return
        }
        val cap = if (st.extra == Extra.UNDERCUT) cap(hw * 0.94f, vol, hh * 0.3f, st.fringe) else cap(outer, vol, earY, st.fringe)
        hairFill(cap, color, st.id.hashCode() + 1, -vol, hh * 0.45f, st.texture == Texture.CURLY || st.texture == Texture.COILY, flowDown = false)
        if (st.texture == Texture.CURLY || st.texture == Texture.COILY) {
            val r = if (st.texture == Texture.COILY) 1.7f else 1.25f
            val n = if (st.texture == Texture.COILY) 15 else 10
            val curls = Path()
            for (i in 0 until n) {
                val a = Math.PI * (0.04 + 0.92 * i / (n - 1))
                val x = -cos(a).toFloat() * (outer + 0.1f); val y = hh * 0.45f - sin(a).toFloat() * (hh * 0.45f + vol)
                curls.addCircle(X(x), Y(y), S(r), Path.Direction.CW)
            }
            hairFill(curls, color, 21, -vol - r, hh * 0.45f, true, false)
        }
        if (st.faceFrame && st.length != null) {
            val bottom = backBottomY(st).let { if (st.length > 12) min(it, b.chestY + 2f) else it }
            for (sd in intArrayOf(-1, 1)) {
                val wave = if (st.texture == Texture.WAVY) 0.9f else 0f
                val xIn = hw * 0.74f; val xOut = outer + st.sides * 0.2f
                val pts = listOf(
                    sd * xIn to hh * 0.28f, sd * xOut to hh * 0.38f, sd * (xOut + wave) to hh * 0.8f,
                    sd * (xOut + st.sides * 0.3f - wave) to (hh + bottom) / 2, sd * (xOut + st.sides * 0.2f) to bottom,
                    sd * (xOut - st.sides * 0.7f - 0.8f) to bottom - 0.6f, sd * (hw * 0.97f) to (hh + bottom) / 2, sd * hw * 0.9f to hh * 0.8f, sd * xIn to hh * 0.5f,
                )
                hairFill(smooth(pts, t = 0.45f), color, sd * 9, hh * 0.28f, bottom, st.texture != Texture.STRAIGHT)
            }
        }
        when (st.extra) {
            Extra.BUN_TOP -> hairFill(circle(0f, -vol - hw * 0.25f, hw * 0.42f), color, 31, -vol - hw * 0.7f, -vol + hw * 0.2f, true, false)
            Extra.SPACE_BUNS -> for (sd in intArrayOf(-1, 1)) hairFill(circle(sd * hw * 0.7f, -vol + 0.5f, hw * 0.36f), color, 32 + sd, -vol - hw * 0.4f, -vol + hw * 0.9f, true, false)
            Extra.TWO_BRAIDS -> for (sd in intArrayOf(-1, 1)) {
                val x = sd * hw * 0.95f
                var y = hh * 0.55f
                val end = b.chestY + 4f
                while (y < end) { hairFill(oval(x, y + 1.3f, 1.35f, 1.4f), color, (y * 10).toInt(), y, y + 2.7f, false); y += 2.1f }
                reset(); p.color = 0xFFE05A7A.toInt(); c.drawRoundRect(RectF(X(x - 1f), Y(end + 0.3f), X(x + 1f), Y(end + 1.1f)), S(0.3f), S(0.3f), p)
            }
            else -> {}
        }
    }

    private fun circle(cx: Float, cy: Float, r: Float) = Path().apply { addCircle(X(cx), Y(cy), S(r), Path.Direction.CW) }
    private fun oval(cx: Float, cy: Float, rx: Float, ry: Float) = Path().apply { addOval(RectF(X(cx - rx), Y(cy - ry), X(cx + rx), Y(cy + ry)), Path.Direction.CW) }

    /** The hair cap over the top of the head; its lower edge is the hairline / fringe. */
    private fun cap(outer: Float, vol: Float, earY: Float, fringe: Fringe): Path {
        val pts = ArrayList<Pair<Float, Float>>()
        pts += -outer to earY
        pts += -outer * 1.02f to hh * 0.15f
        pts += -outer * 0.72f to -vol * 0.9f
        pts += 0f to -vol - hh * 0.05f
        pts += outer * 0.72f to -vol * 0.9f
        pts += outer * 1.02f to hh * 0.15f
        pts += outer to earY
        pts += hw * 0.88f to earY
        pts += hw * 0.86f to hh * 0.36f
        when (fringe) {
            Fringe.NONE -> { pts += hw * 0.5f to hh * 0.23f; pts += 0f to hh * 0.21f; pts += -hw * 0.5f to hh * 0.23f }
            Fringe.SIDE -> { pts += hw * 0.45f to hh * 0.24f; pts += 0f to hh * 0.3f; pts += -hw * 0.45f to hh * 0.38f; pts += -hw * 0.75f to hh * 0.4f }
            Fringe.STRAIGHT -> { pts += hw * 0.8f to hh * 0.41f; pts += 0f to hh * 0.43f; pts += -hw * 0.8f to hh * 0.41f }
            Fringe.CURTAIN -> { pts += hw * 0.55f to hh * 0.4f; pts += hw * 0.12f to hh * 0.26f; pts += 0f to hh * 0.2f; pts += -hw * 0.12f to hh * 0.26f; pts += -hw * 0.55f to hh * 0.4f }
            Fringe.SPIKY -> for (i in 0..8) pts += (hw * 0.8f - hw * 1.6f * i / 8) to (if (i % 2 == 0) hh * 0.22f else hh * 0.32f)
            Fringe.SWEPT_UP -> { pts += hw * 0.5f to hh * 0.15f; pts += 0f to hh * 0.12f; pts += -hw * 0.5f to hh * 0.15f }
        }
        pts += -hw * 0.86f to hh * 0.36f
        pts += -hw * 0.88f to earY
        return smooth(pts, t = 0.35f)
    }

    companion object {
        fun shade(c: Int, f: Float): Int {
            val r = (Color.red(c) * f).toInt().coerceIn(0, 255)
            val g = (Color.green(c) * f).toInt().coerceIn(0, 255)
            val b = (Color.blue(c) * f).toInt().coerceIn(0, 255)
            return Color.argb(Color.alpha(c), r, g, b)
        }
        fun withA(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
        /** Warm, slightly saturated shadow tone for skin. */
        fun shadowOf(skin: Int): Int {
            val r = Color.red(skin); val g = Color.green(skin); val b = Color.blue(skin)
            return Color.rgb((r * 0.7f).toInt(), (g * 0.55f).toInt(), (b * 0.5f).toInt())
        }
    }
}
