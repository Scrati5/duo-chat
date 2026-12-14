package com.scrat.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class ShiftState { OFF, ON, LOCKED }

/** Canvas-drawn key grid with multitouch, long-press popups, key previews and space-bar cursor drag. */
@SuppressLint("ViewConstructor")
class KeyboardView(ctx: Context, private val listener: Listener) : View(ctx) {

    interface Listener {
        fun onKeyDown(key: Key)
        fun onKey(key: Key, text: String)
        fun onDelete()
        fun onCursorMove(steps: Int)
        fun onSpaceLongPress()
        fun onShiftChanged(state: ShiftState)
    }

    private val dp = resources.displayMetrics.density
    var theme: KbTheme = KbTheme.from(ctx, Prefs(ctx)); set(v) { field = v; invalidate() }
    var overlay: OverlayView? = null
    var rowHeight = 54 * dp; set(v) { field = v; requestLayout() }
    var popupOnPress = true
    var longPressMs = 300L
    var debugLog = false
    var enterIcon: String = Icons.RETURN; set(v) { field = v; invalidate() }
    val glow = TapGlow(resources.displayMetrics.density)

    var layout: Layout = Layouts.alpha(FieldKind.TEXT, false, true)
        set(v) {
            cancelAll(); field = v; geoms = emptyList(); requestLayout(); computeGeoms(); invalidate()
        }

    var shift = ShiftState.OFF
        set(v) { if (field != v) { field = v; invalidate() } }

    private val padTop = 4 * dp
    private val padBottom = 4 * dp
    private val sidePad = 3 * dp
    private val gapH = 5 * dp
    private val gapV = 8 * dp
    private val radius = 7 * dp

    private class KeyGeom(val key: Key, val rect: RectF, val hit: RectF)
    private var geoms = listOf<KeyGeom>()

    /** A ring around one pressed key; stays full while held, then fades. Keeps its own rect so it survives layout swaps. */
    private class Glow(val g: KeyGeom, val rect: RectF, val seed: Float) { var releasedAt = 0L }
    private val glows = ArrayList<Glow>()

    private fun addGlow(g: KeyGeom): Float? {
        if (!glow.enabled) return null
        glows.removeAll { it.g === g }
        val gl = Glow(g, RectF(g.rect), glow.nextSeed())
        glows += gl
        invalidate()
        return gl.seed
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private class Ptr(val id: Int, var g: KeyGeom, val downX: Float, val downY: Float) {
        val key get() = g.key
        var longPressed = false
        var popup: List<String>? = null
        var popupRect = RectF()
        var cellW = 0f
        var popupSel = 0
        var spaceDrag = false
        var lastDragX = 0f
        var chorded = false
        var glowSeed: Float? = null
    }

    private val ptrs = LinkedHashMap<Int, Ptr>()
    private val h = Handler(Looper.getMainLooper())
    private var longPress: Runnable? = null
    private var repeat: Runnable? = null
    private var lastShiftTap = 0L

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (layout.rows.size * rowHeight + padTop + padBottom).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        computeGeoms()
    }

    private fun computeGeoms() {
        if (width == 0) return
        val maxUnits = layout.rows.maxOf { it.units }
        val unit = (width - sidePad * 2) / maxUnits
        val out = ArrayList<KeyGeom>()
        var y = padTop
        layout.rows.forEachIndexed { ri, r ->
            var x = sidePad + r.padLeft * unit + (maxUnits - r.units) * unit / 2f
            r.keys.forEachIndexed { ki, k ->
                val w = k.width * unit
                val hit = RectF(x, y, x + w, y + rowHeight)
                if (ki == 0) hit.left = 0f
                if (ki == r.keys.lastIndex) hit.right = width.toFloat()
                if (ri == 0) hit.top = 0f
                if (ri == layout.rows.lastIndex) hit.bottom = measuredHeight.toFloat().coerceAtLeast(y + rowHeight + padBottom)
                out += KeyGeom(k, RectF(x + gapH / 2, y + gapV / 2, x + w - gapH / 2, y + rowHeight - gapV / 2), hit)
                x += w
            }
            y += rowHeight
        }
        geoms = out
        if (debugLog) post { logKeys() }
    }

    /** CI self-test: prints every key's centre in screen coordinates. */
    fun logKeys() {
        val loc = IntArray(2); getLocationOnScreen(loc)
        for (g in geoms) {
            val name = if (g.key.type == KeyType.CHAR) g.key.label else g.key.type.name
            Log.i("TLTEST", "key $name ${(loc[0] + g.rect.centerX()).toInt()} ${(loc[1] + g.rect.centerY()).toInt()}")
        }
        Log.i("TLTEST", "keys done layout=${layout.name}")
    }

    private fun geomAt(x: Float, y: Float): KeyGeom? {
        geoms.firstOrNull { it.hit.contains(x, y) }?.let { return it }
        return geoms.minByOrNull { hypot(it.rect.centerX() - x, it.rect.centerY() - y) }
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(c: Canvas) {
        c.drawColor(theme.bg)
        val pressed = ptrs.values.map { it.key }.toSet()
        for (g in geoms) drawKey(c, g, g.key in pressed)
        drawGlows(c)
    }

    private fun drawGlows(c: Canvas) {
        if (glows.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        val held = ptrs.values.map { it.g }.toSet()
        val fade = glow.fadeMs.coerceAtLeast(1L)
        var spinning = false
        val iter = glows.iterator()
        while (iter.hasNext()) {
            val gl = iter.next()
            val a = if (gl.g in held) {
                gl.releasedAt = 0L; 1f
            } else {
                if (gl.releasedAt == 0L) gl.releasedAt = now
                val t = (now - gl.releasedAt).toFloat() / fade
                1f - t * t
            }
            if (a <= 0f) { iter.remove(); continue }
            glow.draw(c, gl.rect, radius, gl.seed, a, now)
            spinning = true
        }
        // Held rings only need frames when they spin; fading ones always do.
        if (glows.any { it.releasedAt != 0L } || (spinning && glow.animates)) postInvalidateOnAnimation()
        if (glow.animates) overlay?.invalidate()
    }

    private fun label(k: Key): String =
        if (layout.shiftable && shift != ShiftState.OFF && k.type == KeyType.CHAR) k.label.uppercase() else k.label

    private fun drawKey(c: Canvas, g: KeyGeom, pressed: Boolean) {
        val k = g.key
        val r = g.rect
        val t = theme
        val bg = when {
            k.type == KeyType.ENTER -> if (pressed) mix(t.accent, t.text, 0.25f) else t.accent
            k.type == KeyType.SHIFT && shift == ShiftState.LOCKED -> mix(t.mod, t.accent, 0.35f)
            k.isMod -> if (pressed) t.modPressed else t.mod
            else -> if (pressed) t.keyPressed else t.key
        }
        if (t.borders || pressed || k.type == KeyType.ENTER) {
            if (t.borders && t.shadow != 0) {
                fill.color = t.shadow
                c.drawRoundRect(r.left, r.top + dp, r.right, r.bottom + dp, radius, radius, fill)
            }
            fill.color = bg
            c.drawRoundRect(r, radius, radius, fill)
        }
        val fg = if (k.type == KeyType.ENTER) t.onAccent else t.text
        val iconSize = min(r.height(), r.width()) * 0.52f
        iconPaint.color = fg
        when (k.type) {
            KeyType.SHIFT -> {
                iconPaint.color = if (shift == ShiftState.OFF) fg else t.accent
                Icons.draw(c, when (shift) {
                    ShiftState.OFF -> Icons.SHIFT; ShiftState.ON -> Icons.SHIFT_ON; ShiftState.LOCKED -> Icons.SHIFT_LOCK
                }, r, iconSize, iconPaint)
            }
            KeyType.DELETE -> Icons.draw(c, Icons.BACKSPACE, r, iconSize * 0.95f, iconPaint)
            KeyType.ENTER -> Icons.draw(c, enterIcon, r, iconSize, iconPaint)
            KeyType.EMOJI -> Icons.draw(c, Icons.EMOJI, r, iconSize * 0.95f, iconPaint)
            KeyType.SPACE -> {
                if (layout.name == "alpha") {
                    text.color = t.subText; text.textSize = rowHeight * 0.22f; text.typeface = Typeface.DEFAULT
                    drawCentered(c, "English", r.centerX(), r.centerY())
                }
            }
            else -> {
                val l = label(k)
                text.color = fg
                text.typeface = if (k.isMod) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                text.textSize = when {
                    k.isMod -> rowHeight * 0.27f
                    l.length == 1 -> rowHeight * 0.42f
                    else -> rowHeight * 0.30f
                }
                drawCentered(c, l, r.centerX(), r.centerY())
                val hint = k.hint
                if (hint != null) {
                    hintPaint.color = t.subText
                    hintPaint.textSize = rowHeight * 0.21f
                    c.drawText(hint, r.right - 4 * dp, r.top + hintPaint.textSize + 1 * dp, hintPaint)
                }
            }
        }
    }

    private fun drawCentered(c: Canvas, s: String, cx: Float, cy: Float) {
        c.drawText(s, cx, cy - (text.descent() + text.ascent()) / 2f, text)
    }

    // ---------------------------------------------------------------- touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = ev.actionIndex
                down(ev.getPointerId(i), ev.getX(i), ev.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until ev.pointerCount) move(ev.getPointerId(i), ev.getX(i), ev.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = ev.actionIndex
                up(ev.getPointerId(i))
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        val g = geomAt(x, y) ?: return
        // Rolling input: a new finger finishes any key still held by another finger (except shift).
        for (p in ptrs.values.toList()) {
            when {
                p.key.type == KeyType.SHIFT -> p.chorded = true
                p.key.type == KeyType.DELETE -> { stopRepeat(); ptrs.remove(p.id) }
                p.popup != null -> {}
                else -> { finish(p); ptrs.remove(p.id) }
            }
        }
        val p = Ptr(id, g, x, y)
        p.glowSeed = addGlow(g)
        ptrs[id] = p
        listener.onKeyDown(g.key)
        when (g.key.type) {
            KeyType.SHIFT -> shiftDown()
            KeyType.DELETE -> { listener.onDelete(); startRepeat() }
            else -> {
                if (g.key.type == KeyType.CHAR) showPreview(p)
                scheduleLongPress(p)
            }
        }
        invalidate()
    }

    private fun move(id: Int, x: Float, y: Float) {
        val p = ptrs[id] ?: return
        if (p.popup != null) {
            val sel = ((x - p.popupRect.left) / p.cellW).toInt().coerceIn(0, p.popup!!.lastIndex)
            if (sel != p.popupSel) { p.popupSel = sel; overlay?.setPopupSel(sel) }
            return
        }
        when (p.key.type) {
            KeyType.SPACE -> {
                val step = 11 * dp
                if (!p.spaceDrag && abs(x - p.downX) > 16 * dp) {
                    p.spaceDrag = true; p.lastDragX = x; cancelLp()
                }
                if (p.spaceDrag) {
                    val steps = ((x - p.lastDragX) / step).toInt()
                    if (steps != 0) { listener.onCursorMove(steps); p.lastDragX += steps * step }
                }
            }
            KeyType.CHAR -> {
                val g = geomAt(x, y) ?: return
                if (g !== p.g && g.key.type == KeyType.CHAR && !p.longPressed) {
                    p.g = g; p.glowSeed = addGlow(g); showPreview(p); cancelLp(); scheduleLongPress(p); invalidate()
                }
            }
            else -> {}
        }
    }

    private fun up(id: Int) {
        val p = ptrs.remove(id) ?: return
        finish(p)
        invalidate()
    }

    /** Releases pointer [p], committing whatever it was on. */
    private fun finish(p: Ptr) {
        cancelLp()
        overlay?.hidePreview()
        val popup = p.popup
        when {
            popup != null -> {
                overlay?.hidePopup()
                listener.onKey(p.key, popup[p.popupSel])
                afterChar()
            }
            p.key.type == KeyType.SHIFT -> if (p.chorded && shift == ShiftState.ON) setShiftAndNotify(ShiftState.OFF)
            p.key.type == KeyType.DELETE -> stopRepeat()
            p.key.type == KeyType.SPACE -> if (!p.spaceDrag && !p.longPressed) listener.onKey(p.key, " ")
            p.longPressed -> {}
            p.key.type == KeyType.CHAR -> { listener.onKey(p.key, applyShift(p.key.text)); afterChar() }
            else -> listener.onKey(p.key, p.key.text)
        }
    }

    private fun applyShift(s: String) =
        if (layout.shiftable && shift != ShiftState.OFF && s.all { it.isLetter() }) s.uppercase() else s

    private fun afterChar() {
        val shiftHeld = ptrs.values.any { it.key.type == KeyType.SHIFT }
        if (shift == ShiftState.ON && !shiftHeld) shift = ShiftState.OFF
    }

    private fun setShiftAndNotify(s: ShiftState) { shift = s; listener.onShiftChanged(s) }

    private fun shiftDown() {
        val now = SystemClock.uptimeMillis()
        val next = when (shift) {
            ShiftState.LOCKED -> ShiftState.OFF
            ShiftState.ON -> if (now - lastShiftTap < 350) ShiftState.LOCKED else ShiftState.OFF
            ShiftState.OFF -> ShiftState.ON
        }
        lastShiftTap = now
        setShiftAndNotify(next)
    }

    fun cancelAll() {
        cancelLp(); stopRepeat(); ptrs.clear()
        overlay?.hidePreview(); overlay?.hidePopup()
        invalidate()
    }

    private fun scheduleLongPress(p: Ptr) {
        val r = Runnable { onLongPress(p) }
        longPress = r
        h.postDelayed(r, longPressMs)
    }

    private fun cancelLp() { longPress?.let { h.removeCallbacks(it) }; longPress = null }

    private fun onLongPress(p: Ptr) {
        if (ptrs[p.id] !== p) return
        when (p.key.type) {
            KeyType.SPACE -> if (!p.spaceDrag) { p.longPressed = true; listener.onSpaceLongPress() }
            KeyType.CHAR -> {
                val choices = p.key.popupChoices.map { applyShift(it) }
                if (choices.isEmpty()) return
                p.longPressed = true
                overlay?.hidePreview()
                val r = p.g.rect
                val cellW = min(max(r.width(), 34 * dp), width / choices.size.toFloat())
                val popW = cellW * choices.size
                val left = (r.centerX() - cellW / 2f).coerceAtMost(width - popW - 2 * dp).coerceAtLeast(2 * dp)
                val ph = min(rowHeight * 0.95f, 52 * dp)
                p.popup = choices
                p.cellW = cellW
                p.popupRect = RectF(left, r.top - ph - 2 * dp, left + popW, r.top - 2 * dp)
                p.popupSel = ((r.centerX() - left) / cellW).toInt().coerceIn(0, choices.lastIndex)
                listener.onKeyDown(p.key)
                overlay?.showPopup(toOverlay(p.popupRect), choices, p.popupSel)
            }
            else -> {}
        }
    }

    private fun startRepeat() {
        stopRepeat()
        var n = 0
        val r = object : Runnable {
            override fun run() {
                listener.onDelete(); n++
                h.postDelayed(this, if (n > 12) 35L else 70L)
            }
        }
        repeat = r
        h.postDelayed(r, 380)
    }

    private fun stopRepeat() { repeat?.let { h.removeCallbacks(it) }; repeat = null }

    private fun showPreview(p: Ptr) {
        if (!popupOnPress || p.key.type != KeyType.CHAR) return
        val r = p.g.rect
        val w = max(r.width() * 1.25f, 40 * dp)
        val hgt = rowHeight * 1.15f
        val left = (r.centerX() - w / 2f).coerceIn(0f, width - w)
        val rect = RectF(left, r.top - hgt + r.height() * 0.2f, left + w, r.top + r.height() * 0.2f)
        overlay?.showPreview(toOverlay(rect), label(p.key), p.glowSeed)
    }

    private val tmpA = IntArray(2)
    private val tmpB = IntArray(2)
    private fun toOverlay(r: RectF): RectF {
        val o = overlay ?: return r
        getLocationInWindow(tmpA); o.getLocationInWindow(tmpB)
        val out = RectF(r)
        out.offset((tmpA[0] - tmpB[0]).toFloat(), (tmpA[1] - tmpB[1]).toFloat())
        if (out.top < 0) out.offset(0f, -out.top)
        return out
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); cancelAll(); glows.clear() }

    companion object {
        fun mix(a: Int, b: Int, f: Float): Int = androidx.core.graphics.ColorUtils.blendARGB(a, b, f)
    }
}

/** Transparent layer above the whole keyboard that draws key previews and long-press popups. */
class OverlayView(ctx: Context) : View(ctx) {
    var theme: KbTheme? = null
    var glow: TapGlow? = null
    private val dp = resources.displayMetrics.density
    private var previewRect: RectF? = null
    private var previewLabel = ""
    private var previewSeed: Float? = null
    private var popupRect: RectF? = null
    private var popupItems = listOf<String>()
    private var popupSel = 0
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    init { isClickable = false; isFocusable = false }

    fun showPreview(r: RectF, label: String, seed: Float? = null) { previewRect = r; previewLabel = label; previewSeed = seed; invalidate() }
    fun hidePreview() { if (previewRect != null) { previewRect = null; invalidate() } }
    fun showPopup(r: RectF, items: List<String>, sel: Int) { popupRect = r; popupItems = items; popupSel = sel; invalidate() }
    fun setPopupSel(sel: Int) { popupSel = sel; invalidate() }
    fun hidePopup() { if (popupRect != null) { popupRect = null; invalidate() } }

    override fun onDraw(c: Canvas) {
        val t = theme ?: return
        previewRect?.let { r ->
            fill.color = 0x40000000
            c.drawRoundRect(r.left, r.top + 2 * dp, r.right, r.bottom + 2 * dp, 10 * dp, 10 * dp, fill)
            fill.color = t.popup
            c.drawRoundRect(r, 10 * dp, 10 * dp, fill)
            text.color = t.text
            text.textSize = r.height() * 0.45f
            val cy = r.top + r.height() * 0.42f
            c.drawText(previewLabel, r.centerX(), cy - (text.descent() + text.ascent()) / 2f, text)
            val g = glow
            val seed = previewSeed
            if (g != null && g.enabled && seed != null) g.draw(c, r, 10 * dp, seed, 1f, SystemClock.uptimeMillis())
        }
        popupRect?.let { r ->
            fill.color = 0x40000000
            c.drawRoundRect(r.left, r.top + 2 * dp, r.right, r.bottom + 2 * dp, 10 * dp, 10 * dp, fill)
            fill.color = t.popup
            c.drawRoundRect(r, 10 * dp, 10 * dp, fill)
            val cw = r.width() / popupItems.size
            popupItems.forEachIndexed { i, s ->
                val cell = RectF(r.left + i * cw, r.top, r.left + (i + 1) * cw, r.bottom)
                if (i == popupSel) {
                    fill.color = t.accent
                    c.drawRoundRect(cell.left + 2 * dp, cell.top + 3 * dp, cell.right - 2 * dp, cell.bottom - 3 * dp, 8 * dp, 8 * dp, fill)
                }
                text.color = if (i == popupSel) t.onAccent else t.text
                text.textSize = if (s.length > 2) r.height() * 0.3f else r.height() * 0.42f
                c.drawText(s, cell.centerX(), cell.centerY() - (text.descent() + text.ascent()) / 2f, text)
            }
        }
    }
}
