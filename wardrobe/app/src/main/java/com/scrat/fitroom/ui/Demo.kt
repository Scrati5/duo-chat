package com.scrat.fitroom.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.scrat.fitroom.data.Garment
import com.scrat.fitroom.data.GarmentType
import com.scrat.fitroom.data.Outfit
import com.scrat.fitroom.data.Slot
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.data.WardrobeData
import com.scrat.fitroom.imaging.Cutout
import com.scrat.fitroom.render.DemoShapes
import kotlin.random.Random

/**
 * Offline demo wardrobe drawn in code (no real photos ship with the app). Used by the emulator self-test
 * and handy as a first look before photographing anything.
 */
object Demo {
    @Volatile var screen: String = ""

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private const val PX = 7f

    /** Fills a demo outline and returns the bitmap plus the outline in pixels for details. */
    private fun base(shape: List<Pair<Float, Float>>, color: Int): Pair<Bitmap, Path> {
        val (pts, w, h) = DemoShapes.pixels(shape, PX)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val path = Path().apply { moveTo(pts[0].first, pts[0].second); pts.drop(1).forEach { lineTo(it.first, it.second) }; close() }
        val c = Canvas(b)
        p.style = Paint.Style.FILL
        p.color = Color.BLACK // opaque: paint alpha would otherwise fade the gradient
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), color, AvatarShade(color, 0.8f), Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        return b to path
    }

    /** cm -> px inside a demo bitmap made by [base] (2 cm margin, centred). */
    private fun at(shape: List<Pair<Float, Float>>, xCm: Float, yCm: Float): Pair<Float, Float> {
        val half = shape.maxOf { it.first }
        val minY = shape.minOf { it.second }
        return (xCm + half + 2f) * PX to (yCm - minY + 2f) * PX
    }

    private fun stroke(c: Canvas, color: Int, w: Float = 4f) { p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = color }

    fun tee(color: Int): Bitmap {
        val s = DemoShapes.tee
        val (b, _) = base(s, color); val c = Canvas(b)
        stroke(c, AvatarShade(color, 0.65f), 6f)
        val (x0, y0) = at(s, -9f, 0f); val (x1, y1) = at(s, 9f, 0f); val (xm, ym) = at(s, 0f, 3f)
        c.drawPath(Path().apply { moveTo(x0, y0 + 4); quadTo(xm, ym + 12, x1, y1 + 4) }, p)
        val (hx0, hy) = at(s, -27f, 70f); val (hx1, _) = at(s, 27f, 70f)
        c.drawLine(hx0, hy, hx1, hy, p)
        p.style = Paint.Style.FILL
        return b
    }

    fun hoodie(color: Int): Bitmap {
        val s = DemoShapes.hoodie
        val (b, _) = base(s, color); val c = Canvas(b)
        p.style = Paint.Style.FILL; p.color = AvatarShade(color, 0.75f)
        val (px0, py0) = at(s, -11f, 46f); val (px1, py1) = at(s, 11f, 60f)
        c.drawRoundRect(RectF(px0, py0, px1, py1), 24f, 24f, p)
        val (ox0, oy0) = at(s, -7f, 0f); val (ox1, oy1) = at(s, 7f, 9f)
        c.drawOval(RectF(ox0, oy0, ox1, oy1), p)
        stroke(c, Color.WHITE, 6f)
        val (d0x, d0y) = at(s, -2.5f, 8f); val (d1x, d1y) = at(s, -2.5f, 22f)
        c.drawLine(d0x, d0y, d1x, d1y, p); c.drawLine(b.width - d0x, d0y, b.width - d1x, d1y, p)
        p.style = Paint.Style.FILL
        return b
    }

    fun jeans(color: Int, women: Boolean = false): Bitmap {
        val s = if (women) DemoShapes.jeansW else DemoShapes.jeans
        val (b, _) = base(s, color); val c = Canvas(b)
        val half = s.maxOf { it.first }
        stroke(c, 0xFFD9A441.toInt(), 5f)
        val (wx0, wy) = at(s, -half + 3f, 4f); val (wx1, _) = at(s, half - 3f, 4f)
        c.drawLine(wx0 - 10, wy, wx1 + 10, wy, p)
        val (fx, fy0) = at(s, 0f, 4f); val (_, fy1) = at(s, 0f, 20f)
        c.drawLine(fx + 18, fy0, fx + 18, fy1, p)
        val (p0x, p0y) = at(s, -half + 4f, 5f); val (p1x, p1y) = at(s, -half * 0.35f, 5f); val (pmx, pmy) = at(s, -half * 0.6f, 13f)
        c.drawPath(Path().apply { moveTo(p0x, p0y); quadTo(pmx, pmy, p1x, p1y) }, p)
        c.drawPath(Path().apply { moveTo(b.width - p0x, p0y); quadTo(b.width - pmx, pmy, b.width - p1x, p1y) }, p)
        p.style = Paint.Style.FILL; p.color = 0xFFC0C0C0.toInt(); c.drawCircle(fx, at(s, 0f, 2f).second, 8f, p)
        return b
    }

    fun skirt(color: Int): Bitmap {
        val s = DemoShapes.skirt
        val (b, _) = base(s, color); val c = Canvas(b)
        stroke(c, AvatarShade(color, 0.6f), 4f)
        for (i in -4..4) {
            val (x0, y0) = at(s, i * 3.6f, 4f); val (x1, y1) = at(s, i * 7.2f, 56f)
            c.drawLine(x0, y0, x1, y1, p)
        }
        p.style = Paint.Style.FILL; p.color = AvatarShade(color, 0.75f)
        val (a0, a1) = at(s, -17.5f, 0f); val (b0, b1) = at(s, 17.5f, 4f)
        c.drawRect(a0, a1, b0, b1, p)
        return b
    }

    fun dress(color: Int): Bitmap {
        val s = DemoShapes.dress
        val (b, path) = base(s, color); val c = Canvas(b)
        c.save(); c.clipPath(path)
        val r = Random(4); p.style = Paint.Style.FILL
        repeat(160) {
            p.color = if (it % 3 == 0) Color.argb(220, 255, 214, 102) else Color.argb(210, 255, 240, 230)
            c.drawCircle(r.nextInt(b.width).toFloat(), r.nextInt(b.height).toFloat(), 6f, p)
        }
        c.restore()
        stroke(c, AvatarShade(color, 0.6f), 4f)
        val (wx0, wy) = at(s, -19f, 40f); val (wx1, _) = at(s, 19f, 40f)
        c.drawLine(wx0, wy, wx1, wy, p)
        p.style = Paint.Style.FILL
        return b
    }

    fun sneaker(color: Int): Bitmap {
        val w = 600; val h = 300
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        p.color = Color.WHITE
        c.drawRoundRect(RectF(10f, 220f, 590f, 290f), 30f, 30f, p)
        p.color = color
        c.drawPath(Path().apply { moveTo(40f, 230f); lineTo(60f, 60f); quadTo(150f, 20f, 230f, 80f); lineTo(420f, 150f); quadTo(570f, 170f, 580f, 230f); close() }, p)
        p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = 8f
        for (i in 0..3) c.drawLine(220f + i * 40, 90f + i * 14, 250f + i * 40, 70f + i * 14 + 30, p)
        p.style = Paint.Style.FILL
        return b
    }

    fun cap(color: Int): Bitmap {
        val w = 500; val h = 260
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        p.color = color; c.drawArc(RectF(40f, 20f, 460f, 420f), 180f, 180f, true, p)
        p.color = AvatarShade(color, 0.7f); c.drawRoundRect(RectF(20f, 205f, 480f, 250f), 20f, 20f, p)
        return b
    }

    /** A "photo": the tee lying on a wooden floor, for testing the background removal end to end. */
    fun photoOfTee(): Bitmap {
        val w = 900; val h = 1100
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawColor(0xFFC9A57A.toInt())
        val r = Random(7); p.style = Paint.Style.STROKE; p.strokeWidth = 3f
        repeat(90) { p.color = Color.argb(40, 90, 60, 30); val y = r.nextInt(h).toFloat(); c.drawLine(0f, y, w.toFloat(), y + r.nextInt(-20, 20), p) }
        p.style = Paint.Style.FILL
        c.drawBitmap(tee(0xFF2D5DA8.toInt()), 150f, 260f, null)
        return b
    }

    private fun save(b: Bitmap): Triple<String, Int, Int> {
        val shape = Cutout.shapeOf(b)
        val crop = Bitmap.createBitmap(b, shape.left, shape.top, shape.right - shape.left + 1, shape.bottom - shape.top + 1)
        val id = Store.putImage(Cutout.encode(crop))
        return Triple(id, crop.width, crop.height)
    }

    fun seed(ctx: Context) {
        val now = System.currentTimeMillis()
        fun g(av: String, name: String, t: GarmentType, size: String, bmp: Bitmap, stretch: Int = 1, ago: Long = 0): Garment {
            val (id, w, h) = save(bmp)
            return Garment("demo-$name".replace(" ", "-"), av, name, t, size, image = id, imgW = w, imgH = h, stretch = stretch, createdMs = now - ago, updatedMs = now)
        }
        val her = listOf(
            g("starter-f", "Coral tee", GarmentType.TSHIRT, "S", tee(0xFFFF7A6B.toInt()), 1, 1),
            g("starter-f", "Skinny jeans", GarmentType.PANTS, "10", jeans(0xFF5B7FB5.toInt(), women = true), 1, 2),
            g("starter-f", "Floral dress", GarmentType.DRESS, "M", dress(0xFF7E4DD8.toInt()), 1, 3),
            g("starter-f", "Pleated skirt", GarmentType.SKIRT, "S", skirt(0xFF2E2E3A.toInt()), 0, 4),
            g("starter-f", "Sneakers", GarmentType.SHOES, "8", sneaker(0xFFEDEDED.toInt()), 0, 5),
        )
        val him = listOf(
            g("starter-m", "Grey hoodie", GarmentType.SWEATER, "XL", hoodie(0xFF8A8F99.toInt()), 1, 1),
            g("starter-m", "Navy tee", GarmentType.TSHIRT, "M", tee(0xFF22324F.toInt()), 1, 2),
            g("starter-m", "Raw denim", GarmentType.PANTS, "34x32", jeans(0xFF1F3354.toInt()), 0, 3),
            g("starter-m", "Runners", GarmentType.SHOES, "10", sneaker(0xFFE0564A.toInt()), 0, 4),
            g("starter-m", "Cap", GarmentType.HAT, "M", cap(0xFF1FA79B.toInt()), 0, 5),
        )
        val all = (her + him).associateBy { it.id }
        val outfits = mapOf(
            "starter-f" to Outfit("starter-f", mapOf(Slot.TOP to her[0].id, Slot.BOTTOM to her[1].id, Slot.SHOES to her[4].id), true, now),
            "starter-m" to Outfit("starter-m", mapOf(Slot.TOP to him[0].id, Slot.BOTTOM to him[2].id, Slot.SHOES to him[3].id), false, now),
        )
        Store.demoApply(WardrobeData(garments = all, outfits = outfits))
    }

    @Suppress("FunctionName")
    private fun AvatarShade(c: Int, f: Float) = com.scrat.fitroom.render.AvatarRenderer.shade(c, f)
}
