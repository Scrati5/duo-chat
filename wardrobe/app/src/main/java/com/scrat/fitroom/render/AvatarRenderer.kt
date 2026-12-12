package com.scrat.fitroom.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.scrat.fitroom.data.Avatar
import com.scrat.fitroom.data.Garment
import com.scrat.fitroom.data.Outfit
import com.scrat.fitroom.data.Slot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A loaded garment photo and its shape analysis. */
class LoadedGarment(val bitmap: Bitmap, val shape: GarmentShape)

/**
 * Draws an avatar (and whatever it's wearing) on an android Canvas. Everything is computed in body
 * centimetres and mapped to pixels with [scale] px/cm; the head top sits at [topPx], centre line at [cxPx].
 */
class AvatarRenderer {
    private val fitCache = object : LinkedHashMap<String, FitResult>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FitResult>?) = size > 40
    }

    fun fitFor(a: Avatar, g: Garment, lg: LoadedGarment): FitResult {
        val key = "${g.id}:${g.updatedMs}:${a.body.hashCode()}:${a.gender}:${lg.bitmap.width}"
        return synchronized(fitCache) { fitCache.getOrPut(key) { FitEngine.fit(g, lg.shape, BodyModel(a.body, a.gender), a.gender) } }
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var s = 1f
    private var ox = 0f
    private var oy = 0f
    private fun X(cm: Float) = ox + cm * s
    private fun Y(cm: Float) = oy + cm * s

    /**
     * @param garments resolver for worn garments (null while a photo is still loading / syncing).
     */
    fun draw(
        c: Canvas, a: Avatar, outfit: Outfit?, wardrobe: Map<String, Garment>,
        garments: (String) -> LoadedGarment?, cxPx: Float, topPx: Float, scale: Float,
        showStrain: Boolean = true,
    ) {
        s = scale; ox = cxPx; oy = topPx
        val b = BodyModel(a.body, a.gender)
        val look = a.look
        val style = Styles.hair(look.hair)
        val skin = look.skin
        val skinDark = shade(skin, 0.78f)

        // ground shadow
        p.color = Color.BLACK; p.shader = RadialGradient(X(0f), Y(b.floorY), b.hipW * 0.9f * s, Color.argb(70, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.save(); c.scale(1f, 0.18f, X(0f), Y(b.floorY))
        c.drawCircle(X(0f), Y(b.floorY), b.hipW * 0.9f * s, p)
        c.restore(); p.shader = null

        drawHairBack(c, b, style, look.hairColor)
        drawBody(c, b, skin, skinDark)
        drawUnderwear(c, b, outfit, a)

        // clothes
        val worn = outfit?.slots ?: emptyMap()
        fun garment(slot: Slot) = worn[slot]?.let { id -> wardrobe[id]?.takeIf { !it.deleted } }
        val order = buildList {
            add(Slot.SHOES)
            if (outfit?.tucked == true) { add(Slot.TOP); add(Slot.BOTTOM) } else { add(Slot.BOTTOM); add(Slot.TOP) }
            add(Slot.DRESS); add(Slot.OUTER)
        }
        for (slot in order) {
            val g = garment(slot) ?: continue
            val lg = garments(g.image) ?: continue
            drawGarment(c, a, g, lg, showStrain)
        }

        drawHead(c, b, look, skin, skinDark)
        drawHairFront(c, b, style, look.hairColor)
        garment(Slot.HAT)?.let { g -> garments(g.image)?.let { drawGarment(c, a, g, it, showStrain) } }
    }

    // ------------------------------------------------------------------ body

    private fun limbShader(x0: Float, y0: Float, x1: Float, y1: Float, base: Int, dark: Int) =
        LinearGradient(x0, y0, x1, y1, intArrayOf(dark, base, base, shade(base, 0.9f)), floatArrayOf(0f, 0.3f, 0.65f, 1f), Shader.TileMode.CLAMP)

    private fun drawBody(c: Canvas, b: BodyModel, skin: Int, dark: Int) {
        p.style = Paint.Style.FILL
        // legs
        for (side in intArrayOf(-1, 1)) {
            val path = Path()
            val ys = sample(b.crotchY - 3f, b.ankleY + 1.5f, 26)
            ys.forEachIndexed { i, y ->
                val x = side * b.legCenterAt(y) - side * b.legWidthAt(y) / 2f
                if (i == 0) path.moveTo(X(x), Y(y)) else path.lineTo(X(x), Y(y))
            }
            ys.reversed().forEach { y -> path.lineTo(X(side * b.legCenterAt(y) + side * b.legWidthAt(y) / 2f), Y(y)) }
            path.close()
            val cx = side * b.legCenterAt(b.kneeY)
            p.color = Color.BLACK; p.shader = limbShader(X(cx - b.thighW / 2), 0f, X(cx + b.thighW / 2), 0f, skin, dark)
            c.drawPath(path, p)
            // foot
            val fx = side * b.legCenterAt(b.floorY) + side * 1.2f
            p.shader = null; p.color = shade(skin, 0.95f)
            c.drawOval(RectF(X(fx - b.ankleW * 0.75f), Y(b.ankleY - 1f), X(fx + b.ankleW * 0.75f), Y(b.floorY + 0.4f)), p)
        }
        // torso + neck
        val path = Path()
        val ys = sample(b.chinY - 2f, b.crotchY + 1.5f, 40)
        ys.forEachIndexed { i, y ->
            val w = b.tube(min(y, b.crotchY)).width / 2f
            if (i == 0) path.moveTo(X(-w), Y(y)) else path.lineTo(X(-w), Y(y))
        }
        // crotch curve
        path.lineTo(X(0f), Y(b.crotchY + 2f))
        ys.reversed().forEach { y -> path.lineTo(X(b.tube(min(y, b.crotchY)).width / 2f), Y(y)) }
        path.close()
        p.color = Color.BLACK; p.shader = LinearGradient(X(-b.hipW / 2), 0f, X(b.hipW / 2), 0f, intArrayOf(dark, skin, skin, shade(skin, 0.88f)), floatArrayOf(0f, 0.28f, 0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        // arms
        for (side in intArrayOf(-1, 1)) {
            val path = Path()
            val n = 18
            val left = ArrayList<Pair<Float, Float>>(); val right = ArrayList<Pair<Float, Float>>()
            val ang = Math.toRadians(b.armAngleDeg.toDouble())
            val nx = kotlin.math.cos(ang).toFloat(); val ny = -kotlin.math.sin(ang).toFloat() * side
            for (i in 0..n) {
                val along = b.body.armCm * i / n
                val (x, y) = b.armPoint(side, along)
                val w = b.armWidthAt(along) / 2f
                left += (x - nx * w * side) to (y - ny * w * side)
                right += (x + nx * w * side) to (y + ny * w * side)
            }
            path.moveTo(X(left[0].first), Y(left[0].second - 2f))
            left.forEach { path.lineTo(X(it.first), Y(it.second)) }
            right.reversed().forEach { path.lineTo(X(it.first), Y(it.second)) }
            path.close()
            val (sx, sy) = b.armPoint(side, 0f)
            p.color = Color.BLACK; p.shader = limbShader(X(sx - side * b.upperArmW() / 2), Y(sy), X(sx + side * b.upperArmW() / 2), Y(sy), skin, dark)
            c.drawPath(path, p)
            c.drawCircle(X(sx), Y(sy), b.upperArmW() / 2f * s, p)
            // hand
            val (hx, hy) = b.armPoint(side, b.body.armCm + b.handLen * 0.45f)
            p.shader = null; p.color = shade(skin, 0.96f)
            c.save(); c.rotate(-side * b.armAngleDeg, X(hx), Y(hy))
            c.drawRoundRect(RectF(X(hx - b.armWidthAt(b.body.armCm) * 0.62f), Y(hy - b.handLen * 0.55f), X(hx + b.armWidthAt(b.body.armCm) * 0.62f), Y(hy + b.handLen * 0.5f)), 3f * s, 3f * s, p)
            c.restore()
        }
        // collarbones & navel hints
        p.style = Paint.Style.STROKE; p.strokeWidth = 0.25f * s; p.color = shade(skin, 0.86f); p.strokeCap = Paint.Cap.ROUND
        c.drawLine(X(-b.neckW * 0.4f), Y(b.shoulderY + 1f), X(-b.shoulderOuterW * 0.3f), Y(b.shoulderY + 0.2f), p)
        c.drawLine(X(b.neckW * 0.4f), Y(b.shoulderY + 1f), X(b.shoulderOuterW * 0.3f), Y(b.shoulderY + 0.2f), p)
        p.style = Paint.Style.FILL; p.color = shade(skin, 0.8f)
        c.drawOval(RectF(X(-0.4f), Y(b.waistY + 2f), X(0.4f), Y(b.waistY + 2.9f)), p)
    }

    private fun drawUnderwear(c: Canvas, b: BodyModel, outfit: Outfit?, a: Avatar) {
        val slots = outfit?.slots ?: emptyMap()
        val col = if (b.female) 0xFFE9E4EC.toInt() else 0xFF3A3F4A.toInt()
        p.shader = null; p.style = Paint.Style.FILL; p.color = col
        if (!slots.containsKey(Slot.BOTTOM) && !slots.containsKey(Slot.DRESS)) {
            val top = b.hipY - 3f
            val path = Path()
            path.moveTo(X(-b.tube(top).width / 2), Y(top))
            path.lineTo(X(b.tube(top).width / 2), Y(top))
            path.lineTo(X(b.tube(b.crotchY).width / 2 + 0.2f), Y(b.crotchY - 1f))
            path.lineTo(X(b.legCenterAt(b.crotchY) - b.thighW * 0.1f), Y(b.crotchY + (if (b.female) 1.5f else 5f)))
            path.lineTo(X(0f), Y(b.crotchY + 1.6f))
            path.lineTo(X(-b.legCenterAt(b.crotchY) + b.thighW * 0.1f), Y(b.crotchY + (if (b.female) 1.5f else 5f)))
            path.lineTo(X(-b.tube(b.crotchY).width / 2 - 0.2f), Y(b.crotchY - 1f))
            path.close()
            c.drawPath(path, p)
        }
        if (b.female && !slots.containsKey(Slot.TOP) && !slots.containsKey(Slot.DRESS) && !slots.containsKey(Slot.OUTER)) {
            val w = b.chestW / 2f
            val y0 = b.chestY - 4f; val y1 = b.underbustY + 0.5f
            val path = Path()
            path.moveTo(X(-w), Y(y0 + 1f))
            path.quadTo(X(-w * 0.5f), Y(y0 - 2f), X(0f), Y(y0 + 2.5f))
            path.quadTo(X(w * 0.5f), Y(y0 - 2f), X(w), Y(y0 + 1f))
            path.lineTo(X(b.underbustW / 2 + 0.3f), Y(y1)); path.lineTo(X(-b.underbustW / 2 - 0.3f), Y(y1)); path.close()
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.5f * s
            c.drawLine(X(-w * 0.75f), Y(y0 + 0.5f), X(-b.neckW * 0.7f), Y(b.shoulderY), p)
            c.drawLine(X(w * 0.75f), Y(y0 + 0.5f), X(b.neckW * 0.7f), Y(b.shoulderY), p)
            p.style = Paint.Style.FILL
        }
    }

    // ------------------------------------------------------------------ head & face

    private fun drawHead(c: Canvas, b: BodyModel, look: com.scrat.fitroom.data.Look, skin: Int, dark: Int) {
        val hw = b.headW / 2f; val hh = b.headH
        // neck (over collars)
        p.color = Color.BLACK; p.shader = LinearGradient(X(-b.neckW / 2), 0f, X(b.neckW / 2), 0f, intArrayOf(dark, skin, shade(skin, 0.92f)), null, Shader.TileMode.CLAMP)
        c.drawRect(RectF(X(-b.neckW / 2), Y(hh * 0.8f), X(b.neckW / 2), Y(b.chinY + 2.5f)), p)
        p.shader = null; p.color = shade(skin, 0.82f)
        c.drawOval(RectF(X(-b.neckW / 2), Y(b.chinY - 0.4f), X(b.neckW / 2), Y(b.chinY + 2.2f)), p) // chin shadow
        // ears
        p.color = shade(skin, 0.95f)
        c.drawOval(RectF(X(-hw - 1.2f), Y(hh * 0.42f), X(-hw + 1f), Y(hh * 0.66f)), p)
        c.drawOval(RectF(X(hw - 1f), Y(hh * 0.42f), X(hw + 1.2f), Y(hh * 0.66f)), p)
        // head shape: cranium + jaw
        val head = Path()
        head.moveTo(X(-hw), Y(hh * 0.45f))
        head.cubicTo(X(-hw), Y(-hh * 0.08f), X(hw), Y(-hh * 0.08f), X(hw), Y(hh * 0.45f))
        val jaw = if (b.female) 0.62f else 0.72f
        head.cubicTo(X(hw), Y(hh * 0.78f), X(hw * jaw), Y(hh * 0.95f), X(0f), Y(hh))
        head.cubicTo(X(-hw * jaw), Y(hh * 0.95f), X(-hw), Y(hh * 0.78f), X(-hw), Y(hh * 0.45f))
        head.close()
        p.color = Color.BLACK; p.shader = LinearGradient(X(-hw), 0f, X(hw), 0f, intArrayOf(shade(skin, 0.86f), skin, skin, shade(skin, 0.9f)), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(head, p); p.shader = null

        // eyes
        val ey = hh * 0.53f; val ex = hw * 0.4f
        val ew = hw * 0.27f; val eh = hw * (if (b.female) 0.15f else 0.12f)
        for (side in intArrayOf(-1, 1)) {
            val cx = side * ex
            p.color = Color.WHITE
            c.drawOval(RectF(X(cx - ew), Y(ey - eh), X(cx + ew), Y(ey + eh)), p)
            p.color = look.eyes
            c.drawCircle(X(cx), Y(ey), eh * 0.95f * s, p)
            p.color = Color.argb(255, 15, 12, 12)
            c.drawCircle(X(cx), Y(ey), eh * 0.45f * s, p)
            p.color = Color.argb(220, 255, 255, 255)
            c.drawCircle(X(cx + eh * 0.3f), Y(ey - eh * 0.35f), eh * 0.22f * s, p)
            // upper lid line
            p.style = Paint.Style.STROKE; p.strokeWidth = (if (b.female) 0.32f else 0.22f) * s; p.color = Color.argb(230, 30, 20, 20)
            c.drawArc(RectF(X(cx - ew), Y(ey - eh), X(cx + ew), Y(ey + eh)), 190f, 160f, false, p)
            // brow
            p.strokeWidth = (0.35f + look.brows * 0.22f) * s; p.color = shade(look.hairColor, 0.85f); p.strokeCap = Paint.Cap.ROUND
            val by = ey - eh - hh * 0.08f
            val path = Path(); path.moveTo(X(cx - side * ew * 1.05f), Y(by + 0.4f)); path.quadTo(X(cx + side * ew * 0.1f), Y(by - 0.7f), X(cx + side * ew * 1.15f), Y(by + 0.1f))
            c.drawPath(path, p)
            p.style = Paint.Style.FILL
        }
        // nose
        p.style = Paint.Style.STROKE; p.strokeWidth = 0.28f * s; p.color = shade(skin, 0.72f)
        val nose = Path(); nose.moveTo(X(-hw * 0.04f), Y(hh * 0.58f)); nose.quadTo(X(-hw * 0.16f), Y(hh * 0.71f), X(-hw * 0.12f), Y(hh * 0.74f)); nose.quadTo(X(0f), Y(hh * 0.77f), X(hw * 0.12f), Y(hh * 0.74f))
        c.drawPath(nose, p)
        // mouth
        p.style = Paint.Style.FILL; p.color = look.lips
        val my = hh * 0.84f; val mw = hw * 0.32f
        val mouth = Path(); mouth.moveTo(X(-mw), Y(my)); mouth.quadTo(X(0f), Y(my - 0.6f), X(mw), Y(my)); mouth.quadTo(X(0f), Y(my + (if (b.female) 1.4f else 0.9f)), X(-mw), Y(my)); mouth.close()
        c.drawPath(mouth, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 0.18f * s; p.color = shade(look.lips, 0.6f)
        c.drawLine(X(-mw), Y(my), X(mw), Y(my), p)
        p.style = Paint.Style.FILL

        drawFacialHair(c, b, look.facialHair, look.hairColor)
    }

    private fun drawFacialHair(c: Canvas, b: BodyModel, kind: String, color: Int) {
        if (kind == "none") return
        val hw = b.headW / 2f; val hh = b.headH
        val jaw = Path()
        jaw.moveTo(X(-hw), Y(hh * 0.5f))
        jaw.cubicTo(X(-hw), Y(hh * 0.82f), X(-hw * 0.72f), Y(hh * 1.02f), X(0f), Y(hh * 1.04f))
        jaw.cubicTo(X(hw * 0.72f), Y(hh * 1.02f), X(hw), Y(hh * 0.82f), X(hw), Y(hh * 0.5f))
        jaw.lineTo(X(hw * 0.85f), Y(hh * 0.62f))
        jaw.cubicTo(X(hw * 0.7f), Y(hh * 0.8f), X(hw * 0.4f), Y(hh * 0.76f), X(0f), Y(hh * 0.77f))
        jaw.cubicTo(X(-hw * 0.4f), Y(hh * 0.76f), X(-hw * 0.7f), Y(hh * 0.8f), X(-hw * 0.85f), Y(hh * 0.62f))
        jaw.close()
        val mouthHole = RectF(X(-hw * 0.34f), Y(hh * 0.8f), X(hw * 0.34f), Y(hh * 0.88f))
        p.style = Paint.Style.FILL
        when (kind) {
            "stubble" -> { p.color = withAlpha(color, 60); c.drawPath(jaw, p) }
            "short_beard", "full_beard" -> {
                p.color = withAlpha(color, if (kind == "full_beard") 255 else 200)
                if (kind == "full_beard") {
                    val big = Path(jaw); big.addOval(RectF(X(-hw * 0.6f), Y(hh * 0.85f), X(hw * 0.6f), Y(hh * 1.14f)), Path.Direction.CW)
                    c.drawPath(big, p)
                } else c.drawPath(jaw, p)
                p.color = Color.TRANSPARENT
                drawMustache(c, b, color)
                p.color = 0xFF000000.toInt() // mouth gap
                p.color = withAlpha(shade(color, 0.6f), 160)
                c.drawOval(mouthHole, p)
            }
            "mustache" -> drawMustache(c, b, color)
            "goatee" -> {
                p.color = withAlpha(color, 230)
                val g = Path(); g.addRoundRect(RectF(X(-hw * 0.28f), Y(hh * 0.88f), X(hw * 0.28f), Y(hh * 1.03f)), 2f * s, 2f * s, Path.Direction.CW)
                c.drawPath(g, p)
                drawMustache(c, b, color)
            }
        }
    }

    private fun drawMustache(c: Canvas, b: BodyModel, color: Int) {
        val hw = b.headW / 2f; val hh = b.headH
        p.color = withAlpha(color, 240)
        val m = Path()
        m.moveTo(X(-hw * 0.38f), Y(hh * 0.84f))
        m.quadTo(X(-hw * 0.2f), Y(hh * 0.75f), X(0f), Y(hh * 0.78f))
        m.quadTo(X(hw * 0.2f), Y(hh * 0.75f), X(hw * 0.38f), Y(hh * 0.84f))
        m.quadTo(X(0f), Y(hh * 0.8f), X(-hw * 0.38f), Y(hh * 0.84f))
        c.drawPath(m, p)
    }

    // ------------------------------------------------------------------ hair

    private fun hairPaint(color: Int, x0: Float, x1: Float): Paint {
        p.style = Paint.Style.FILL
        p.color = Color.BLACK; p.shader = LinearGradient(X(x0), 0f, X(x1), 0f, intArrayOf(shade(color, 0.75f), color, shade(color, 1.18f), color, shade(color, 0.8f)), null, Shader.TileMode.CLAMP)
        return p
    }

    private fun backBottomY(b: BodyModel, st: HairStyle) = b.chinY + (st.length ?: -99f)

    private fun drawHairBack(c: Canvas, b: BodyModel, st: HairStyle, color: Int) {
        val hw = b.headW / 2f
        // ponytail / low bun / space buns sit behind the head
        when (st.extra) {
            Extra.PONYTAIL -> {
                hairPaint(color, hw * 0.3f, hw * 1.6f)
                val t = Path(); t.moveTo(X(hw * 0.5f), Y(b.headH * 0.3f))
                t.cubicTo(X(hw * 1.9f), Y(b.headH * 0.4f), X(hw * 1.5f), Y(b.headH * 1.4f), X(hw * 1.1f), Y(b.headH * 1.9f))
                t.cubicTo(X(hw * 1.3f), Y(b.headH * 1.2f), X(hw * 1.1f), Y(b.headH * 0.7f), X(hw * 0.4f), Y(b.headH * 0.55f)); t.close()
                c.drawPath(t, p)
            }
            Extra.BUN_LOW -> { hairPaint(color, -hw * 0.6f, hw * 0.6f); c.drawCircle(X(hw * 0.75f), Y(b.headH * 0.85f), hw * 0.42f * s, p) }
            else -> {}
        }
        val len = st.length ?: run { p.shader = null; return }
        val bottom = backBottomY(b, st)
        val wTop = hw + st.sides
        val wBot = when {
            len > 12 -> min(b.shoulderOuterW * 0.45f, wTop * 1.15f) + st.sides * 0.3f
            else -> wTop * 0.98f
        }
        hairPaint(color, -wBot, wBot)
        val path = Path()
        path.moveTo(X(-wTop), Y(b.headH * 0.35f))
        path.cubicTo(X(-wTop), Y(-st.volume), X(wTop), Y(-st.volume), X(wTop), Y(b.headH * 0.35f))
        edge(path, wTop, wBot, b.headH * 0.35f, bottom, st.texture, side = 1)
        // bottom edge
        when (st.texture) {
            Texture.STRAIGHT -> { path.quadTo(X(0f), Y(bottom + 1.5f), X(-wBot), Y(bottom)) }
            Texture.WAVY -> { path.cubicTo(X(wBot * 0.4f), Y(bottom + 2.5f), X(-wBot * 0.4f), Y(bottom - 1.5f), X(-wBot), Y(bottom)) }
            else -> {
                val n = 6
                for (i in 1..n) {
                    val x0 = wBot - 2 * wBot * (i - 0.5f) / n; val x1 = wBot - 2 * wBot * i / n
                    path.quadTo(X(x0), Y(bottom + 2.2f), X(x1), Y(bottom))
                }
            }
        }
        edge(path, wBot, wTop, bottom, b.headH * 0.35f, st.texture, side = -1)
        path.close()
        c.drawPath(path, p)
        if (st.texture == Texture.LOCS) {
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 0.18f * s; p.color = shade(color, 0.6f)
            var x = -wBot + 1.2f
            while (x < wBot - 1f) { c.drawLine(X(x * 0.95f), Y(b.headH * 0.5f), X(x), Y(bottom - 0.5f), p); x += 1.6f }
            p.style = Paint.Style.FILL
        }
        p.shader = null
    }

    /** One side edge of a hair mass, from (x0 at yA) to (x1 at yB), textured. side +1 = right edge going down. */
    private fun edge(path: Path, x0: Float, x1: Float, yA: Float, yB: Float, t: Texture, side: Int) {
        val n = 10
        val sgn = if (side > 0) 1f else -1f
        for (i in 1..n) {
            val f = i / n.toFloat()
            val y = yA + (yB - yA) * f
            val x = x0 + (x1 - x0) * f
            val wob = when (t) {
                Texture.STRAIGHT, Texture.LOCS -> 0f
                Texture.WAVY -> sin(f * 10f) * 0.9f
                Texture.CURLY -> if (i % 2 == 0) 1.1f else -0.3f
                Texture.COILY -> if (i % 2 == 0) 0.9f else 0f
            }
            path.lineTo(X(sgn * (x + wob)), Y(y))
        }
    }

    private fun drawHairFront(c: Canvas, b: BodyModel, st: HairStyle, color: Int) {
        if (st.id == "bald") return
        val hw = b.headW / 2f; val hh = b.headH
        val vol = st.volume
        val side = st.sides
        val earY = hh * (if (st.length != null && st.length >= -3f) 0.6f else 0.47f)
        val outer = hw + if (st.extra == Extra.UNDERCUT || st.extra == Extra.MOHAWK) 0.15f else side * 0.7f + 0.3f

        if (st.extra == Extra.MOHAWK) {
            hairPaint(color, -2f, 2f)
            val m = Path(); m.moveTo(X(-1.6f), Y(hh * 0.25f))
            for (i in 0..6) { val x = -1.6f + 3.2f * i / 6; m.lineTo(X(x), Y(if (i % 2 == 0) -vol else -vol * 0.6f)) }
            m.lineTo(X(1.6f), Y(hh * 0.25f)); m.close(); c.drawPath(m, p)
            p.shader = null; p.color = withAlpha(color, 70)
            c.drawPath(capPath(b, hw + 0.1f, 0.2f, earY, Fringe.NONE), p)
            return
        }

        val cap = capPath(b, outer, vol, earY, st.fringe)
        if (st.close) { p.shader = null; p.color = withAlpha(color, 150); c.drawPath(cap, p); return }
        if (st.extra == Extra.UNDERCUT) {
            p.shader = null; p.color = withAlpha(color, 90)
            c.drawPath(capPath(b, hw + 0.15f, 0.2f, hh * 0.5f, Fringe.NONE), p)
            hairPaint(color, -hw, hw)
            c.drawPath(capPath(b, hw * 0.92f, vol, hh * 0.3f, st.fringe), p)
        } else {
            hairPaint(color, -outer, outer)
            c.drawPath(cap, p)
        }
        // texture bumps for curly/coily tops
        if (st.texture == Texture.CURLY || st.texture == Texture.COILY) {
            val r = if (st.texture == Texture.COILY) 1.6f else 1.2f
            val n = if (st.texture == Texture.COILY) 13 else 9
            for (i in 0 until n) {
                val a = Math.PI * (0.05 + 0.9 * i / (n - 1))
                val rx = outer + 0.2f; val ry = hh * 0.45f + vol
                val x = -kotlin.math.cos(a).toFloat() * rx
                val y = hh * 0.45f - kotlin.math.sin(a).toFloat() * ry
                c.drawCircle(X(x), Y(y), r * s, p)
            }
        }
        // face-framing strands in front of the shoulders
        if (st.faceFrame && st.length != null) {
            val bottom = backBottomY(b, st).let { if (st.length > 12) min(it, b.chestY + 2f) else it }
            for (sd in intArrayOf(-1, 1)) {
                val path = Path()
                val xIn = hw * 0.72f; val xOut = outer
                path.moveTo(X(sd * xIn), Y(hh * 0.3f))
                path.lineTo(X(sd * xOut), Y(hh * 0.4f))
                val wave = if (st.texture == Texture.WAVY) 1f else 0f
                path.cubicTo(X(sd * (xOut + wave + side * 0.3f)), Y(hh * 0.8f), X(sd * (xOut + side * 0.4f - wave)), Y((hh + bottom) / 2), X(sd * (xOut + side * 0.25f)), Y(bottom))
                path.lineTo(X(sd * (xOut - side * 0.6f - 0.8f)), Y(bottom - 0.5f))
                path.cubicTo(X(sd * (hw * 0.95f)), Y((hh + bottom) / 2), X(sd * hw * 0.9f), Y(hh * 0.8f), X(sd * xIn), Y(hh * 0.55f))
                path.close()
                c.drawPath(path, p)
            }
        }
        when (st.extra) {
            Extra.BUN_TOP -> c.drawCircle(X(0f), Y(-vol - hw * 0.25f), hw * 0.42f * s, p)
            Extra.SPACE_BUNS -> { c.drawCircle(X(-hw * 0.7f), Y(-vol + 0.5f), hw * 0.36f * s, p); c.drawCircle(X(hw * 0.7f), Y(-vol + 0.5f), hw * 0.36f * s, p) }
            Extra.TWO_BRAIDS -> for (sd in intArrayOf(-1, 1)) {
                val x = sd * (hw * 0.95f)
                var y = hh * 0.55f
                val end = b.chestY + 4f
                while (y < end) { c.drawOval(RectF(X(x - 1.3f), Y(y), X(x + 1.3f), Y(y + 2.6f)), p); y += 2.1f }
                p.shader = null; p.color = 0xFFE05A7A.toInt(); c.drawRect(RectF(X(x - 1f), Y(end + 0.3f), X(x + 1f), Y(end + 1.1f)), p)
                hairPaint(color, -outer, outer)
            }
            else -> {}
        }
        p.shader = null
    }

    /** The hair cap over the top of the head; the lower edge is the hairline/fringe. */
    private fun capPath(b: BodyModel, outer: Float, vol: Float, earY: Float, fringe: Fringe): Path {
        val hw = b.headW / 2f; val hh = b.headH
        val path = Path()
        path.moveTo(X(-outer), Y(earY))
        path.cubicTo(X(-outer - 0.3f), Y(-vol * 1.1f - hh * 0.05f), X(outer + 0.3f), Y(-vol * 1.1f - hh * 0.05f), X(outer), Y(earY))
        // right temple up to the hairline then across
        path.lineTo(X(hw * 0.86f), Y(earY))
        path.lineTo(X(hw * 0.86f), Y(hh * 0.36f))
        when (fringe) {
            Fringe.NONE -> path.cubicTo(X(hw * 0.6f), Y(hh * 0.2f), X(-hw * 0.6f), Y(hh * 0.2f), X(-hw * 0.86f), Y(hh * 0.36f))
            Fringe.SIDE -> { path.cubicTo(X(hw * 0.5f), Y(hh * 0.22f), X(0f), Y(hh * 0.3f), X(-hw * 0.3f), Y(hh * 0.4f)); path.cubicTo(X(-hw * 0.55f), Y(hh * 0.42f), X(-hw * 0.8f), Y(hh * 0.4f), X(-hw * 0.86f), Y(hh * 0.36f)) }
            Fringe.STRAIGHT -> { path.lineTo(X(hw * 0.8f), Y(hh * 0.4f)); path.quadTo(X(0f), Y(hh * 0.43f), X(-hw * 0.8f), Y(hh * 0.4f)) }
            Fringe.CURTAIN -> { path.cubicTo(X(hw * 0.55f), Y(hh * 0.42f), X(hw * 0.1f), Y(hh * 0.3f), X(0f), Y(hh * 0.18f)); path.cubicTo(X(-hw * 0.1f), Y(hh * 0.3f), X(-hw * 0.55f), Y(hh * 0.42f), X(-hw * 0.86f), Y(hh * 0.4f)) }
            Fringe.SPIKY -> { for (i in 0..8) { val x = hw * 0.86f - hw * 1.72f * i / 8; path.lineTo(X(x), Y(if (i % 2 == 0) hh * 0.22f else hh * 0.33f)) } }
            Fringe.SWEPT_UP -> path.cubicTo(X(hw * 0.5f), Y(hh * 0.14f), X(-hw * 0.5f), Y(hh * 0.14f), X(-hw * 0.86f), Y(hh * 0.33f))
        }
        path.lineTo(X(-hw * 0.86f), Y(earY))
        path.close()
        return path
    }

    // ------------------------------------------------------------------ garments

    private val vertsBuf = HashMap<Int, FloatArray>()

    private fun drawGarment(c: Canvas, a: Avatar, g: Garment, lg: LoadedGarment, showStrain: Boolean) {
        val fit = fitFor(a, g, lg)
        fit.mesh?.let { m ->
            val n = m.dst.size
            val v = vertsBuf.getOrPut(n) { FloatArray(n) }
            var i = 0
            while (i < n) { v[i] = X(safe(m.dst[i])); v[i + 1] = Y(safe(m.dst[i + 1])); i += 2 }
            // drawBitmapMesh maps a regular grid over the whole bitmap: build that grid from our source points
            val bw = lg.bitmap.width.toFloat(); val bh = lg.bitmap.height.toFloat()
            // our src grid spans the garment's bounding box; crop via a shader-free trick: draw the sub-rect bitmap
            val sub = subBitmap(lg, g)
            c.drawBitmapMesh(sub, m.cols, m.rows, v, 0, null, 0, meshPaint)
            if (bw < 0 || bh < 0) return
        }
        for (pl in fit.placements) {
            val r = RectF(X(pl.left), Y(pl.top), X(pl.right), Y(pl.bottom))
            if (pl.mirror) {
                c.save(); c.scale(-1f, 1f, r.centerX(), r.centerY())
                c.drawBitmap(subBitmap(lg, g), null, r, meshPaint); c.restore()
            } else c.drawBitmap(subBitmap(lg, g), null, r, meshPaint)
        }
        if (showStrain && fit.strain.isNotEmpty()) {
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            fit.strain.forEachIndexed { idx, st ->
                if (idx % 2 != 0) return@forEachIndexed
                p.strokeWidth = 0.22f * s
                p.color = Color.argb((st.amount * 70).toInt(), 0, 0, 0)
                val w = st.x1 - st.x0
                val path = Path()
                path.moveTo(X(st.x0 + w * 0.15f), Y(st.y))
                path.quadTo(X(st.x0 + w * 0.5f), Y(st.y - 0.8f), X(st.x1 - w * 0.15f), Y(st.y))
                c.drawPath(path, p)
            }
            p.style = Paint.Style.FILL
        }
    }

    private fun safe(f: Float) = if (f.isFinite()) f.coerceIn(-400f, 400f) else 0f

    private val subCache = HashMap<String, Bitmap>()

    /** The garment's bounding-box crop (the mesh's source grid spans exactly this). */
    private fun subBitmap(lg: LoadedGarment, g: Garment): Bitmap {
        val sh = lg.shape
        val key = g.image + ":" + lg.bitmap.width
        return subCache.getOrPut(key) {
            val w = max(1, sh.right - sh.left + 1); val h = max(1, sh.bottom - sh.top + 1)
            if (w == lg.bitmap.width && h == lg.bitmap.height) lg.bitmap
            else Bitmap.createBitmap(lg.bitmap, sh.left.coerceIn(0, lg.bitmap.width - 1), sh.top.coerceIn(0, lg.bitmap.height - 1),
                min(w, lg.bitmap.width - sh.left), min(h, lg.bitmap.height - sh.top))
        }
    }

    companion object {
        fun shade(c: Int, f: Float): Int {
            val r = (Color.red(c) * f).toInt().coerceIn(0, 255)
            val g = (Color.green(c) * f).toInt().coerceIn(0, 255)
            val b = (Color.blue(c) * f).toInt().coerceIn(0, 255)
            return Color.argb(Color.alpha(c), r, g, b)
        }
        fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
        fun sample(a: Float, b: Float, n: Int) = List(n + 1) { a + (b - a) * it / n }

        /** Pixels per cm and head-top offset so a body of [heightCm] fits [hPx] with room for hair and shoes. */
        fun fitScale(hPx: Float, wPx: Float, heightCm: Float): Pair<Float, Float> {
            val sc = min(hPx / (heightCm + 16f), wPx / 75f)
            return sc to (hPx - heightCm * sc) * 0.62f
        }

        @Suppress("unused") private val ident = Matrix()
    }
}
