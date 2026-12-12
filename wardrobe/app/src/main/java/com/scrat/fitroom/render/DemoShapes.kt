package com.scrat.fitroom.render

/**
 * Outlines of real-proportioned flat-lay garments, in cm from the top centre (x right, y down).
 * Right halves only; [full] mirrors them. Used for the offline demo wardrobe and the unit tests.
 */
object DemoShapes {
    val tee = listOf(0f to 3f, 5f to 2.2f, 9f to 0f, 23f to 4f, 41.2f to 14.5f, 31.7f to 31f, 27f to 24f, 27.5f to 73f, 0f to 73f)
    val hoodie = listOf(0f to 5f, 6f to 0.5f, 11f to 0f, 27f to 6f, 52f to 62f, 41.5f to 66.5f, 31f to 29f, 30f to 66f, 28f to 72f, 0f to 72f)
    val jeans = listOf(0f to 0f, 22f to 0f, 26f to 18f, 30f to 28f, 27.5f to 62f, 25.5f to 104f, 6f to 104f, 7f to 62f, 0.8f to 28.5f, 0f to 27f)
    val jeansW = listOf(0f to 0f, 18f to 0f, 24.5f to 16f, 26.5f to 24.5f, 23f to 60f, 20f to 100f, 5f to 100f, 5.5f to 60f, 0.8f to 25f, 0f to 24f)
    val skirt = listOf(0f to 0f, 17.5f to 0f, 22f to 10f, 36f to 56f, 0f to 58f)
    val dress = listOf(0f to 10f, 8f to 0f, 12.5f to 0.5f, 12f to 10f, 24f to 21f, 19f to 40f, 37f to 102f, 0f to 104f)

    /** Mirror a right half into a closed outline. */
    fun full(right: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val left = right.reversed().map { -it.first to it.second }.filter { it.first != 0f }
        return right + left
    }

    /** The outline in pixels at [pxPerCm], shifted so it sits inside a canvas with [marginCm] around it. */
    fun pixels(right: List<Pair<Float, Float>>, pxPerCm: Float, marginCm: Float = 2f): Triple<List<Pair<Float, Float>>, Int, Int> {
        val f = full(right)
        val minX = f.minOf { it.first }; val minY = f.minOf { it.second }
        val maxX = f.maxOf { it.first }; val maxY = f.maxOf { it.second }
        val pts = f.map { ((it.first - minX + marginCm) * pxPerCm) to ((it.second - minY + marginCm) * pxPerCm) }
        return Triple(pts, ((maxX - minX + 2 * marginCm) * pxPerCm).toInt(), ((maxY - minY + 2 * marginCm) * pxPerCm).toInt())
    }

    /** Point-in-polygon fill to a mask (tests). */
    fun mask(pts: List<Pair<Float, Float>>, w: Int, h: Int): BooleanArray {
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var inside = false
            var j = pts.size - 1
            val px = x + 0.5f; val py = y + 0.5f
            for (i in pts.indices) {
                val (xi, yi) = pts[i]; val (xj, yj) = pts[j]
                if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) inside = !inside
                j = i
            }
            m[y * w + x] = inside
        }
        return m
    }

    fun shape(right: List<Pair<Float, Float>>, pxPerCm: Float = 6f): GarmentShape {
        val (pts, w, h) = pixels(right, pxPerCm)
        return GarmentShape(w, h, mask(pts, w, h))
    }
}
