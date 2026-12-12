package com.scrat.fitroom.render

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/** A horizontal run of garment pixels on one row. */
data class Run(val l: Int, val r: Int) { val w get() = r - l + 1; val c get() = (l + r) / 2f }

/**
 * What the cut-out photo tells us about the garment's shape: per-row extents, where the armpits / crotch are,
 * and the pixel widths the size label is matched against. Works on a plain alpha mask so it is unit-testable.
 */
class GarmentShape(val w: Int, val h: Int, mask: BooleanArray) {
    val runs: Array<List<Run>> = Array(h) { y -> rowRuns(mask, y) }
    val top: Int = runs.indexOfFirst { it.isNotEmpty() }.coerceAtLeast(0)

    private val topCol: IntArray by lazy {
        IntArray(w) { x -> runs.indexOfFirst { rs -> rs.any { x in it.l..it.r } } }
    }
    /** First garment row at column [u], or null when the column is empty. */
    fun topAt(u: Float): Int? = topCol.getOrNull(u.toInt().coerceIn(0, w - 1))?.takeIf { it >= 0 }
    val bottom: Int = runs.indexOfLast { it.isNotEmpty() }.coerceAtLeast(top)
    val left: Int = runs.filter { it.isNotEmpty() }.minOfOrNull { it.first().l } ?: 0
    val right: Int = runs.filter { it.isNotEmpty() }.maxOfOrNull { it.last().r } ?: (w - 1)
    val height get() = bottom - top + 1

    fun extent(y: Int): Run? = runs.getOrNull(y)?.takeIf { it.isNotEmpty() }?.let { Run(it.first().l, it.last().r) }
    fun widthAt(y: Int) = extent(y)?.w ?: 0

    /** Centre line, from the lower half where the garment is usually symmetric. */
    val centerX: Float = run {
        val ys = (top + height / 2..bottom).mapNotNull { extent(it) }
        if (ys.isEmpty()) w / 2f else ys.map { it.c }.sorted()[ys.size / 2]
    }

    // ---------------------------------------------------------------- tops / dresses

    /** Typical body width (no sleeves), from the middle-lower part of a top: the widest run on each row. */
    val bodyWidthPx: Float = run {
        val ys = (top + (height * 0.55f).toInt()..top + (height * 0.9f).toInt()).mapNotNull { y -> runs[y].maxOfOrNull { it.w } }.sorted()
        if (ys.isEmpty()) (right - left).toFloat() else ys[ys.size / 2].toFloat()
    }

    /** Row of the widest point in the top 45% (sleeves spread out). */
    private val spanRow: Int = (top..top + (height * 0.45f).toInt()).maxByOrNull { widthAt(it) } ?: top

    /** A row where a sleeve shows as its own run beside the (bigger) body run. */
    private fun sideRuns(y: Int): Boolean {
        val rs = runs[y]
        if (rs.size < 2) return false
        val body = rs.maxByOrNull { it.w }!!
        return body.w > (right - left) * 0.25f && rs.any { it !== body && it.w >= 3 && (it.r < body.l || it.l > body.r) }
    }

    /** First row (below the shoulders) where sleeves separate from the body, or -1. */
    private val firstSplit: Int = (top + (height * 0.08f).toInt()..top + (height * 0.65f).toInt()).firstOrNull { sideRuns(it) && sideRuns(min(bottom, it + 2)) } ?: -1

    val hasSleeves: Boolean = firstSplit >= 0 || widthAt(spanRow) > bodyWidthPx * 1.22f

    /** Row where the sleeves leave the body (underarm). */
    val armpitRow: Int = run {
        if (!hasSleeves) return@run top + (height * 0.2f).toInt()
        if (firstSplit >= 0) return@run max(top + 1, firstSplit - max(1, height / 150))
        var y = spanRow
        while (y < top + height * 0.6f && widthAt(y) > bodyWidthPx * 1.12f) y++
        y
    }

    /** Lowest row that still has sleeve pixels beside the body. */
    val sleeveBottomRow: Int = run {
        if (!hasSleeves) return@run top
        var last = armpitRow
        for (y in armpitRow..bottom) if (sideRuns(y)) last = y
        last
    }

    /** Body (torso) half width in pixels at a row of a top: sleeves are excluded above the armpit. */
    fun torsoHalf(y: Int): Float {
        // with sleeves, rows near the underarm can still have the sleeve fused on: trust the body width below
        val armpitHalf = (if (hasSleeves) min(torsoWidthBelow(armpitRow + 2), bodyWidthPx * 1.04f) else max(torsoWidthBelow(armpitRow + 2), bodyWidthPx)) / 2f
        if (y <= armpitRow) return armpitHalf
        return max(torsoWidthBelow(y) / 2f, 1f)
    }

    private fun torsoWidthBelow(y: Int): Float {
        val r = runs.getOrNull(y)?.maxByOrNull { it.w } ?: return bodyWidthPx
        return if (hasSleeves && y < sleeveBottomRow) min(r.w.toFloat(), bodyWidthPx * 1.15f) else r.w.toFloat()
    }

    /** The row pit-to-pit is measured on (an inch below the armpit). */
    val chestRow: Int get() = min(bottom, armpitRow + max(2, (height * 0.03f).toInt()))
    val chestWidthPx: Float get() = max(torsoWidthBelow(chestRow), 1f)

    /** Shoulder seam (sleeve pivot) sits a little inside the body edge. */
    val seamHalf: Float get() = torsoHalf(armpitRow) * 0.88f

    /** Row of the shoulder seam: where the top edge reaches the seam x. */
    val shoulderRow: Int by lazy {
        fun firstAt(x: Int) = (top..armpitRow).firstOrNull { y -> runs[y].any { x in it.l..it.r } } ?: top
        val l = firstAt((centerX - seamHalf).toInt()); val r = firstAt((centerX + seamHalf).toInt())
        ((l + r) / 2).coerceAtMost(armpitRow)
    }

    private val angleCache = HashMap<Int, Float>()
    private val reachCache = HashMap<Int, Float>()
    fun sleeveAngle(side: Int): Float = angleCache.getOrPut(side) { sleeveAngle0(side) }
    fun sleeveReach(side: Int): Float = reachCache.getOrPut(side) { sleeveReach0(side) }

    /** Sleeve pixels on a side: those beyond the body edge, down to the bottom of the sleeves. */
    private inline fun forSleevePixels(side: Int, f: (x: Int, y: Int) -> Unit) {
        val edge = centerX + side * torsoHalf(armpitRow)
        for (y in top..min(bottom, sleeveBottomRow)) {
            val bodyRun = if (y > armpitRow) runs[y].maxByOrNull { it.w } else null
            for (run in runs[y]) {
                if (run === bodyRun) continue
                for (x in run.l..run.r step 2) if ((x - edge) * side > 1) f(x, y)
            }
        }
    }

    /** Centre of the sleeve's root (middle of the armhole), as (distance from centre line, row). */
    val sleeveRoot: Pair<Float, Float> get() = ((seamHalf + torsoHalf(armpitRow)) / 2f) to ((shoulderRow + armpitRow) / 2f)

    /** Width of the armhole (seam to underarm), pixels. */
    val armholePx: Float get() = kotlin.math.hypot(torsoHalf(armpitRow) - seamHalf, (armpitRow - shoulderRow).toFloat())

    private val endCache = HashMap<Int, Pair<Float, Float>>()
    /** Centre of the outer end (cuff) of a sleeve, as (distance from centre line, row). */
    fun sleeveEnd(side: Int): Pair<Float, Float> = endCache.getOrPut(side) {
        var far = 0f
        forSleevePixels(side) { x, _ -> far = max(far, abs(x - centerX)) }
        val near = torsoHalf(armpitRow)
        val cut = near + (far - near) * 0.65f
        var sx = 0.0; var sy = 0.0; var n = 0
        forSleevePixels(side) { x, y -> if (abs(x - centerX) >= cut) { sx += abs(x - centerX); sy += y; n++ } }
        if (n == 0) sleeveRoot else (sx / n).toFloat() to (sy / n).toFloat()
    }

    /** Angle of each sleeve's axis from vertical (degrees): armhole centre to cuff centre. 0 when sleeveless. */
    private fun sleeveAngle0(side: Int): Float {
        if (!hasSleeves) return 0f
        val rx = seamHalf; val ry = shoulderRow.toFloat(); val (ex, ey) = sleeveEnd(side)
        return Math.toDegrees(atan2((ex - rx).toDouble(), max(1.0, (ey - ry).toDouble()))).toFloat().coerceIn(8f, 85f)
    }

    /** Longest sleeve reach from the pivot, in pixels. */
    private fun sleeveReach0(side: Int): Float {
        if (!hasSleeves) return 0f
        val px = centerX + side * seamHalf
        var best = 0f
        forSleevePixels(side) { x, y -> best = max(best, kotlin.math.hypot((x - px) * side, (y - shoulderRow).toFloat())) }
        return best
    }

    // ---------------------------------------------------------------- bottoms

    val waistWidthPx: Float = run {
        val ys = (top..top + max(2, (height * 0.04f).toInt())).map { widthAt(it) }.filter { it > 0 }
        if (ys.isEmpty()) bodyWidthPx else ys.average().toFloat()
    }

    /** First row where two legs separate (centre gap), or -1 for skirts. */
    val crotchRow: Int = run {
        var streak = 0
        for (y in top + (height * 0.12f).toInt()..bottom) {
            val big = runs[y].filter { it.w > (right - left) * 0.12f }
            val split = big.size >= 2 && big.first().r < centerX + w * 0.02f && big.last().l > centerX - w * 0.02f
            if (split) { streak++; if (streak >= max(3, height / 60)) return@run y - streak + 1 } else streak = 0
        }
        -1
    }

    /** Leg run on a side (-1 left, +1 right) at a row below the crotch. */
    fun legRun(y: Int, side: Int): Run? {
        val rs = runs.getOrNull(y) ?: return null
        val cand = rs.filter { if (side < 0) it.c < centerX else it.c >= centerX }
        if (cand.isNotEmpty()) return cand.maxByOrNull { it.w }
        val all = rs.maxByOrNull { it.w } ?: return null // legs touching: split at the centre
        return if (side < 0) Run(all.l, min(all.r, centerX.toInt())) else Run(max(all.l, centerX.toInt()), all.r)
    }

    companion object {
        fun of(w: Int, h: Int, mask: BooleanArray) = GarmentShape(w, h, mask)
    }

    private fun rowRuns(mask: BooleanArray, y: Int): List<Run> {
        val out = mutableListOf<Run>()
        var x = 0
        val base = y * w
        while (x < w) {
            while (x < w && !mask[base + x]) x++
            if (x >= w) break
            val s = x
            while (x < w && mask[base + x]) x++
            if (x - s >= 2) out += Run(s, x - 1)
        }
        // merge runs separated by tiny gaps (holes, prints)
        val merged = mutableListOf<Run>()
        for (r in out) {
            val last = merged.lastOrNull()
            if (last != null && r.l - last.r <= max(3, w / 100)) merged[merged.size - 1] = Run(last.l, r.r) else merged += r
        }
        return merged
    }
}

internal fun approxEq(a: Float, b: Float, tol: Float) = abs(a - b) <= tol
