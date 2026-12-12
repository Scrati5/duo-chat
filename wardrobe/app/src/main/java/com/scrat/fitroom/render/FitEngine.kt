package com.scrat.fitroom.render

import com.scrat.fitroom.data.Garment
import com.scrat.fitroom.data.GarmentDims
import com.scrat.fitroom.data.GarmentType
import com.scrat.fitroom.data.Gender
import com.scrat.fitroom.data.SizeCharts
import com.scrat.fitroom.data.Slot
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** -2 far too small, -1 tight, 0 good, 1 roomy, 2 very loose. */
data class FitNote(val zone: String, val text: String, val level: Int)

/** Image warp: a (cols+1) x (rows+1) grid of source pixel points and where each lands on the body, in cm. */
class MeshPlan(val cols: Int, val rows: Int, val src: FloatArray, val dst: FloatArray)

/** A plain scaled image (shoes, hats): destination rectangle in cm, optionally mirrored. */
data class Placement(val left: Float, val top: Float, val right: Float, val bottom: Float, val mirror: Boolean)

/** Where fabric is being pulled tight: horizontal band at y (cm) across [x0, x1] with strength 0..1. */
data class Strain(val y: Float, val x0: Float, val x1: Float, val amount: Float)

class FitResult(
    val mesh: MeshPlan?,
    val placements: List<Placement>,
    val notes: List<FitNote>,
    val strain: List<Strain>,
)

/**
 * Puts a photographed garment on a parametric body.
 *
 * Scale: the size label (or typed flat measurements) gives one real width, e.g. pit-to-pit; matching it to the
 * photo's pixel width gives cm-per-pixel, so the photo's own proportions supply length, sleeve and leg lengths.
 * Fit: for each row the garment circumference is compared with the body's. Smaller than the body: the fabric
 * stretches to the skin (with strain lines, and a warning past what the fabric can stretch). Bigger: it hangs
 * from the widest point above it, wider by a damped amount, the way loose fabric drapes in a front view.
 */
object FitEngine {
    private const val COLS = 24
    private const val ROWS = 32

    fun fit(g: Garment, shape: GarmentShape, body: BodyModel, gender: Gender): FitResult {
        val dims = SizeCharts.dims(g, gender)
        return when {
            g.type.slot == Slot.SHOES -> shoes(g, shape, body, dims)
            g.type.slot == Slot.HAT -> hat(shape, body, dims)
            g.type.isLower -> lower(g, shape, body, dims)
            else -> upper(g, shape, body, dims)
        }
    }

    // ------------------------------------------------------------------ shared fit maths

    private class Visible(val width: Float, val strain: Float)

    /**
     * Visible front width of fabric with circumference [gc] around a body section [b], given the widest
     * supporting section [sup] above it (fabric drapes from there). [stretch] 0..2.
     */
    private fun visible(gc: Float, b: Section, sup: Section): Visible {
        return when {
            gc < b.circ -> Visible(b.width, ((b.circ - gc) / b.circ).coerceIn(0f, 1f))
            gc >= sup.circ -> Visible(sup.width * (gc / sup.circ).pow(0.55f), 0f)
            else -> {
                val t = (gc - b.circ) / max(0.01f, sup.circ - b.circ)
                Visible(b.width + (sup.width - b.width) * t, 0f)
            }
        }
    }

    private fun stretchCapacity(stretch: Int) = 1.02f + 0.05f * stretch + if (stretch >= 2) 0.06f else 0f

    fun easeNote(zone: String, ease: Float, stretch: Int, bodyCirc: Float): FitNote {
        val cap = bodyCirc * (stretchCapacity(stretch) - 1f)
        val e = ease.roundToInt()
        val sign = if (e > 0) "+$e" else "$e"
        return when {
            ease < -cap - 1f -> FitNote(zone, "$sign cm vs body: too small, it would not close or would strain badly", -2)
            ease < -1f -> FitNote(zone, "$sign cm: stretches to fit, skin-tight", -1)
            ease < 3f -> FitNote(zone, "$sign cm: close fit", 0)
            ease < 10f -> FitNote(zone, "$sign cm ease: regular fit", 0)
            ease < 18f -> FitNote(zone, "$sign cm ease: relaxed", 1)
            else -> FitNote(zone, "$sign cm ease: oversized", 2)
        }
    }

    // ------------------------------------------------------------------ tops, outerwear, dresses

    private fun upper(g: Garment, s: GarmentShape, b: BodyModel, dims: GarmentDims): FitResult {
        val chestCirc = dims.chestCirc ?: 100f
        val cmPx = (chestCirc / 2f) / s.chestWidthPx
        val cmPy = g.lengthCm?.let { it / s.height } ?: cmPx
        val notes = mutableListOf<FitNote>()
        val strain = mutableListOf<Strain>()

        val y0 = b.hpsY
        fun dy(v: Float) = y0 + (v - s.top) * cmPy

        // per-row horizontal mapping
        val rowVis = FloatArray(ROWS + 1)
        val rowHalfPx = FloatArray(ROWS + 1)
        var sup = b.tube(dy(s.top.toFloat()))
        var worstStrain = 0f
        for (j in 0..ROWS) {
            val v = s.top + s.height * j / ROWS.toFloat()
            val y = dy(v)
            var half = s.torsoHalf(v.toInt().coerceIn(s.top, s.bottom))
            if (j > 0) half = max(half, rowHalfPx[j - 1] * 0.8f) // hem curves: don't blow up the last rows
            val gc = 2f * (2f * half) * cmPx
            val sec = b.tube(min(y, b.floorY))
            if (y < b.armpitY) sup = sec else if (sec.circ > sup.circ && y < b.crotchY + 6) sup = sec
            val vis = visible(gc, sec, sup)
            rowVis[j] = vis.width
            rowHalfPx[j] = half
            if (vis.strain > 0.02f && y > b.shoulderY + 2) {
                strain += Strain(y, -vis.width / 2, vis.width / 2, (vis.strain * 4f).coerceAtMost(1f))
                worstStrain = max(worstStrain, vis.strain)
            }
        }

        // sleeves: each sleeve's own axis (armhole centre -> cuff) is laid along the avatar's arm, starting at the
        // shoulder joint; across the axis the fabric keeps its width unless that's narrower than the arm.
        val rootX = s.seamHalf; val rootY = s.shoulderRow.toFloat() // shoulder seam = top outer edge of the arm
        val armA = Math.toRadians(b.armAngleDeg.toDouble())
        val dX = sin(armA).toFloat(); val dY = cos(armA).toFloat()
        val mX = cos(armA).toFloat(); val mY = -sin(armA).toFloat()
        val sleeveAx = FloatArray(2); val sleeveAy = FloatArray(2)
        for ((k, side) in intArrayOf(-1, 1).withIndex()) {
            val phi = Math.toRadians(s.sleeveAngle(side).toDouble())
            sleeveAx[k] = sin(phi).toFloat(); sleeveAy[k] = cos(phi).toFloat()
        }
        val armholeCm = s.armholePx * cmPx
        val wrap = (b.upperArmW() * 1.12f / max(1f, armholeCm)).coerceIn(1f, 1.7f)

        val src = FloatArray((COLS + 1) * (ROWS + 1) * 2)
        val dst = FloatArray(src.size)
        val l = s.left.toFloat(); val r = s.right.toFloat()
        fun rowOf(v: Float) = ((v - s.top) / s.height * ROWS).roundToInt().coerceIn(0, ROWS)
        fun place(u: Float, v: Float, j: Int): Pair<Float, Float> {
                val off = u - s.centerX
                val side = if (off < 0) -1 else 1
                val half = rowHalfPx[j]
                // torso mapping
                var x = off / half * (rowVis[j] / 2f)
                var y = dy(v)
                if (s.hasSleeves && abs(off) > half * 0.9f && v < s.sleeveBottomRow + s.height * 0.05f) {
                    val k = if (side < 0) 0 else 1
                    val ax = sleeveAx[k]; val ay = sleeveAy[k]
                    val qx = (abs(off) - rootX) * cmPx; val qy = (v - rootY) * cmPy
                    val along = qx * ax + qy * ay
                    val across = (qx * ay - qy * ax) * wrap   // + = upper/outer edge of the sleeve
                    val ox0 = b.shoulderJointX + mX * b.upperArmW() * 0.4f - dX * 1.5f
                    val oy0 = b.shoulderJointY + mY * b.upperArmW() * 0.4f - dY * 1.5f
                    val sx = side * (ox0 + dX * along + mX * across)
                    val sy = oy0 + dY * along + mY * across
                    val beyond = (abs(off) - half * 0.9f) / (half * 0.3f)
                    val below = ((v - s.sleeveBottomRow) / (s.height * 0.05f)).coerceIn(0f, 1f)
                    val wgt = (beyond.coerceIn(0f, 1f) * (1f - below)).let { it * it * (3 - 2 * it) }
                    x = x + (sx - x) * wgt
                    y = y + (sy - y) * wgt
                }
                return x to y
        }
        // The shoulder line: the garment's top edge is laid on the avatar's shoulders (neck slope + deltoid), so
        // fabric neither floats above them nor lets skin show through; the correction fades out by the armpit.
        val armpitV = s.armpitRow.toFloat()
        val lift = FloatArray(COLS + 1)
        for (c in 0..COLS) {
            val u = l + (r - l) * c / COLS.toFloat()
            val te = s.topAt(u) ?: continue
            if (te >= armpitV) continue
            val (xe, ye) = place(u, te.toFloat(), rowOf(te.toFloat()))
            val target = b.shoulderTopAt(xe) - 0.4f
            if (target > b.armpitY) continue
            val neckW = ((abs(xe) - b.neckW * 0.45f) / (b.neckW * 0.25f)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            lift[c] = (target - ye).coerceIn(-6f, 3f) * neckW
        }
        var i = 0
        for (j in 0..ROWS) {
            val v = s.top + s.height * j / ROWS.toFloat()
            for (c in 0..COLS) {
                val u = l + (r - l) * c / COLS.toFloat()
                src[i] = u; src[i + 1] = v
                var (x, y) = place(u, v, j)
                if (lift[c] != 0f && v < armpitV) {
                    val te = s.topAt(u)?.toFloat() ?: s.top.toFloat()
                    val tt = ((v - te) / max(1f, armpitV - te)).coerceIn(0f, 1f)
                    y += lift[c] * (1f - tt * tt * (3 - 2 * tt))
                }
                // fabric hanging below the floor would pile up instead
                if (y > b.ankleY) y = settle(y, b)
                dst[i] = x; dst[i + 1] = y
                i += 2
            }
        }

        // report
        val sec = b.tube(b.chestY)
        notes += easeNote(if (b.female) "Bust" else "Chest", chestCirc - b.body.chestCm, g.stretch, b.body.chestCm)
        if (g.type == GarmentType.DRESS || g.type == GarmentType.SHIRT) dims.waistCirc?.let { _ ->
            val waistJ = (((b.waistY - y0) / cmPy) / s.height * ROWS).roundToInt()
            if (waistJ in 0..ROWS) {
                val garmentWaist = 2f * 2f * rowHalfPx[waistJ] * cmPx
                notes += easeNote("Waist", garmentWaist - b.body.waistCm, g.stretch, b.body.waistCm)
            }
        }
        val hemY = dy(s.bottom.toFloat())
        notes += FitNote("Length", lengthText(hemY, b, g.type), 0)
        if (s.hasSleeves) {
            val drop = s.seamHalf * cmPx - b.shoulderOuterW / 2f
            val sleeveFromShoulder = s.sleeveReach(1) * cmPx * 0.92f + drop
            val arm = b.body.armCm
            val txt = when {
                sleeveFromShoulder < arm * 0.2f -> "cap sleeve, just covers the shoulder"
                sleeveFromShoulder < arm * 0.45f -> "short sleeve, ends mid upper arm"
                sleeveFromShoulder < arm * 0.6f -> "ends around the elbow"
                sleeveFromShoulder < arm * 0.9f -> "three-quarter, ends on the forearm"
                sleeveFromShoulder < arm + 3f -> "full length, ends at the wrist"
                else -> "${(sleeveFromShoulder - arm).roundToInt()} cm past the wrist, covers the hand"
            }
            notes += FitNote("Sleeves", txt, if (sleeveFromShoulder > arm + 6) 1 else 0)
        }
        if (sec.width > 0 && worstStrain > 0.12f && g.stretch == 0) notes += FitNote("Fabric", "non-stretch fabric this tight would pull at the seams", -2)
        return FitResult(MeshPlan(COLS, ROWS, src, dst), emptyList(), notes, strain)
    }

    private fun lengthText(hemY: Float, b: BodyModel, t: GarmentType): String {
        fun rel(y: Float) = when {
            y < b.underbustY -> "cropped above the ribs"
            y < b.waistY - 3 -> "cropped, above the waist"
            y < b.waistY + 4 -> "hits the waist"
            y < b.hipY - 2 -> "high hip"
            y < b.crotchY - 2 -> "mid hip"
            y < b.crotchY + 6 -> "covers the seat"
            y < b.kneeY - 8 -> "upper thigh, mini length"
            y < b.kneeY + 4 -> "knee length"
            y < b.calfY + 4 -> "midi, below the knee"
            y < b.ankleY - 2 -> "mid calf"
            y < b.floorY - 1 -> "ankle length"
            else -> "floor length"
        }
        return rel(hemY)
    }

    /** Fabric below the ankle piles up towards the floor instead of passing through it. */
    private fun settle(y: Float, b: BodyModel): Float {
        val room = b.floorY - b.ankleY
        val over = y - b.ankleY
        return b.ankleY + room * (1f - exp(-over / room))
    }

    // ------------------------------------------------------------------ pants, shorts, skirts

    private fun lower(g: Garment, s: GarmentShape, b: BodyModel, dims: GarmentDims): FitResult {
        val waistCirc = dims.waistCirc ?: 80f
        val cmPx = (waistCirc / 2f) / s.waistWidthPx
        val cmPy = cmPx
        val notes = mutableListOf<FitNote>()
        val strain = mutableListOf<Strain>()
        val cap = stretchCapacity(g.stretch)

        // Where the waistband settles: mid-rise default, slides down until the body is as big as the band.
        var seat = b.waistY + (b.hipY - b.waistY) * 0.15f
        var slid = false
        while (seat < b.hipY && b.tube(seat).circ < waistCirc - 1f) { seat += 0.5f; slid = true }
        val tooSmall = b.tube(seat).circ > waistCirc * cap + 1f
        val needsBelt = b.tube(b.hipY).circ < waistCirc - 2f

        fun dy(v: Float) = seat + (v - s.top) * cmPy
        val crotch = s.crotchRow
        val legs = crotch > 0

        val src = FloatArray((COLS + 1) * (ROWS + 1) * 2)
        val dst = FloatArray(src.size)
        var sup = b.tube(seat)
        var legSup = b.leg(b.crotchY)
        var lastTubeHalf = 0f
        val lastLegHalf = FloatArray(2)
        val l = s.left.toFloat(); val r = s.right.toFloat()
        var i = 0
        for (j in 0..ROWS) {
            val v = s.top + s.height * j / ROWS.toFloat()
            val vy = v.toInt().coerceIn(s.top, s.bottom)
            val yRaw = dy(v)
            val y = if (yRaw > b.ankleY) settle(yRaw, b) else yRaw
            val isLeg = legs && vy >= crotch
            // per-row mapping parameters
            var tubeHalfPx = 0f; var tubeVis = 0f
            val legHalfPx = FloatArray(2); val legCenPx = FloatArray(2); val legVis = FloatArray(2)
            if (!isLeg) {
                val ext = s.extent(vy)
                tubeHalfPx = max(max(1f, (ext?.w ?: 1) / 2f), lastTubeHalf * 0.8f)
                lastTubeHalf = tubeHalfPx
                val gc = 2f * (2f * tubeHalfPx) * cmPx
                val sec = b.tube(min(yRaw, b.floorY))
                if (sec.circ > sup.circ && yRaw < b.crotchY + 6) sup = sec
                val vis = visible(gc, sec, sup)
                tubeVis = vis.width
                if (vis.strain > 0.02f) strain += Strain(y, -vis.width / 2, vis.width / 2, (vis.strain * 4f).coerceAtMost(1f))
            } else {
                for ((k, side) in intArrayOf(-1, 1).withIndex()) {
                    val run = s.legRun(vy, side) ?: Run(s.centerX.toInt() - 1, s.centerX.toInt() + 1)
                    legHalfPx[k] = max(max(1f, run.w / 2f), lastLegHalf[k] * 0.8f); legCenPx[k] = run.c
                    lastLegHalf[k] = legHalfPx[k]
                    val gc = 2f * run.w * cmPx
                    val ly = max(yRaw, b.crotchY)
                    val sec = b.leg(min(ly, b.floorY))
                    if (j == 0 || ly < b.crotchY + 3) legSup = sec
                    val vis = visible(gc, sec, legSup)
                    legVis[k] = vis.width
                    if (k == 1 && vis.strain > 0.02f) {
                        val cx = b.legCenterAt(ly)
                        strain += Strain(y, cx - vis.width / 2, cx + vis.width / 2, (vis.strain * 4f).coerceAtMost(1f))
                        strain += Strain(y, -cx - vis.width / 2, -cx + vis.width / 2, (vis.strain * 4f).coerceAtMost(1f))
                    }
                }
            }
            for (c in 0..COLS) {
                val u = l + (r - l) * c / COLS.toFloat()
                src[i] = u; src[i + 1] = v
                val x = if (!isLeg) (u - s.centerX) / tubeHalfPx * (tubeVis / 2f) else {
                    val k = if (u < s.centerX) 0 else 1
                    val side = if (k == 0) -1 else 1
                    val t = (u - legCenPx[k]) / legHalfPx[k]
                    side * b.legCenterAt(max(yRaw, b.crotchY)) + t * legVis[k] / 2f
                }
                dst[i] = x; dst[i + 1] = y
                i += 2
            }
        }

        val seatBody = b.tube(seat).circ
        notes += when {
            tooSmall -> FitNote("Waist", "${(waistCirc - seatBody).roundToInt()} cm vs body: too small to close", -2)
            needsBelt -> FitNote("Waist", "+${(waistCirc - b.body.hipCm).roundToInt()} cm over the hips: slides down, needs a belt", 2)
            slid -> FitNote("Waist", "band is roomy, sits ${(seat - b.waistY).roundToInt()} cm below the natural waist", 1)
            else -> easeNote("Waist", waistCirc - seatBody, g.stretch, seatBody)
        }
        val hipRow = ((b.hipY - seat) / cmPy + s.top).toInt()
        if (hipRow in s.top..s.bottom && (!legs || hipRow < crotch)) {
            val gHip = 2f * (s.extent(hipRow)?.w ?: 0) * cmPx
            if (gHip > 0) notes += easeNote("Hips", gHip - b.body.hipCm, g.stretch, b.body.hipCm)
        }
        if (legs) {
            val thighRow = crotch + (s.height * 0.04f).toInt()
            val run = s.legRun(thighRow, 1)
            if (run != null) notes += easeNote("Thigh", 2f * run.w * cmPx - b.body.thighCm, g.stretch, b.body.thighCm)
            val garmentCrotchY = dy(crotch.toFloat())
            val rise = garmentCrotchY - b.crotchY
            if (rise > 4) notes += FitNote("Rise", "crotch hangs ${rise.roundToInt()} cm low", 1)
            if (rise < -2) notes += FitNote("Rise", "rise is ${(-rise).roundToInt()} cm short, pulls up", -1)
            val inseamPhoto = (s.bottom - crotch) * cmPy
            val inseam = dims.inseamCm ?: inseamPhoto
            val diff = inseam - b.body.inseamCm
            val leg = when {
                g.type == GarmentType.SHORTS || inseam < b.body.inseamCm * 0.45f -> lengthText(dy(s.bottom.toFloat()), b, g.type)
                diff > 6 -> "${diff.roundToInt()} cm too long, stacks and drags on the floor"
                diff > 2 -> "+${diff.roundToInt()} cm, slight break over the shoe"
                diff > -3 -> "${if (diff >= 0) "+" else ""}${diff.roundToInt()} cm, full length"
                diff > -10 -> "${diff.roundToInt()} cm, cropped above the ankle"
                else -> "${diff.roundToInt()} cm, capri / mid-calf"
            }
            notes += FitNote("Length", leg, if (diff > 6) 1 else if (diff < -10 && g.type == GarmentType.PANTS) -1 else 0)
        } else {
            notes += FitNote("Length", lengthText(dy(s.bottom.toFloat()), b, g.type), 0)
        }
        return FitResult(MeshPlan(COLS, ROWS, src, dst), emptyList(), notes, strain)
    }

    // ------------------------------------------------------------------ shoes & hats

    private fun shoes(g: Garment, s: GarmentShape, b: BodyModel, dims: GarmentDims): FitResult {
        val inner = dims.innerLengthCm ?: (b.body.footCm + 1f)
        val drawW = inner * 0.56f + 2f            // three-quarter front view foreshortens the length
        val aspect = s.height.toFloat() / max(1, s.right - s.left)
        val drawH = (drawW * aspect).coerceIn(4f, 22f)
        val list = intArrayOf(-1, 1).map { side ->
            val cx = side * b.legCenterAt(b.floorY) + side * 1.5f
            Placement(cx - drawW / 2, b.floorY - drawH + 0.6f, cx + drawW / 2, b.floorY + 0.6f, mirror = side < 0)
        }
        val diff = inner - (b.body.footCm + 1f)
        val n = when {
            diff < -1.2f -> FitNote("Size", "about ${halfSizes(diff)} sizes too small, toes would be cramped", -2)
            diff < -0.4f -> FitNote("Size", "a half size small, snug", -1)
            diff <= 0.6f -> FitNote("Size", "right size for this foot", 0)
            diff <= 1.4f -> FitNote("Size", "a half size big, wear thicker socks", 1)
            else -> FitNote("Size", "about ${halfSizes(diff)} sizes too big, heel would slip", 2)
        }
        return FitResult(null, list, listOf(n), emptyList())
    }

    private fun halfSizes(diffCm: Float): String {
        val s = abs(diffCm) / 0.85f // one US size ~ 8.5 mm
        return ((s * 2).roundToInt() / 2f).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }
    }

    private fun hat(s: GarmentShape, b: BodyModel, dims: GarmentDims): FitResult {
        val hc = dims.headCirc ?: 58f
        val w = hc / Math.PI.toFloat() * 1.08f
        val aspect = s.height.toFloat() / max(1, s.right - s.left)
        val hgt = w * aspect
        val lift = ((b.body.headCm - hc) * 0.9f).coerceIn(0f, 8f)
        val bottom = b.headH * 0.36f - lift
        val n = when {
            hc < b.body.headCm - 1.5f -> FitNote("Size", "${(b.body.headCm - hc).roundToInt()} cm small, perches high and squeezes", -2)
            hc < b.body.headCm - 0.3f -> FitNote("Size", "snug", -1)
            hc <= b.body.headCm + 1.5f -> FitNote("Size", "good fit", 0)
            else -> FitNote("Size", "${(hc - b.body.headCm).roundToInt()} cm big, sits low", 2)
        }
        val sink = if (hc > b.body.headCm + 1.5f) min(4f, (hc - b.body.headCm) * 0.8f) else 0f
        return FitResult(null, listOf(Placement(-w / 2, bottom + sink - hgt, w / 2, bottom + sink, false)), listOf(n), emptyList())
    }
}
