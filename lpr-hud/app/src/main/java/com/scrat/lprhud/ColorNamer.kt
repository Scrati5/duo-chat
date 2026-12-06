package com.scrat.lprhud

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF

/** Names the dominant paint color inside a region of a bitmap. */
object ColorNamer {
    data class Result(val name: String, val consistency: Float)

    /** region is normalized 0..1 */
    fun sample(bmp: Bitmap, region: RectF): Result? {
        val x0 = (region.left.coerceIn(0f, 1f) * bmp.width).toInt()
        val x1 = (region.right.coerceIn(0f, 1f) * bmp.width).toInt()
        val y0 = (region.top.coerceIn(0f, 1f) * bmp.height).toInt()
        val y1 = (region.bottom.coerceIn(0f, 1f) * bmp.height).toInt()
        if (x1 - x0 < 4 || y1 - y0 < 4) return null
        val stepX = maxOf(1, (x1 - x0) / 24)
        val stepY = maxOf(1, (y1 - y0) / 16)
        val hsv = FloatArray(3)
        val hueBins = FloatArray(12)
        var chroma = 0
        var total = 0
        val values = ArrayList<Float>()
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                Color.colorToHSV(bmp.getPixel(x, y), hsv)
                total++
                if (hsv[1] > 0.30f && hsv[2] > 0.18f) {
                    chroma++
                    hueBins[((hsv[0] / 30f).toInt()).coerceIn(0, 11)] += hsv[1]
                } else {
                    values.add(hsv[2])
                }
                x += stepX
            }
            y += stepY
        }
        if (total == 0) return null
        val chromaFrac = chroma.toFloat() / total
        if (chromaFrac > 0.35f) {
            var best = 0
            for (i in 1 until 12) if (hueBins[i] > hueBins[best]) best = i
            val hue = best * 30f + 15f
            // Average value of chromatic pixels in that bin to split red/maroon, orange/brown.
            var vSum = 0f; var sSum = 0f; var n = 0
            y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    Color.colorToHSV(bmp.getPixel(x, y), hsv)
                    if (hsv[1] > 0.30f && hsv[2] > 0.18f && ((hsv[0] / 30f).toInt()).coerceIn(0, 11) == best) {
                        vSum += hsv[2]; sSum += hsv[1]; n++
                    }
                    x += stepX
                }
                y += stepY
            }
            val v = if (n > 0) vSum / n else 0.5f
            val s = if (n > 0) sSum / n else 0.5f
            val name = when {
                hue < 20f || hue >= 340f -> if (v < 0.38f) "MAROON" else "RED"
                hue < 45f -> if (v < 0.5f) "BROWN" else if (s < 0.5f) "BRONZE" else "ORANGE"
                hue < 70f -> if (s < 0.5f) "BEIGE" else "YELLOW"
                hue < 165f -> "GREEN"
                hue < 200f -> "TEAL"
                hue < 255f -> if (v < 0.35f) "NAVY" else "BLUE"
                hue < 290f -> "PURPLE"
                else -> if (v < 0.38f) "MAROON" else "RED"
            }
            val cons = hueBins[best] / (hueBins.sum().coerceAtLeast(0.001f))
            return Result(name, (cons * chromaFrac).coerceIn(0f, 1f))
        }
        values.sort()
        val med = values[values.size / 2]
        val name = when {
            med > 0.80f -> "WHITE"
            med > 0.58f -> "SILVER"
            med > 0.28f -> "GRAY"
            else -> "BLACK"
        }
        return Result(name, (1f - chromaFrac).coerceIn(0f, 1f))
    }
}
