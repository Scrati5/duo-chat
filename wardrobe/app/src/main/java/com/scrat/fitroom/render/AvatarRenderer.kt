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

        // ground shadow
        p.color = Color.BLACK; p.shader = RadialGradient(X(0f), Y(b.floorY), b.hipW * 0.9f * s, Color.argb(70, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.save(); c.scale(1f, 0.18f, X(0f), Y(b.floorY))
        c.drawCircle(X(0f), Y(b.floorY), b.hipW * 0.9f * s, p)
        c.restore(); p.shader = null

        val worn0 = outfit?.slots ?: emptyMap()
        fun has(slot: Slot) = worn0[slot]?.let { id -> wardrobe[id]?.takeIf { !it.deleted } } != null
        val art = HumanArt(c, b, s, ox, oy)
        art.hairBack(style, look.hairColor)
        art.body(look.skin)
        art.underwear(showBottom = !has(Slot.BOTTOM) && !has(Slot.DRESS), showTop = !has(Slot.TOP) && !has(Slot.DRESS) && !has(Slot.OUTER))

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

        art.head(look)
        art.hairFront(style, look.hairColor)
        garment(Slot.HAT)?.let { g -> garments(g.image)?.let { drawGarment(c, a, g, it, showStrain) } }
    }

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
