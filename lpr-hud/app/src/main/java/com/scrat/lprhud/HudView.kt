package com.scrat.lprhud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class HudView(context: Context) : View(context) {

    interface Listener {
        fun onRecToggle()
        fun onSettings()
        fun onReIdHost()
        fun onHostAnchor(fx: Float, fy: Float)
    }

    var listener: Listener? = null
    @Volatile var state: HudState? = null
    var env: EnvMonitor? = null
    var prefs: Prefs? = null
    var recording = false
    var notice: String? = null
    var crashLine: String? = null
    var noticeUntil = 0L

    private val startedAt = SystemClock.elapsedRealtime()
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd   HH:mm:ss.SSS", Locale.US)

    private val mono = Typeface.MONOSPACE
    private val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    private val WHITE = 0xFFE9ECEF.toInt()
    private val DIM = 0xFF9AA3AB.toInt()
    private val RED = 0xFFFF4136.toInt()
    private val AMBER = 0xFFFFB020.toInt()
    private val CYAN = 0xFF8FD3FF.toInt()
    private val PANEL = 0xC80F1418.toInt()
    private val BORDER = 0x90E0E6EA.toInt()

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono; color = WHITE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var u = 3f // layout unit, px
    private val panelPos = HashMap<Int, PointF>()
    private val buttons = HashMap<String, RectF>()

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            for ((k, r) in buttons) if (r.contains(e.x, e.y)) {
                when (k) {
                    "rec" -> listener?.onRecToggle()
                    "cfg" -> listener?.onSettings()
                    "host" -> listener?.onReIdHost()
                }
                return true
            }
            return false
        }

        override fun onLongPress(e: MotionEvent) {
            val s = state ?: return
            val m = mapping(s)
            val fx = (e.x - m.ox) / (s.frameW * m.s)
            val fy = (e.y - m.oy) / (s.frameH * m.s)
            listener?.onHostAnchor(fx, fy)
            toast("HOST ANCHOR SET")
        }
    })

    init {
        setWillNotDraw(false)
        postTicker()
    }

    private fun postTicker() {
        postDelayed({ invalidate(); postTicker() }, 50)
    }

    fun toast(msg: String) {
        notice = msg; noticeUntil = SystemClock.elapsedRealtime() + 2500
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)

    private data class Mapping(val s: Float, val ox: Float, val oy: Float)

    private fun mapping(st: HudState): Mapping {
        val s = max(width.toFloat() / st.frameW, height.toFloat() / st.frameH)
        return Mapping(s, (width - st.frameW * s) / 2f, (height - st.frameH * s) / 2f)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f) return
        val portrait = h >= w
        // landscape has far less vertical room, so scale text down a bit there
        u = min(w, h) / 400f * ((prefs?.textScale ?: 140) / 100f) * (if (portrait) 1f else 0.85f)
        val st = state
        val p = prefs
        val e = env

        // ---------- header ----------
        val headerH = 58 * u
        fill.shader = LinearGradient(0f, 0f, 0f, headerH * 1.4f, 0xD0000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, headerH * 1.4f, fill)
        fill.shader = null

        val pad = 6 * u
        val topInset = rootWindowInsets?.systemWindowInsetTop?.toFloat() ?: 0f
        var y = pad + topInset + 10 * u
        text.textSize = 10.5f * u; text.typeface = monoBold; text.color = WHITE
        c.drawText("LPR // MOBILE UNIT ${p?.unitNumber ?: 0}", pad, y, text)
        text.textSize = 7.6f * u; text.typeface = mono
        y += 11 * u
        c.drawText(dateFmt.format(Date()), pad, y, text)
        val keyW = 5 * text.measureText("M")
        var sunLineW = 0f
        val camLine = "${Build.MODEL.uppercase()} // ${st?.let { "${it.frameW}x${it.frameH}" } ?: "--"} // ${e?.gpsLine() ?: "GPS --"}"
        for ((k, v) in listOf("CAM" to camLine, "ENV" to (e?.envLine(p?.fahrenheit ?: true) ?: "--"), "SUN" to (e?.sunLine() ?: "--"))) {
            y += 9.5f * u
            text.color = DIM; c.drawText(k, pad, y, text)
            text.color = WHITE; c.drawText(v, pad + keyW, y, text)
            if (k == "SUN") sunLineW = keyW + text.measureText(v)
        }
        val leftBottom = y

        // right column
        text.textAlign = Paint.Align.RIGHT
        var ry = pad + topInset + 10 * u
        text.textSize = 10.5f * u; text.typeface = monoBold
        val blink = (SystemClock.elapsedRealtime() / 500) % 2 == 0L
        text.color = if (recording) RED else WHITE
        c.drawText(if (recording) "${if (blink) "●" else " "} REC // LIVE" else "STBY // LIVE", w - pad, ry, text)
        text.textSize = 7.6f * u; text.typeface = mono; text.color = WHITE
        ry += 11 * u
        c.drawText("VEH %03d   MOVING %02d".format(st?.vehicles ?: 0, st?.moving ?: 0), w - pad, ry, text)
        ry += 9.5f * u
        c.drawText("PLATES %02d".format(st?.plates ?: 0), w - pad, ry, text)
        ry += 9.5f * u
        c.drawText("IDENTIFIED %02d".format(st?.identified ?: 0), w - pad, ry, text)
        ry += 9.5f * u
        text.color = DIM
        c.drawText("ID // ${st?.idQuota ?: "--"}", w - pad, ry, text)
        ry += 9.5f * u
        text.color = AMBER; text.typeface = monoBold
        val hostHdr = st?.host?.let { if (it.state == IdState.DONE && it.topMatch != "--") "HOST // ${it.topMatch}" else "HOST // ID PENDING" } ?: "HOST // ID PENDING"
        // Share the SUN row if there's room, otherwise drop to its own line.
        val room = w - pad * 2 - sunLineW - 10 * u
        if (room < min(text.measureText(hostHdr), w * 0.3f)) ry = leftBottom + 10 * u
        c.drawText(ellipsize(hostHdr, if (ry > leftBottom) w - pad * 2 else room), w - pad, ry, text)
        text.textAlign = Paint.Align.LEFT
        text.typeface = mono

        // buttons: under the header on the right in portrait, top-center strip in landscape
        buttons.clear()
        val btns = listOf("cfg" to "CFG", "host" to "ID HOST", "rec" to if (recording) "■ STOP" else "● REC")
        text.textSize = 8 * u
        val btnTotal = btns.sumOf { (text.measureText(it.second) + 15 * u).toDouble() }.toFloat()
        var bx = if (portrait) w - pad else w / 2 + btnTotal / 2
        val by = if (portrait) ry + 8 * u else pad + topInset
        for ((key, label) in btns) {
            text.textSize = 8 * u
            val tw = text.measureText(label) + 10 * u
            val r = RectF(bx - tw, by, bx, by + 14 * u)
            fill.color = 0x99000000.toInt(); c.drawRect(r, fill)
            stroke.color = if (key == "rec") RED else BORDER; stroke.strokeWidth = max(1f, 0.5f * u)
            c.drawRect(r, stroke)
            text.color = if (key == "rec") RED else WHITE
            c.drawText(label, r.left + 5 * u, r.bottom - 4 * u, text)
            buttons[key] = RectF(r).apply { inset(-4 * u, -4 * u) }
            bx -= tw + 5 * u
        }

        val bottomH = if (portrait) h * 0.215f else min(h * 0.30f, 84 * u)
        val footerH = 12 * u
        val bottomInset = rootWindowInsets?.systemWindowInsetBottom?.toFloat() ?: 0f
        val panelTop = h - bottomInset - footerH - bottomH
        val safeTop = if (portrait) by + 18 * u else max(leftBottom, ry) + 8 * u
        val safe = RectF(pad, safeTop, w - pad, panelTop - 4 * u)

        if (st != null) {
            val m = mapping(st)
            fun fx(x: Float) = m.ox + x * st.frameW * m.s
            fun fy(yv: Float) = m.oy + yv * st.frameH * m.s

            // ---------- sky box ----------
            st.sky?.let { sky ->
                if (e != null) {
                    val ax = fx(sky.anchorX); val ay = max(fy(sky.anchorY), safe.top + 4 * u)
                    val rows = e.skyRows()
                    val pr = panelRect(e.skyTitle(), rows, ax + 14 * u, ay + 18 * u, safe, alignLeft = true)
                    leader(c, ax, ay, pr.left, pr.top, CYAN)
                    circle(c, ax, ay, CYAN)
                    drawPanel(c, pr, e.skyTitle(), rows, CYAN, BORDER)
                }
            }

            // ---------- vehicles ----------
            val placed = ArrayList<RectF>()
            val liveIds = HashSet<Int>()
            for (t in st.tracks.sortedByDescending { it.box.width() * it.box.height() }) {
                liveIds.add(t.id)
                val l = fx(t.box.left); val tp = fy(t.box.top); val r = fx(t.box.right); val b = fy(t.box.bottom)
                brackets(c, l, tp, r, b, if (t.moving) AMBER else 0xB0FFFFFF.toInt())
                val cx = (l + r) / 2; val cy = (tp + b) / 2
                cross(c, cx, cy, RED)

                val size = panelSize(t.title, t.rows)
                var px = cx - size.x / 2
                var py = tp - size.y - 16 * u
                val cand = RectF(px, py, px + size.x, py + size.y)
                clamp(cand, safe)
                var tries = 0
                while (placed.any { RectF.intersects(it, cand) } && tries < 6) {
                    val hit = placed.first { RectF.intersects(it, cand) }
                    cand.offsetTo(cand.left, hit.top - size.y - 4 * u)
                    if (cand.top < safe.top) cand.offsetTo(cand.left, hit.bottom + 4 * u)
                    clamp(cand, safe)
                    tries++
                }
                // smooth panel motion
                val prev = panelPos[t.id]
                if (prev != null) {
                    prev.x += (cand.left - prev.x) * 0.35f; prev.y += (cand.top - prev.y) * 0.35f
                    cand.offsetTo(prev.x, prev.y)
                } else panelPos[t.id] = PointF(cand.left, cand.top)
                placed.add(RectF(cand))
                val lx = cand.centerX().coerceIn(cand.left, cand.right)
                val ly = if (cy > cand.bottom) cand.bottom else cand.top
                leader(c, lx, ly, cx, cy, 0xB0FFFFFF.toInt())
                drawPanel(c, cand, t.title, t.rows, WHITE, if (t.identified) 0xC0FFFFFF.toInt() else BORDER)
            }
            panelPos.keys.retainAll(liveIds)

            // ---------- host anchor ----------
            val hv = st.host
            val hx = fx(hv.anchorX); val hy = fy(hv.anchorY)
            if (hy < panelTop) {
                reticle(c, hx, hy)
                val rows = listOf("PAINT" to hv.paint, "BODY" to hv.body, "YEAR" to hv.years)
                val pr = panelRect("HOST // HOOD", rows, hx + 18 * u, hy - 46 * u, safe, alignLeft = true)
                leader(c, pr.left, pr.bottom, hx, hy, RED)
                drawPanel(c, pr, "HOST // HOOD", rows, RED, RED)
            }

            // ---------- bottom panels ----------
            drawBottom(c, st, RectF(0f, panelTop, w, panelTop + bottomH), portrait)

            // ---------- footer ----------
            val fyb = h - bottomInset - 3.5f * u
            fill.color = 0xE0000000.toInt()
            c.drawRect(0f, h - bottomInset - footerH, w, h, fill)
            text.textSize = 7.2f * u; text.color = WHITE; text.typeface = mono
            val el = SystemClock.elapsedRealtime() - startedAt
            val right = "%s %.0fFPS // %02d:%02d.%d".format(st.detectorName, st.fps, el / 60000, (el / 1000) % 60, (el / 100) % 10)
            val rightW = text.measureText(right)
            c.drawText(ellipsize("DETECT // VEH %d  MOV %d  PLATE %d  F%05d".format(st.vehicles, st.moving, st.plates, st.frameNo % 100000), w - pad * 3 - rightW), pad, fyb, text)
            text.textAlign = Paint.Align.RIGHT
            c.drawText(right, w - pad, fyb, text)
            text.textAlign = Paint.Align.LEFT
            (st.detectorError?.let { "DETECTOR: $it" } ?: crashLine?.let { "LAST EXIT: $it" })?.let { err ->
                text.textSize = 7f * u; text.color = RED
                c.drawText(ellipsize(err, w - pad * 2), pad, panelTop - 4 * u, text)
            }
        } else {
            text.textSize = 9 * u; text.color = WHITE
            c.drawText("INITIALIZING SENSORS…", pad, h / 2, text)
        }

        // progress line at the very bottom like a scrub bar
        fill.color = 0x60FFFFFF
        c.drawRect(0f, h - bottomInset - 1.2f * u, w, h - bottomInset, fill)

        if (notice != null && SystemClock.elapsedRealtime() < noticeUntil) {
            text.textSize = 9 * u; text.typeface = monoBold
            val tw = text.measureText(notice)
            val r = RectF(w / 2 - tw / 2 - 8 * u, h * 0.42f - 12 * u, w / 2 + tw / 2 + 8 * u, h * 0.42f + 6 * u)
            fill.color = 0xE0000000.toInt(); c.drawRect(r, fill)
            stroke.color = AMBER; c.drawRect(r, stroke)
            text.color = AMBER; c.drawText(notice!!, r.left + 8 * u, r.bottom - 5 * u, text)
            text.typeface = mono
        }
    }

    private fun drawBottom(c: Canvas, st: HudState, area: RectF, portrait: Boolean) {
        fill.color = 0xE6000000.toInt()
        c.drawRect(area, fill)
        val hostW = if (portrait) area.width() * 0.47f else area.width() * 0.30f
        val hostR = RectF(area.left + 1, area.top + 1, area.left + hostW, area.bottom - 1)
        stroke.color = 0xB0FF4136.toInt(); stroke.strokeWidth = max(1f, 0.6f * u)
        c.drawRect(hostR, stroke)

        val hv = st.host
        val pad = 5 * u
        var y = hostR.top + 11 * u
        text.textSize = 8.5f * u; text.typeface = monoBold; text.color = RED
        c.drawText("HOST VEHICLE", hostR.left + pad, y, text)
        text.textSize = 6.4f * u; text.typeface = mono; text.color = DIM
        text.textAlign = Paint.Align.RIGHT
        val status = when (hv.state) {
            IdState.DONE -> "ID LOCKED"
            IdState.PENDING -> "ID IN PROGRESS"
            IdState.FAILED -> hv.error ?: "ID FAILED"
            IdState.IDLE -> if (st.cloudEnabled) "ID QUEUED" else "LOCAL ONLY"
        }
        c.drawText(status, hostR.right - pad, y, text)
        y += 11 * u
        text.textSize = 7.2f * u; text.color = WHITE
        val el = max(0L, hv.elapsedMs)
        c.drawText("%02d:%02d.%d".format(el / 60000, (el / 1000) % 60, (el / 100) % 10), hostR.right - pad, y, text)
        text.textAlign = Paint.Align.LEFT
        text.color = RED; c.drawText("✓", hostR.left + pad, y, text)
        text.color = WHITE; c.drawText(ellipsize("HOOD // ${hv.paint}", hostW * 0.6f), hostR.left + pad + 9 * u, y, text)

        val keyX = hostR.left + pad
        text.textSize = 6.6f * u
        val valX = hostR.left + pad + text.measureText("TOP MATCH  ")
        val lineH = 9.5f * u
        y += lineH * 1.3f
        for ((k, v) in listOf("PAINT" to hv.paint, "BODY" to hv.body, "TOP MATCH" to hv.topMatch, "YEAR" to hv.years)) {
            text.color = DIM; text.textSize = 6.6f * u; c.drawText(k, keyX, y, text)
            text.color = WHITE; text.textSize = 7.2f * u
            c.drawText(ellipsize(v, hostR.right - valX - pad), valX, y, text)
            y += lineH
        }
        // confidence bar
        val barY = min(y, hostR.bottom - 10 * u)
        val barR = RectF(keyX, barY - 4 * u, hostR.right - pad - 40 * u, barY)
        stroke.color = BORDER; c.drawRect(barR, stroke)
        fill.color = RED
        c.drawRect(barR.left, barR.top, barR.left + barR.width() * hv.confidence.coerceIn(0f, 1f), barR.bottom, fill)
        text.textSize = 6.6f * u; text.color = WHITE
        c.drawText("CONF %.2f".format(hv.confidence), barR.right + 4 * u, barY, text)

        // ---------- recent reads ----------
        val rr = RectF(hostR.right + 4 * u, area.top + 1, area.right - 2 * u, area.bottom - 1)
        text.textSize = 8 * u; text.typeface = monoBold; text.color = WHITE
        c.drawText("RECENT READS", rr.left + 2 * u, rr.top + 10 * u, text)
        text.typeface = mono; text.textSize = 6.4f * u; text.color = DIM
        text.textAlign = Paint.Align.RIGHT
        c.drawText("READS %03d".format(st.recent.size), rr.right, rr.top + 10 * u, text)
        text.textAlign = Paint.Align.LEFT
        val cols = if (portrait) 2 else 4
        val rows = if (portrait) 2 else 1
        val gx = 3 * u
        val gridTop = rr.top + 14 * u
        val cellW = (rr.width() - gx * (cols - 1)) / cols
        val cellH = (rr.bottom - gridTop - gx * (rows - 1)) / rows
        for (i in 0 until cols * rows) {
            val cx = rr.left + (i % cols) * (cellW + gx)
            val cy = gridTop + (i / cols) * (cellH + gx)
            val cell = RectF(cx, cy, cx + cellW, cy + cellH)
            val read = st.recent.getOrNull(i)
            stroke.color = 0x60FFFFFF; c.drawRect(cell, stroke)
            if (read == null) {
                text.textSize = 5.8f * u; text.color = 0x80FFFFFF.toInt()
                text.textAlign = Paint.Align.CENTER
                c.drawText("AWAITING READ", cell.centerX(), cell.centerY(), text)
                text.textAlign = Paint.Align.LEFT
                continue
            }
            val textBlock = 3 * 7 * u + 2 * u
            val imgR = RectF(cell.left + 1, cell.top + 1, cell.right - 1, cell.bottom - textBlock)
            read.thumb?.let { drawCover(c, it, imgR) }
            var ty = imgR.bottom + 7 * u
            text.textSize = 6.2f * u; text.typeface = monoBold; text.color = WHITE
            c.drawText(ellipsize(read.title, cell.width() - 3 * u), cell.left + 2 * u, ty, text)
            text.typeface = mono; text.textSize = 5.6f * u; text.color = DIM
            ty += 7 * u; c.drawText(ellipsize(read.sub, cell.width() - 3 * u), cell.left + 2 * u, ty, text)
            ty += 7 * u; c.drawText(ellipsize(read.time, cell.width() - 3 * u), cell.left + 2 * u, ty, text)
        }
    }

    private fun drawCover(c: Canvas, b: Bitmap, dst: RectF) {
        if (dst.width() <= 2 || dst.height() <= 2) return
        val sa = b.width.toFloat() / b.height; val da = dst.width() / dst.height()
        val src = if (sa > da) {
            val nw = (b.height * da).toInt(); val x = (b.width - nw) / 2
            Rect(x, 0, x + nw, b.height)
        } else {
            val nh = (b.width / da).toInt(); val yv = (b.height - nh) / 2
            Rect(0, yv, b.width, yv + nh)
        }
        c.drawBitmap(b, src, dst, bmpPaint)
    }

    // ---------- primitives ----------

    private fun panelSize(title: String, rows: List<Pair<String, String>>): PointF {
        text.textSize = 7.6f * u; text.typeface = monoBold
        var wMax = text.measureText(title)
        text.textSize = 6.8f * u; text.typeface = mono
        val keyW = 7 * text.measureText("M")
        for ((_, v) in rows) wMax = max(wMax, keyW + text.measureText(v))
        wMax = min(wMax, width * 0.62f)
        return PointF(wMax + 12 * u, 14 * u + rows.size * 9 * u + 4 * u)
    }

    private fun panelRect(title: String, rows: List<Pair<String, String>>, x: Float, yv: Float, safe: RectF, alignLeft: Boolean): RectF {
        val s = panelSize(title, rows)
        val r = if (alignLeft) RectF(x, yv, x + s.x, yv + s.y) else RectF(x - s.x, yv, x, yv + s.y)
        clamp(r, safe)
        return r
    }

    private fun clamp(r: RectF, safe: RectF) {
        if (r.right > safe.right) r.offset(safe.right - r.right, 0f)
        if (r.left < safe.left) r.offset(safe.left - r.left, 0f)
        if (r.bottom > safe.bottom) r.offset(0f, safe.bottom - r.bottom)
        if (r.top < safe.top) r.offset(0f, safe.top - r.top)
    }

    private fun drawPanel(c: Canvas, r: RectF, title: String, rows: List<Pair<String, String>>, titleColor: Int, border: Int) {
        fill.color = PANEL; c.drawRect(r, fill)
        stroke.color = border; stroke.strokeWidth = max(1f, 0.5f * u)
        c.drawRect(r, stroke)
        val pad = 6 * u
        text.textSize = 7.6f * u; text.typeface = monoBold; text.color = titleColor
        c.drawText(ellipsize(title, r.width() - pad * 2), r.left + pad, r.top + 10 * u, text)
        stroke.color = 0x40FFFFFF
        c.drawLine(r.left + pad, r.top + 13 * u, r.right - pad, r.top + 13 * u, stroke)
        text.textSize = 6.8f * u; text.typeface = mono
        val keyW = 7 * text.measureText("M")
        var yv = r.top + 13 * u + 9 * u
        for ((k, v) in rows) {
            text.color = DIM; c.drawText(k, r.left + pad, yv, text)
            text.color = WHITE; c.drawText(ellipsize(v, r.width() - pad * 2 - keyW), r.left + pad + keyW, yv, text)
            yv += 9 * u
        }
    }

    private fun ellipsize(s: String, maxW: Float): String {
        if (text.measureText(s) <= maxW) return s
        var e = s
        while (e.length > 1 && text.measureText("$e…") > maxW) e = e.dropLast(1)
        return "$e…"
    }

    private fun brackets(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int) {
        stroke.color = color; stroke.strokeWidth = max(1f, 0.7f * u)
        val k = min(10 * u, min(r - l, b - t) * 0.25f)
        c.drawLine(l, t, l + k, t, stroke); c.drawLine(l, t, l, t + k, stroke)
        c.drawLine(r, t, r - k, t, stroke); c.drawLine(r, t, r, t + k, stroke)
        c.drawLine(l, b, l + k, b, stroke); c.drawLine(l, b, l, b - k, stroke)
        c.drawLine(r, b, r - k, b, stroke); c.drawLine(r, b, r, b - k, stroke)
    }

    private fun cross(c: Canvas, x: Float, y: Float, color: Int) {
        stroke.color = color; stroke.strokeWidth = max(1.5f, 0.9f * u)
        val k = 5 * u
        c.drawLine(x - k, y, x + k, y, stroke); c.drawLine(x, y - k, x, y + k, stroke)
    }

    private fun circle(c: Canvas, x: Float, y: Float, color: Int) {
        stroke.color = color; stroke.strokeWidth = max(1f, 0.6f * u)
        c.drawCircle(x, y, 4 * u, stroke)
        fill.color = (color and 0x00FFFFFF) or 0x50000000
        c.drawCircle(x, y, 4 * u, fill)
    }

    private fun reticle(c: Canvas, x: Float, y: Float) {
        stroke.color = RED; stroke.strokeWidth = max(1f, 0.8f * u)
        c.drawCircle(x, y, 6 * u, stroke)
        c.drawCircle(x, y, 2.5f * u, stroke)
        val k = 9 * u
        c.drawLine(x - k, y, x - 6 * u, y, stroke); c.drawLine(x + 6 * u, y, x + k, y, stroke)
        c.drawLine(x, y - k, x, y - 6 * u, stroke); c.drawLine(x, y + 6 * u, x, y + k, stroke)
    }

    private fun leader(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        dashed.color = color; dashed.strokeWidth = max(1f, 0.5f * u)
        dashed.pathEffect = DashPathEffect(floatArrayOf(3 * u, 2 * u), 0f)
        c.drawLine(x1, y1, x2, y2, dashed)
    }
}
