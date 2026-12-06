package com.scrat.lprhud

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Greedy IoU tracker with smoothed boxes and per-track velocity. */
class Tracker {
    val tracks = ArrayList<Track>()
    private var nextId = 1

    fun update(dets: List<Det>, now: Long, egoSpeedMps: Float): List<Track> {
        val unmatched = dets.toMutableList()
        val pairs = ArrayList<Triple<Track, Det, Float>>()
        for (t in tracks) for (d in dets) {
            val iou = iou(t.box, d.box)
            val centerDist = hypot(t.box.centerX() - d.box.centerX(), t.box.centerY() - d.box.centerY())
            val score = if (iou > 0.15f) iou else if (centerDist < 0.06f) 0.16f else 0f
            if (score > 0f) pairs.add(Triple(t, d, score))
        }
        pairs.sortByDescending { it.third }
        val usedT = HashSet<Track>()
        val usedD = HashSet<Det>()
        for ((t, d, _) in pairs) {
            if (t in usedT || d in usedD) continue
            usedT.add(t); usedD.add(d); unmatched.remove(d)
            val dt = max(1L, now - t.lastSeen) / 1000f
            val cx0 = t.box.centerX(); val cy0 = t.box.centerY()
            val a = 0.55f
            t.box.set(
                t.box.left + (d.box.left - t.box.left) * a,
                t.box.top + (d.box.top - t.box.top) * a,
                t.box.right + (d.box.right - t.box.right) * a,
                t.box.bottom + (d.box.bottom - t.box.bottom) * a,
            )
            val ivx = (t.box.centerX() - cx0) / dt
            val ivy = (t.box.centerY() - cy0) / dt
            t.vx = t.vx * 0.7f + ivx * 0.3f
            t.vy = t.vy * 0.7f + ivy * 0.3f
            t.hits++
            t.lastSeen = now
            t.score = t.score * 0.8f + d.score * 0.2f
            if (d.label != t.label && d.score > 0.6f) t.label = d.label
        }
        for (d in unmatched) {
            val t = Track(nextId++, d.box, d.label, now)
            t.score = d.score
            tracks.add(t)
        }
        tracks.removeAll { now - it.lastSeen > (if (it.confirmed) 1200 else 300) }

        // Moving vs parked. When we're moving ourselves everything shifts in frame, so compare
        // each track against the median motion of the scene instead of zero.
        val live = tracks.filter { it.confirmed && it.lastSeen == now }
        val mvx = median(live.map { it.vx })
        val mvy = median(live.map { it.vy })
        val egoMoving = egoSpeedMps > 1.5f
        for (t in live) {
            val rel = if (egoMoving && live.size >= 3) hypot(t.vx - mvx, t.vy - mvy) else hypot(t.vx, t.vy)
            val thresh = if (egoMoving) 0.12f else 0.045f
            t.movingVotes = (t.movingVotes * 0.85f + (if (rel > thresh) 0.15f else 0f))
            t.moving = t.movingVotes > 0.5f
        }
        return live
    }

    private fun median(v: List<Float>): Float {
        if (v.isEmpty()) return 0f
        val s = v.sorted()
        return s[s.size / 2]
    }

    companion object {
        fun iou(a: RectF, b: RectF): Float {
            val l = max(a.left, b.left); val t = max(a.top, b.top)
            val r = min(a.right, b.right); val bt = min(a.bottom, b.bottom)
            if (r <= l || bt <= t) return 0f
            val inter = (r - l) * (bt - t)
            val u = abs(a.width() * a.height()) + abs(b.width() * b.height()) - inter
            return if (u <= 0f) 0f else inter / u
        }
    }
}
