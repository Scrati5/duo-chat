package com.scrat.fitroom

import com.scrat.fitroom.imaging.FloodFill
import com.scrat.fitroom.render.DemoShapes
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CutoutTest {
    /** A blue tee on a streaky wooden floor, softened like a downscaled photo; the fill must find the tee. */
    @Test fun floodFillFindsGarmentOnWood() {
        val (ptsTee, tw, th) = DemoShapes.pixels(DemoShapes.tee, 3f)
        val w = tw + 80; val h = th + 100
        val inside = DemoShapes.mask(ptsTee.map { (it.first + 40) to (it.second + 50) }, w, h)
        val r = Random(3)
        val streak = IntArray(h) { r.nextInt(-14, 14) }
        var px = IntArray(w * h) { i ->
            val y = i / w; val x = i % w
            if (inside[i]) {
                val f = 1f - 0.2f * (x + y) / (w + h)
                rgb((45 * f).toInt(), (93 * f).toInt(), (168 * f).toInt())
            } else rgb(201 + streak[y], 165 + streak[y], 122 + streak[y] / 2)
        }
        // 3x3 box blur (edge blending like a real photo)
        px = IntArray(w * h) { i ->
            val y = i / w; val x = i % w
            var rr = 0; var gg = 0; var bb = 0; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { val c = px[yy * w + xx]; rr += (c shr 16) and 255; gg += (c shr 8) and 255; bb += c and 255; n++ }
            }
            rgb(rr / n, gg / n, bb / n)
        }
        val m = FloodFill.mask(px, w, h)
        var inter = 0; var union = 0
        for (i in m.indices) { val a = m[i] > 0.5f; val b = inside[i]; if (a && b) inter++; if (a || b) union++ }
        val iou = inter.toFloat() / union
        println("CUTOUT iou=$iou")
        assertTrue("IoU $iou", iou > 0.9f)
    }

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}
