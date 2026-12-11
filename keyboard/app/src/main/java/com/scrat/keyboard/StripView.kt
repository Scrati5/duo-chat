package com.scrat.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View

/** Top bar: three suggestion slots while typing, otherwise a small toolbar. */
@SuppressLint("ViewConstructor")
class StripView(ctx: Context, private val cb: Callback) : View(ctx) {
    interface Callback {
        fun onSuggestion(word: String, literal: Boolean)
        fun onToolbar(action: String)
    }

    private val dp = resources.displayMetrics.density
    var theme: KbTheme = KbTheme.from(ctx, Prefs(ctx)); set(v) { field = v; invalidate() }

    /** [left, middle, right]; null = empty slot. */
    private var slots: List<String?> = listOf(null, null, null)
    private var boldSlot = -1
    private var literalSlot = -1
    var clipChip: String? = null; set(v) { field = v; invalidate() }

    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressedX = -1f

    val showingSuggestions get() = slots.any { it != null }

    fun setSuggestions(s: List<String?>, bold: Int, literal: Int) {
        slots = s; boldSlot = bold; literalSlot = literal; invalidate()
    }

    fun clear() = setSuggestions(listOf(null, null, null), -1, -1)

    private val tools = listOf("clipboard" to Icons.CLIPBOARD, "emoji" to Icons.EMOJI)
    private val rightTools = listOf("settings" to Icons.SETTINGS, "hide" to Icons.HIDE)
    private val toolW get() = 52 * dp

    override fun onDraw(c: Canvas) {
        c.drawColor(theme.bg)
        val w = width.toFloat(); val h = height.toFloat()
        if (showingSuggestions) {
            val sw = w / 3f
            for (i in 0..2) {
                val s = slots[i] ?: continue
                val r = RectF(i * sw, 0f, (i + 1) * sw, h)
                if (pressedX in r.left..r.right) {
                    fill.color = theme.keyPressed
                    c.drawRoundRect(r.left + 4 * dp, 4 * dp, r.right - 4 * dp, h - 4 * dp, 8 * dp, 8 * dp, fill)
                }
                text.color = if (i == boldSlot) theme.text else if (i == literalSlot) theme.subText else theme.text
                text.typeface = if (i == boldSlot) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                text.textSize = 17 * dp * resources.configuration.fontScale.coerceAtMost(1.2f)
                val shown = TextUtils.ellipsize(if (i == literalSlot) "“$s”" else s, text, sw - 12 * dp, TextUtils.TruncateAt.END).toString()
                c.drawText(shown, r.centerX(), h / 2f - (text.descent() + text.ascent()) / 2f, text)
                if (i < 2 && slots[i + 1] != null) {
                    fill.color = theme.subText and 0x55FFFFFF
                    c.drawRect(r.right - 0.5f * dp, h * 0.28f, r.right + 0.5f * dp, h * 0.72f, fill)
                }
            }
        } else {
            val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.subText }
            tools.forEachIndexed { i, (_, icon) -> Icons.draw(c, icon, toolW * i + toolW / 2, h / 2, 22 * dp, ip) }
            rightTools.forEachIndexed { i, (_, icon) ->
                Icons.draw(c, icon, w - toolW * (rightTools.size - i) + toolW / 2, h / 2, 22 * dp, ip)
            }
            clipChip?.let { chip ->
                val left = toolW * tools.size + 6 * dp
                val right = w - toolW * rightTools.size - 6 * dp
                if (right - left > 60 * dp) {
                    fill.color = theme.key
                    c.drawRoundRect(left, 7 * dp, right, h - 7 * dp, 16 * dp, 16 * dp, fill)
                    ip.color = theme.accent
                    Icons.draw(c, Icons.CLIPBOARD, left + 18 * dp, h / 2, 16 * dp, ip)
                    text.color = theme.text; text.typeface = Typeface.DEFAULT; text.textSize = 14 * dp
                    text.textAlign = Paint.Align.LEFT
                    val s = TextUtils.ellipsize(chip.replace('\n', ' '), text, right - left - 42 * dp, TextUtils.TruncateAt.END)
                    c.drawText(s.toString(), left + 32 * dp, h / 2f - (text.descent() + text.ascent()) / 2f, text)
                    text.textAlign = Paint.Align.CENTER
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressedX = e.x; invalidate() }
            MotionEvent.ACTION_CANCEL -> { pressedX = -1f; invalidate() }
            MotionEvent.ACTION_UP -> {
                val x = pressedX; pressedX = -1f; invalidate()
                click(x)
            }
        }
        return true
    }

    private fun click(x: Float) {
        val w = width.toFloat()
        if (showingSuggestions) {
            val i = (x / (w / 3f)).toInt().coerceIn(0, 2)
            slots[i]?.let { cb.onSuggestion(it, i == literalSlot) }
            return
        }
        val li = (x / toolW).toInt()
        if (li < tools.size) { cb.onToolbar(tools[li].first); return }
        val ri = ((w - x) / toolW).toInt()
        if (ri < rightTools.size) { cb.onToolbar(rightTools[rightTools.size - 1 - ri].first); return }
        if (clipChip != null) cb.onToolbar("paste_chip")
    }
}
