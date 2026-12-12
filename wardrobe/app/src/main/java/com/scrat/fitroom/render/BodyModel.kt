package com.scrat.fitroom.render

import com.scrat.fitroom.data.Body
import com.scrat.fitroom.data.Gender
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Smooth monotone interpolation through (x, y) knots (Fritsch–Carlson), clamped at the ends. */
class Curve(private val xs: FloatArray, private val ys: FloatArray) {
    private val m = FloatArray(xs.size)

    init {
        val n = xs.size
        val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / max(1e-4f, xs[it + 1] - xs[it]) }
        m[0] = d[0]; m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0) 0f else (d[i - 1] + d[i]) / 2
        for (i in 0 until n - 1) {
            if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / d[i]; val b = m[i + 1] / d[i]
            val s = a * a + b * b
            if (s > 9f) { val t = 3f / kotlin.math.sqrt(s); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
        }
    }

    operator fun invoke(x: Float): Float {
        if (x <= xs[0]) return ys[0]
        if (x >= xs.last()) return ys.last()
        var i = 0
        while (x > xs[i + 1]) i++
        val h = xs[i + 1] - xs[i]
        val t = (x - xs[i]) / h
        val t2 = t * t; val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m[i] + (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m[i + 1]
    }
}

/** Front-view width of an elliptical cross-section with this circumference and depth/width ratio k. */
fun widthFromCirc(c: Float, k: Float) = 2f * c / (PI.toFloat() * (1f + k))
fun circFromWidth(w: Float, k: Float) = w * PI.toFloat() * (1f + k) / 2f

data class Section(val width: Float, val circ: Float)

/**
 * Front-view body geometry in centimetres. y = 0 at the top of the head, growing down to the floor at y = height.
 * x = 0 on the centre line. All widths are full widths.
 */
class BodyModel(val body: Body, val gender: Gender) {
    val h = body.heightCm
    val female = gender == Gender.FEMALE

    // ---- landmarks (y from top)
    val headH = h * 0.128f
    val chinY = headH
    val headW = body.headCm / PI.toFloat() * 0.86f
    val neckW = widthFromCirc(body.neckCm, 0.95f)
    val shoulderY = h * (if (female) 0.183f else 0.18f)
    val hpsY = shoulderY - h * 0.016f      // high point of shoulder (where garment length is measured from)
    val armpitY = shoulderY + h * 0.075f
    val chestY = h * (if (female) 0.272f else 0.268f)
    val underbustY = h * 0.315f
    val waistY = h * (if (female) 0.382f else 0.395f)
    val hipY = h * (if (female) 0.49f else 0.485f)
    val crotchY = (h - body.inseamCm).coerceIn(h * 0.47f, h * 0.58f)
    val kneeY = h * 0.72f
    val calfY = h * 0.80f
    val ankleY = h * 0.955f
    val floorY = h

    // ---- widths
    val shoulderOuterW = body.shoulderCm + 3.5f
    val chestW = widthFromCirc(body.chestCm, if (female) 0.78f else 0.68f)
    val underbustW = widthFromCirc(body.underbustCm, 0.72f)
    val waistW = widthFromCirc(body.waistCm, if (female) 0.74f else 0.78f)
    val hipW = widthFromCirc(body.hipCm, if (female) 0.72f else 0.78f)
    val armTorsoW = max(chestW * 0.97f, shoulderOuterW - 2f * upperArmW() * 0.85f)

    fun upperArmW() = body.chestCm * 0.30f / PI.toFloat() * 1.05f

    // ---- legs
    val thighW = widthFromCirc(body.thighCm, 0.9f)
    val kneeW = widthFromCirc(body.thighCm * 0.67f, 0.95f)
    val calfW = widthFromCirc(body.thighCm * 0.63f, 0.9f)
    val ankleW = widthFromCirc(body.thighCm * 0.40f, 0.9f)
    private val legC0 = max(hipW / 2f - thighW / 2f, thighW * 0.44f)
    private val legCK = max(legC0 * 0.82f, kneeW / 2f + 0.6f)
    private val legCA = legCK + 1.2f

    private val legYs = floatArrayOf(crotchY, crotchY + (kneeY - crotchY) * 0.45f, kneeY, calfY, ankleY, floorY)
    private val legCenter = Curve(legYs, floatArrayOf(legC0, legC0 * 0.95f + legCK * 0.05f, legCK, legCK + 0.5f, legCA, legCA + 0.3f))
    private val legWidth = Curve(legYs, floatArrayOf(thighW, thighW * 0.9f, kneeW, calfW, ankleW, ankleW * 1.05f))

    // ---- torso (no arms)
    private val torsoYs: FloatArray
    private val torsoWs: FloatArray
    private val torsoKs: FloatArray

    init {
        val ys = mutableListOf(chinY + 1f, shoulderY - 3f, shoulderY + 1.5f, armpitY, chestY)
        val ws = mutableListOf(neckW, neckW * 1.15f, shoulderOuterW * 0.97f, armTorsoW, chestW)
        val ks = mutableListOf(0.95f, 0.9f, 0.45f, 0.62f, if (female) 0.78f else 0.68f)
        if (female) { ys += underbustY; ws += underbustW * 1.02f; ks += 0.72f }
        ys += listOf(waistY, hipY, crotchY)
        ws += listOf(waistW, hipW, hipW * 0.97f)
        ks += listOf(if (female) 0.74f else 0.78f, 0.74f, 0.7f)
        // keep the order strictly increasing
        val order = ys.indices.sortedBy { ys[it] }
        torsoYs = FloatArray(order.size) { ys[order[it]] }
        torsoWs = FloatArray(order.size) { ws[order[it]] }
        torsoKs = FloatArray(order.size) { ks[order[it]] }
    }

    private val torsoWidth = Curve(torsoYs, torsoWs)
    private val torsoK = Curve(torsoYs, torsoKs)

    fun legCenterAt(y: Float) = legCenter(y)
    fun legWidthAt(y: Float) = legWidth(y)
    fun leg(y: Float): Section {
        val w = legWidth(y)
        return Section(w, circFromWidth(w, 0.9f))
    }

    /** Torso cross-section above the crotch; below it, the hull around both legs (what a skirt or dress wraps). */
    fun tube(y: Float): Section {
        if (y <= crotchY) {
            val w = torsoWidth(y)
            return Section(w, circFromWidth(w, torsoK(y)))
        }
        val w = 2f * legCenter(y) + legWidth(y)
        val atCrotch = torsoWidth(crotchY)
        val ww = max(w, if (y < crotchY + 4f) atCrotch else w)
        return Section(ww, circFromWidth(ww, 0.5f))
    }

    // ---- arms (hang slightly away from the body)
    val armAngleDeg = 13f
    val shoulderJointX get() = shoulderOuterW / 2f - upperArmW() / 2f
    val shoulderJointY get() = shoulderY + 2.5f
    val handLen = h * 0.105f

    /** Where an arm point at distance [along] from the shoulder joint sits, for side = -1 (left) / +1 (right). */
    fun armPoint(side: Int, along: Float): Pair<Float, Float> {
        val a = Math.toRadians(armAngleDeg.toDouble())
        return (side * (shoulderJointX + kotlin.math.sin(a).toFloat() * along)) to (shoulderJointY + kotlin.math.cos(a).toFloat() * along)
    }

    /** Height (y, cm) of the top of the skin silhouette at distance [x] from the centre line: neck slope,
     *  shoulder, then the deltoid cap. Matches the outline HumanArt paints. Large when nothing is there. */
    fun shoulderTopAt(x: Float): Float {
        val ax = abs(x)
        val p0x = neckW / 2f * 1.04f; val p0y = shoulderY - 4.2f
        val p1x = neckW / 2f + (shoulderOuterW / 2f - neckW / 2f) * 0.5f; val p1y = shoulderY - 1.8f
        val p2x = shoulderOuterW / 2f - 2.2f; val p2y = shoulderY - 0.4f
        var y = when {
            ax <= p0x -> p0y
            ax <= p1x -> p0y + (p1y - p0y) * (ax - p0x) / max(0.01f, p1x - p0x)
            ax <= p2x -> p1y + (p2y - p1y) * (ax - p1x) / max(0.01f, p2x - p1x)
            else -> 1e4f
        }
        val u = upperArmW(); val jx = shoulderJointX; val jy = shoulderJointY
        val rx = u * 0.56f; val ry = min(u * 0.62f, jy - shoulderY + 0.6f)
        val dx = (ax - jx) / rx
        if (dx > -1f && dx < 1f) y = min(y, jy - ry * kotlin.math.sqrt(1f - dx * dx))
        return y
    }

    fun armWidthAt(along: Float): Float {
        val u = upperArmW()
        val elbow = body.armCm * 0.5f
        return when {
            along < elbow -> u + (u * 0.78f - u) * (along / elbow)
            along < body.armCm -> u * 0.78f + (u * 0.5f - u * 0.78f) * ((along - elbow) / (body.armCm - elbow))
            else -> u * 0.62f
        }
    }

    fun clampWidth(w: Float) = min(max(w, 1f), h)
}
