package com.ascendin.pricepeek

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.util.LruCache
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** What the bubble read off the screen. */
data class ScreenRead(
    val store: Store?, // which store's page you're on (null: some other app / site)
    val pick: TitlePicker.Pick?,
    val fromEarlier: Boolean = false, // title remembered from when it was on screen
)

object C {
    val BG = Color.parseColor("#161A23")
    val CARD = Color.parseColor("#222736")
    val LINE = Color.parseColor("#343B4F")
    val TEXT = Color.WHITE
    val DIM = Color.parseColor("#9AA3B5")
    val ORANGE = Color.parseColor("#FF8A1F")
    val GREEN = Color.parseColor("#3DDC84")
    val AMBER = Color.parseColor("#F2B53A")
    val RED = Color.parseColor("#FF6B6B")
}

/** Full-screen overlay (dim + bottom sheet). Lives in the Accessibility service's window. */
@SuppressLint("SetTextI18n", "ViewConstructor")
class Panel(
    private val ctx: Context,
    private val wm: WindowManager,
    private val scope: CoroutineScope,
    private val onClosed: () -> Unit,
) {
    private val dp = ctx.resources.displayMetrics.density
    private fun d(v: Int) = (v * dp).toInt()

    private var root: FrameLayout? = null
    private val webs = HashMap<Store, StoreWeb>()
    private var job: Job? = null
    private var read: ScreenRead? = null
    private var check: Set<Store> = setOf(Store.TEMU)
    private var sortByMatch = false
    private var showWeak = false
    private var pageShown = false
    private var lastQuery = ""
    private var results: List<StoreResult> = emptyList()

    // views
    private lateinit var query: EditText
    private lateinit var summary: TextView
    private lateinit var info: TextView
    private lateinit var sortBtn: TextView
    private lateinit var pageBtn: TextView
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var webHost: FrameLayout
    private val chips = HashMap<String, TextView>()

    val isOpen get() = root != null

    fun open(r: ScreenRead, autoSearch: Boolean = true) {
        close()
        read = r
        check = when (r.store) {
            Store.AMAZON -> setOf(Store.TEMU)
            Store.TEMU -> setOf(Store.AMAZON)
            null -> setOf(Store.TEMU, Store.AMAZON)
        }
        build()
        val p = r.pick
        if (p != null) {
            query.setText(queryFor(p))
            if (autoSearch) go()
        } else {
            setSummary(C.AMBER, "Couldn't find a product title on screen. Type what you're looking for and tap Go.")
            query.requestFocus()
            query.postDelayed({ (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(query, 0) }, 250)
        }
    }

    /** Searching the same store you're on keeps the brand; searching the other one drops it. */
    private fun queryFor(p: TitlePicker.Pick): String {
        val same = read?.store != null && check == setOf(read?.store)
        return Matching.searchQuery(p.title, p.brand, sameStore = same)
    }

    fun close() {
        job?.cancel()
        webs.values.forEach { it.destroy() }
        webs.clear()
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        if (root != null) { root = null; onClosed() }
    }

    // ------------------------------------------------------------------ search

    private fun go() {
        val q = query.text.toString().trim()
        if (q.isBlank()) return
        lastQuery = q
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(query.windowToken, 0)
        job?.cancel()
        results = emptyList()
        showWeak = false
        render()
        setSummary(C.DIM, "Searching ${check.joinToString(" and ") { it.label }}…", textColor = C.TEXT)
        job = scope.launch {
            val stores = check.toList()
            val res = stores.map { s -> async { web(s).search(q) } }.awaitAll()
            results = res
            render()
        }
    }

    private fun web(s: Store): StoreWeb = webs.getOrPut(s) {
        StoreWeb(ctx, s).also { webHost.addView(it.web) }
    }

    private fun render() {
        list.removeAllViews()
        val all = results.flatMap { it.offers }
        val ranked = Parse.rank(lastQuery, all, sortByMatch)
        val shown = ranked.filter { it.match >= Matching.SHOW }
        val weak = ranked.filter { it.match < Matching.SHOW }
        val close = ranked.filter { it.match >= Matching.CLOSE }
        val cheapest = close.minByOrNull { it.price }
        sortBtn.text = if (sortByMatch) "Sort: best match" else "Sort: cheapest"
        info.text = if (results.isEmpty()) "match % = how close the title is" else "${shown.size} matches · match % = how close the title is"

        if (results.isNotEmpty()) {
            val blocked = results.filter { it.blocked }.map { it.store.label }
            val errors = results.filter { it.error.isNotBlank() && it.offers.isEmpty() && !it.blocked }.map { "${it.store.label}: ${it.error}" }
            val here = read?.pick?.price
            when {
                cheapest != null -> {
                    var t = "Cheapest close match on ${cheapest.store.label}: ${money(cheapest.price)} · ${pct(cheapest.match)} match · tap to open"
                    if (here != null && read?.store != null && read?.store != cheapest.store) {
                        val diff = here - cheapest.price
                        t += if (diff > 0.005) "\nThis page is ${money(here)}, so you'd save ${money(diff)}"
                        else "\nThis page (${money(here)}) is already cheaper by ${money(-diff)}"
                    }
                    setSummary(C.GREEN, t) { open(cheapest) }
                }
                shown.isNotEmpty() -> setSummary(C.AMBER,
                    "No close match. Nearest: ${money(shown.first().price)} · ${pct(shown.first().match)} match. Try fewer words, then Go.") { open(shown.first()) }
                blocked.isNotEmpty() -> setSummary(C.RED, blockedText()) { togglePage(true) }
                else -> setSummary(C.AMBER, if (all.isEmpty()) "No results. Try fewer or different words, then Go." else "No matches. Try fewer or different words, then Go.")
            }
            if (blocked.isNotEmpty() && (cheapest != null || shown.isNotEmpty())) summary.append("\n" + blockedText())
            errors.forEach { summary.append("\n$it") }
            Log.i("PPOVERLAY", "result offers=${all.size} shown=${shown.size} close=${close.size} :: ${summary.text.toString().replace('\n', ' ')}")
        }

        shown.forEach { list.addView(row(it, it === cheapest)) }
        if (weak.isNotEmpty()) {
            if (showWeak) weak.forEach { list.addView(row(it, false)) }
            else list.addView(text("Show ${weak.size} weak matches (under ${(Matching.SHOW * 100).toInt()}%)", 14f, C.ORANGE).apply {
                setPadding(d(4), d(14), d(4), d(14)); setOnClickListener { showWeak = true; render() }
            })
        }
    }

    private fun blockedText(): String {
        val b = results.filter { it.blocked }
        val login = b.filter { it.login }.map { it.store.label }
        val check = b.filter { !it.login }.map { it.store.label }
        return listOfNotNull(
            login.takeIf { it.isNotEmpty() }?.let { "${it.joinToString()} only shows search results when you're logged in. Tap Show page and log in once; PricePeek remembers it." },
            check.takeIf { it.isNotEmpty() }?.let { "${it.joinToString()} wants a robot check. Tap Show page, do it once, then Hide page." },
        ).joinToString("\n")
    }

    private fun open(o: Offer) {
        Log.i("PPOVERLAY", "open ${o.url}")
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(o.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
        close()
    }

    private fun togglePage(show: Boolean = !pageShown) {
        val wasShown = pageShown
        pageShown = show
        val s = results.firstOrNull { it.blocked }?.store ?: check.firstOrNull() ?: Store.TEMU
        val w = web(s)
        if (show && w.lastUrl.isBlank()) w.web.loadUrl(s.searchUrl(query.text.toString().ifBlank { "deals" }))
        // Hidden pages stay VISIBLE (an invisible WebView gets throttled and Temu stops rendering), just moved off to the side.
        webs.values.forEach { it.web.visibility = if (!show || it === w) View.VISIBLE else View.INVISIBLE }
        webHost.translationX = if (show) 0f else 20_000f
        scroll.visibility = if (show) View.GONE else View.VISIBLE
        pageBtn.text = if (show) "Hide page" else "Show page"
        // Back from a login / robot check: search again with the new cookies.
        if (wasShown && !show && results.any { it.blocked }) go()
    }

    // ------------------------------------------------------------------ views

    private fun build() {
        val screenH = ctx.resources.displayMetrics.heightPixels
        val rootView = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    if (pageShown) togglePage(false) else close(); return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        rootView.setBackgroundColor(Color.parseColor("#73000000"))
        rootView.setOnClickListener { close() }

        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(C.BG); cornerRadii = floatArrayOf(d(28).toFloat(), d(28).toFloat(), d(28).toFloat(), d(28).toFloat(), 0f, 0f, 0f, 0f)
            }
            setPadding(d(18), d(16), d(18), d(8))
            isClickable = true // don't let taps fall through to the dim area
        }
        rootView.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (screenH * 0.86).toInt(), Gravity.BOTTOM))

        // header
        sheet.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text("$  PricePeek", 22f, C.ORANGE, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(text("✕", 24f, C.DIM).apply { setPadding(d(12), d(4), d(4), d(4)); setOnClickListener { close() } })
        })

        // on screen
        val r = read!!
        val on = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = round(C.CARD, 18)
            setPadding(d(16), d(12), d(16), d(12))
            val where = r.store?.label ?: "this app"
            val price = r.pick?.price?.let { " · ${money(it)}" } ?: ""
            addView(text("On screen · $where$price", 13f, C.DIM))
            addView(text(r.pick?.title ?: "No product title found", 16f, C.TEXT).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END; setPadding(0, d(3), 0, 0) })
            when {
                r.pick == null -> {}
                r.fromEarlier -> addView(text("Read from the top of this page before you scrolled", 12f, C.DIM))
                !r.pick.strong -> addView(text("Best guess. Edit the search words below if it's wrong.", 12f, C.AMBER))
            }
        }
        sheet.addView(on, lp(top = 12))

        // check chips
        val chipRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        chipRow.addView(text("Check:", 15f, C.DIM).apply { setPadding(0, 0, d(8), 0) })
        for (name in listOf("Temu", "Amazon", "Both")) {
            val c = text(name, 15f, C.TEXT, bold = true).apply {
                setPadding(d(18), d(9), d(18), d(9))
                setOnClickListener {
                    check = when (name) { "Temu" -> setOf(Store.TEMU); "Amazon" -> setOf(Store.AMAZON); else -> setOf(Store.TEMU, Store.AMAZON) }
                    paintChips()
                    read?.pick?.let { p -> query.setText(queryFor(p)) }
                    go()
                }
            }
            chips[name] = c
            chipRow.addView(c, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = d(8) })
        }
        sheet.addView(chipRow, lp(top = 12))
        paintChips()

        // query + Go
        query = EditText(ctx).apply {
            setTextColor(C.TEXT); setHintTextColor(C.DIM); hint = "What are you looking for?"; textSize = 16f
            background = round(Color.TRANSPARENT, 16, stroke = C.LINE)
            setPadding(d(14), d(10), d(14), d(10))
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        sheet.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(query, LinearLayout.LayoutParams(0, d(52), 1f))
            addView(text("Go", 17f, Color.BLACK, bold = true).apply {
                gravity = Gravity.CENTER; background = round(C.ORANGE, 16); setOnClickListener { go() }
            }, LinearLayout.LayoutParams(d(68), d(52)).apply { marginStart = d(10) })
        }, lp(top = 12))

        summary = text("", 16f, Color.BLACK, bold = true).apply { setPadding(d(16), d(12), d(16), d(12)); visibility = View.GONE }
        sheet.addView(summary, lp(top = 12))

        // info row
        info = text("", 12f, C.DIM)
        sortBtn = text("Sort: cheapest", 13f, C.ORANGE, bold = true).apply {
            setPadding(d(8), d(8), d(8), d(8)); setOnClickListener { sortByMatch = !sortByMatch; render() }
        }
        pageBtn = text("Show page", 13f, C.ORANGE, bold = true).apply {
            setPadding(d(8), d(8), 0, d(8)); setOnClickListener { togglePage() }
        }
        sheet.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(info, LinearLayout.LayoutParams(0, -2, 1f)); addView(sortBtn); addView(pageBtn)
        }, lp(top = 6))

        // results over the (normally hidden) store pages
        val body = FrameLayout(ctx)
        webHost = FrameLayout(ctx).apply { translationX = 20_000f; background = round(Color.WHITE, 14) ; clipToOutline = true }
        body.addView(webHost, FrameLayout.LayoutParams(-1, -1))
        list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(ctx).apply { addView(list); isVerticalScrollBarEnabled = false }
        body.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        sheet.addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = d(4) })

        val lpw = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
        wm.addView(rootView, lpw)
        root = rootView
    }

    private fun paintChips() {
        val sel = when (check) { setOf(Store.TEMU) -> "Temu"; setOf(Store.AMAZON) -> "Amazon"; else -> "Both" }
        chips.forEach { (n, v) ->
            val on = n == sel
            v.background = round(if (on) C.ORANGE else C.CARD, 30, stroke = if (on) null else C.LINE)
            v.setTextColor(if (on) Color.BLACK else C.TEXT)
        }
    }

    private fun setSummary(bg: Int, t: String, textColor: Int = Color.BLACK, click: (() -> Unit)? = null) {
        summary.visibility = View.VISIBLE
        summary.text = t
        summary.setTextColor(textColor)
        summary.background = round(if (bg == C.DIM) C.CARD else bg, 18)
        summary.setOnClickListener(click?.let { f -> View.OnClickListener { f() } })
        summary.isClickable = click != null
    }

    private fun row(o: Offer, best: Boolean): View {
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = round(C.CARD, 18, stroke = if (best) C.GREEN else null, strokeW = 3)
            setPadding(d(12), d(12), d(14), d(12))
            setOnClickListener { open(o) }
        }
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = round(C.LINE, 12); clipToOutline = true }
        row.addView(img, LinearLayout.LayoutParams(d(72), d(72)).apply { marginEnd = d(12) })
        loadImage(img, o.image)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(o.title, 14.5f, C.TEXT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val meta = LinearLayout(ctx).apply { gravity = Gravity.BOTTOM }
        meta.addView(text(money(o.price), 20f, if (best) C.GREEN else C.TEXT, bold = true))
        val tags = buildList {
            add("${pct(o.match)} match")
            if (check.size > 1) add(o.store.label)
            if (o.ad) add("Ad")
        }.joinToString("  ")
        meta.addView(text("  $tags", 13f, C.DIM).apply { setPadding(0, 0, 0, d(3)) })
        col.addView(meta, lp(top = 4))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        return FrameLayout(ctx).apply { addView(row); setPadding(0, d(5), 0, d(5)) }
    }

    // ------------------------------------------------------------------ helpers

    private fun text(s: String, sp: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = s; textSize = sp; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun round(color: Int, radiusDp: Int, stroke: Int? = null, strokeW: Int = 1) = GradientDrawable().apply {
        setColor(color); cornerRadius = d(radiusDp).toFloat(); stroke?.let { setStroke(d(strokeW).coerceAtLeast(1), it) }
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(top) }

    private fun money(v: Double) = "$" + String.format(Locale.CANADA, "%,.2f", v)
    private fun pct(v: Double) = "${(v * 100).toInt()}%"

    private fun loadImage(iv: ImageView, url: String) {
        if (!url.startsWith("http")) return
        images.get(url)?.let { iv.setImageBitmap(it); return }
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    c.setRequestProperty("User-Agent", Store.TEMU.userAgent)
                    val bytes = c.inputStream.use { it.readBytes() }
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                    var s = 1
                    while (o.outWidth / (s * 2) >= 200 && o.outHeight / (s * 2) >= 200) s *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
                } catch (_: Exception) { null }
            }
            if (bmp != null) { images.put(url, bmp); iv.setImageBitmap(bmp) }
        }
    }

    companion object {
        private val images = LruCache<String, Bitmap>(60)
    }
}
