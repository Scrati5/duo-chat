package com.scrat.fitroom.imaging

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Background removal fallback for a garment laid on a fairly plain surface: learn the background colours from
 * the photo border, flood in from the edges through anything background-like, keep the biggest remaining blob.
 * Pure Kotlin over ARGB ints so it is unit-tested.
 */
object FloodFill {
    /** Returns 0/1 floats, 1 = garment. Pure function over ARGB pixels (unit-testable logic). */
    fun mask(px: IntArray, w: Int, h: Int): FloatArray {
        fun r(c: Int) = (c shr 16) and 0xFF
        fun g(c: Int) = (c shr 8) and 0xFF
        fun b(c: Int) = c and 0xFF
        fun dist(c1: Int, c2: Int): Float {
            val dr = r(c1) - r(c2); val dg = g(c1) - g(c2); val db = b(c1) - b(c2)
            return sqrt((2 * dr * dr + 4 * dg * dg + 3 * db * db) / 9f)
        }
        // border samples
        val border = ArrayList<Int>()
        val band = max(2, min(w, h) / 40)
        for (y in 0 until h) for (x in 0 until w) if (x < band || y < band || x >= w - band || y >= h - band) border += px[y * w + x]
        // k-means, k = 3, on the border colours
        val k = 3
        val cent = IntArray(k) { border[(it * border.size / k + border.size / (2 * k)).coerceIn(0, border.size - 1)] }
        repeat(6) {
            val sr = LongArray(k); val sg = LongArray(k); val sb = LongArray(k); val n = IntArray(k)
            for (c in border) {
                var bi = 0; var bd = Float.MAX_VALUE
                for (i in 0 until k) { val d = dist(c, cent[i]); if (d < bd) { bd = d; bi = i } }
                sr[bi] += r(c).toLong(); sg[bi] += g(c).toLong(); sb[bi] += b(c).toLong(); n[bi]++
            }
            for (i in 0 until k) if (n[i] > 0) cent[i] = (0xFF shl 24) or ((sr[i] / n[i]).toInt() shl 16) or ((sg[i] / n[i]).toInt() shl 8) or (sb[i] / n[i]).toInt()
        }
        // keep clusters that cover a meaningful share of the border (the garment may touch an edge)
        val counts = IntArray(k)
        val devs = FloatArray(border.size)
        border.forEachIndexed { idx, c ->
            var bi = 0; var bd = Float.MAX_VALUE
            for (i in 0 until k) { val d = dist(c, cent[i]); if (d < bd) { bd = d; bi = i } }
            counts[bi]++; devs[idx] = bd
        }
        val bg = (0 until k).filter { counts[it] > border.size * 0.12f }.map { cent[it] }.ifEmpty { listOf(cent[counts.indices.maxBy { counts[it] }]) }
        devs.sort()
        val tol = (devs[(devs.size * 0.85f).toInt().coerceIn(0, devs.size - 1)] * 1.6f + 10f).coerceIn(14f, 44f)
        fun bgDist(c: Int) = bg.minOf { dist(c, it) }
        fun bgLike(c: Int) = bgDist(c) < tol

        val reached = BooleanArray(w * h)
        val queue = IntArray(w * h); var qh = 0; var qt = 0
        fun seed(i: Int) { if (!reached[i] && bgLike(px[i])) { reached[i] = true; queue[qt++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        while (qh < qt) {
            val i = queue[qh++]; val x = i % w; val y = i / w
            val c = px[i]
            fun visit(j: Int) {
                if (reached[j]) return
                val cj = px[j]
                // background-coloured, or a smooth continuation of it (shadows, lighting) that is still near the background
                if (bgLike(cj) || (dist(cj, c) < 6f && bgDist(cj) < tol * 1.5f)) { reached[j] = true; queue[qt++] = j }
            }
            if (x > 0) visit(i - 1); if (x < w - 1) visit(i + 1); if (y > 0) visit(i - w); if (y < h - 1) visit(i + w)
        }
        // largest foreground component
        val label = IntArray(w * h) { -1 }
        var best = -1; var bestSize = 0; var cur = 0
        for (i in 0 until w * h) {
            if (reached[i] || label[i] >= 0) continue
            qh = 0; qt = 0; queue[qt++] = i; label[i] = cur; var size = 0
            while (qh < qt) {
                val j = queue[qh++]; size++
                val x = j % w; val y = j / w
                fun visit(n: Int) { if (!reached[n] && label[n] < 0) { label[n] = cur; queue[qt++] = n } }
                if (x > 0) visit(j - 1); if (x < w - 1) visit(j + 1); if (y > 0) visit(j - w); if (y < h - 1) visit(j + w)
            }
            if (size > bestSize) { bestSize = size; best = cur }
            cur++
        }
        val out = FloatArray(w * h) { if (label[it] == best && best >= 0) 1f else 0f }
        // one pass of smoothing (3x3 majority) to clean jaggies
        val sm = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (dy in -1..1) for (dx in -1..1) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy in 0 until h) { s += out[yy * w + xx]; n++ } }
            sm[y * w + x] = s / n
        }
        return sm
    }

}
