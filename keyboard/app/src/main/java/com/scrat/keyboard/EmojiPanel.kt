package com.scrat.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Small view that draws one icon path; optional auto-repeat while held (for backspace). */
@SuppressLint("ViewConstructor")
class IconButton(ctx: Context, private val icon: String, private val repeat: Boolean = false, private val onTap: () -> Unit) : View(ctx) {
    var color = 0xFF9AA0A6.toInt(); set(v) { field = v; invalidate() }
    var pressedColor = 0x22FFFFFF
    var iconSizeDp = 22f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val h = Handler(Looper.getMainLooper())
    private var pressed = false
    private val repeater = object : Runnable {
        override fun run() { onTap(); h.postDelayed(this, 60) }
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        if (pressed) {
            paint.color = pressedColor
            c.drawCircle(width / 2f, height / 2f, minOf(width, height) / 2f - 2 * d, paint)
        }
        paint.color = color
        Icons.draw(c, icon, width / 2f, height / 2f, iconSizeDp * d, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = true; invalidate()
                if (repeat) { onTap(); h.postDelayed(repeater, 400) }
            }
            MotionEvent.ACTION_UP -> {
                pressed = false; invalidate(); h.removeCallbacks(repeater)
                if (!repeat && e.x in 0f..width.toFloat() && e.y in 0f..height.toFloat()) onTap()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = false; invalidate(); h.removeCallbacks(repeater) }
        }
        return true
    }
}

/** Category tab: the category's emoji drawn as a one-colour silhouette. */
@SuppressLint("ViewConstructor")
class EmojiTab(ctx: Context, private val glyph: String?, private val icon: String?) : View(ctx) {
    var active = false; set(v) { field = v; invalidate() }
    var theme: KbTheme? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onDraw(c: Canvas) {
        val t = theme ?: return
        val d = resources.displayMetrics.density
        val col = if (active) t.accent else t.subText
        if (glyph != null) {
            paint.colorFilter = PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN)
            paint.textSize = 19 * d
            c.drawText(glyph, width / 2f, height / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
        } else if (icon != null) {
            paint.colorFilter = null; paint.color = col
            Icons.draw(c, icon, width / 2f, height / 2f, 21 * d, paint)
        }
        if (active) {
            paint.colorFilter = null; paint.color = t.accent
            c.drawRoundRect(width / 2f - 10 * d, height - 4 * d, width / 2f + 10 * d, height - 1.5f * d, 2 * d, 2 * d, paint)
        }
    }
}

@SuppressLint("ViewConstructor")
class EmojiPanel(ctx: Context, private val prefs: Prefs, private val theme: KbTheme, private val cb: Callback) : LinearLayout(ctx) {
    interface Callback {
        fun onEmoji(e: String)
        fun onAbc()
        fun onDelete()
        fun onSearchOpen()
        fun onFeedback()
    }

    private val dp = resources.displayMetrics.density
    private class Header(val title: String)
    private class Cell(val base: EmojiItem?, val shown: String)
    private class Section(val tab: EmojiTab, var start: Int)

    private val items = ArrayList<Any>()
    private val sections = ArrayList<Section>()
    private val grid = RecyclerView(ctx)
    private val tabs = LinearLayout(ctx)
    private val span = maxOf(6, (resources.displayMetrics.widthPixels / (44 * dp)).toInt())
    private val gridLm = GridLayoutManager(ctx, span)
    private val adapter = GridAdapter()
    var selftest = false
    private var abcView: View? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.bg)

        // Search box
        val search = TextView(ctx).apply {
            text = "Search emoji"
            setTextColor(theme.subText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding((40 * dp).toInt(), 0, (12 * dp).toInt(), 0)
            background = GradientDrawable().apply { setColor(theme.key); cornerRadius = 20 * dp }
            setOnClickListener { cb.onSearchOpen() }
        }
        val searchIcon = IconButton(ctx, Icons.SEARCH) { cb.onSearchOpen() }.apply { color = theme.subText; iconSizeDp = 20f }
        val searchWrap = FrameLayout(ctx).apply {
            setPadding((8 * dp).toInt(), (5 * dp).toInt(), (8 * dp).toInt(), (5 * dp).toInt())
            addView(search, FrameLayout.LayoutParams(-1, -1))
            addView(searchIcon, FrameLayout.LayoutParams((40 * dp).toInt(), -1))
        }
        addView(searchWrap, LayoutParams(-1, (46 * dp).toInt()))

        // Grid
        gridLm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = if (items.getOrNull(position) is Header) span else 1
        }
        grid.layoutManager = gridLm
        grid.adapter = adapter
        grid.itemAnimator = null
        grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) = syncTab()
        })
        addView(grid, LayoutParams(-1, 0, 1f))

        // Bottom bar: ABC | category tabs | backspace
        val bar = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val abc = TextView(ctx).apply {
            text = "ABC"; setTextColor(theme.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setOnClickListener { cb.onFeedback(); cb.onAbc() }
        }
        bar.addView(abc, LayoutParams((52 * dp).toInt(), -1))
        abcView = abc
        tabs.orientation = HORIZONTAL
        bar.addView(tabs, LayoutParams(0, -1, 1f))
        val del = IconButton(ctx, Icons.BACKSPACE, repeat = true) { cb.onFeedback(); cb.onDelete() }.apply {
            color = theme.text; pressedColor = theme.keyPressed
        }
        bar.addView(del, LayoutParams((52 * dp).toInt(), -1))
        addView(bar, LayoutParams(-1, (46 * dp).toInt()))
        rebuild()
    }

    /** Rebuilds the list (recents change after every pick). */
    fun rebuild() {
        items.clear(); sections.clear(); tabs.removeAllViews()
        val recents = prefs.recents()
        if (recents.isNotEmpty()) {
            addSection("Recently used", null, Icons.CLOCK, recents.map { Cell(EmojiData.item(it), it) })
        }
        for (c in EmojiData.categories) {
            addSection(c.title, if (c.path == null) c.icon else null, c.path, c.items.map { Cell(it, prefs.toneFor(it.emoji) ?: it.emoji) })
        }
        if (EmojiData.categories.isEmpty()) items += Header("Loading…")
        adapter.notifyDataSetChanged()
        syncTab()
        if (selftest) grid.post { logFirstCell() }
    }

    private fun addSection(title: String, glyph: String?, icon: String?, cells: List<Cell>) {
        val tab = EmojiTab(context, glyph, icon).also { it.theme = theme }
        val s = Section(tab, items.size)
        tab.setOnClickListener { gridLm.scrollToPositionWithOffset(s.start, 0); syncTab(s) }
        tabs.addView(tab, LayoutParams(0, -1, 1f))
        sections += s
        items += Header(title)
        items.addAll(cells)
    }

    fun scrollToStart() = gridLm.scrollToPositionWithOffset(0, 0)

    /** Jumps past "Recently used" to the first real category (used by the CI test). */
    private fun logFirstCell() {
        val first = items.indexOfFirst { it is Cell && (it as Cell).base?.emoji == EmojiData.categories.firstOrNull()?.items?.firstOrNull()?.emoji }
        if (first < 0) return
        gridLm.scrollToPositionWithOffset(first - 1, 0)
        grid.post {
            val v = gridLm.findViewByPosition(first) ?: return@post
            val loc = IntArray(2); v.getLocationOnScreen(loc)
            Log.i("TLTEST", "emojicell ${loc[0] + v.width / 2} ${loc[1] + v.height / 2} ${(items[first] as Cell).shown}")
            abcView?.let { a ->
                a.getLocationOnScreen(loc)
                Log.i("TLTEST", "emojiabc ${loc[0] + a.width / 2} ${loc[1] + a.height / 2}")
            }
        }
    }

    private fun syncTab(force: Section? = null) {
        val pos = gridLm.findFirstVisibleItemPosition()
        val cur = force ?: sections.lastOrNull { it.start <= pos + 1 } ?: sections.firstOrNull()
        for (s in sections) s.tab.active = s === cur
    }

    private fun pick(c: Cell, shown: String) {
        cb.onFeedback()
        cb.onEmoji(shown)
        prefs.pushRecent(shown)
    }

    private fun showTones(anchor: View, c: Cell) {
        val base = c.base ?: return
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            background = GradientDrawable().apply { setColor(theme.popup); cornerRadius = 12 * dp }
            elevation = 8 * dp
            setPadding((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
        }
        val pw = PopupWindow(row, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        pw.setBackgroundDrawable(ColorDrawable(0))
        pw.isClippingEnabled = false
        for (tone in EmojiData.TONES) {
            val e = EmojiData.withTone(base.emoji, tone)
            row.addView(TextView(context).apply {
                text = e; setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); gravity = Gravity.CENTER
                setOnClickListener {
                    prefs.setTone(base.emoji, e)
                    pw.dismiss()
                    pick(c, e)
                    val idx = items.indexOf(c)
                    if (idx >= 0) { items[idx] = Cell(base, e); adapter.notifyItemChanged(idx) }
                }
            }, LayoutParams((46 * dp).toInt(), (50 * dp).toInt()))
        }
        val w = (46 * 6 + 8) * dp
        pw.showAsDropDown(anchor, (anchor.width / 2 - w / 2).toInt(), -(anchor.height + 58 * dp).toInt())
    }

    private inner class GridAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size
        override fun getItemViewType(position: Int) = if (items[position] is Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val tv = TextView(parent.context)
            if (viewType == 0) {
                tv.setTextColor(theme.subText); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                tv.setPadding((12 * dp).toInt(), (10 * dp).toInt(), 0, (4 * dp).toInt())
                tv.layoutParams = RecyclerView.LayoutParams(-1, -2)
            } else {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f)
                tv.gravity = Gravity.CENTER
                tv.layoutParams = RecyclerView.LayoutParams(-1, (48 * dp).toInt())
                tv.background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(theme.keyPressed), null,
                    GradientDrawable().apply { setColor(-1); cornerRadius = 10 * dp })
            }
            return object : RecyclerView.ViewHolder(tv) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val tv = holder.itemView as TextView
            when (val item = items[position]) {
                is Header -> tv.text = item.title.uppercase()
                is Cell -> {
                    tv.text = item.shown
                    tv.setOnClickListener { pick(item, item.shown) }
                    tv.setOnLongClickListener { v ->
                        if (item.base?.tones == true) { showTones(v, item); true } else false
                    }
                }
            }
        }
    }
}

/** Horizontal strip of emoji used for search results. */
@SuppressLint("ViewConstructor")
class EmojiStrip(ctx: Context, private val onPick: (String) -> Unit) : RecyclerView(ctx) {
    private var list = listOf<String>()
    private val dp = resources.displayMetrics.density

    init {
        layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
        itemAnimator = null
        adapter = object : Adapter<ViewHolder>() {
            override fun getItemCount() = list.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
                val tv = TextView(parent.context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); gravity = Gravity.CENTER
                    layoutParams = LayoutParams((48 * dp).toInt(), -1)
                }
                return object : ViewHolder(tv) {}
            }
            override fun onBindViewHolder(holder: ViewHolder, position: Int) {
                val e = list[position]
                (holder.itemView as TextView).text = e
                holder.itemView.setOnClickListener { onPick(e) }
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun show(emojis: List<String>) { list = emojis; adapter?.notifyDataSetChanged(); scrollToPosition(0) }
}
