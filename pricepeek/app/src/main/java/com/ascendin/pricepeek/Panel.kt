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
    val url: String? = null, // browser address, when there is one
    val asin: String? = null, // Amazon listing id, when it can be seen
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
    private lateinit var historyScroll: ScrollView
    private lateinit var controls: LinearLayout
    private lateinit var historyCol: LinearLayout
    private var historyShown = false
    private var historyJob: Job? = null
    private var autoHistoryDone = false
    private val prefs get() = ctx.getSharedPreferences("pp", Context.MODE_PRIVATE)

    /** What a history view is about. [lookup]: Amazon search words to find the listing when the ASIN isn't known. */
    private data class HTarget(val title: String, val store: Store?, val asin: String?, val key: String, val lookup: String?)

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
        if (p?.price != null) { val e = listOf(onScreenTarget(r).key to p.price); scope.launch(Dispatchers.IO) { History.record(ctx, e) } }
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
        historyJob?.cancel()
        historyShown = false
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
            val seen = res.flatMap { it.offers }.map { it.copy(match = Matching.score(q, it.title)) }.filter { it.match >= Matching.SHOW }
            withContext(Dispatchers.IO) { History.record(ctx, seen.map { History.key(it) to it.price }) }
            if (prefs.getBoolean("autotest", false) && !autoHistoryDone && read?.asin != null) {
                autoHistoryDone = true
                read?.let { showHistory(onScreenTarget(it)) }
            }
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

    // ------------------------------------------------------------------ price history

    private fun onScreenTarget(r: ScreenRead): HTarget {
        val p = r.pick!!
        val key = when (r.store) {
            Store.AMAZON -> r.asin?.let { History.amazonKey(it) }
            Store.TEMU -> History.temuId(r.url)?.let { "t:$it" }
            null -> null
        } ?: History.titleKey(r.store, p.title)
        val lookup = if (r.store == Store.AMAZON && r.asin == null) Matching.searchQuery(p.title, p.brand, sameStore = true) else null
        return HTarget(p.title, r.store, r.asin, key, lookup)
    }

    private val ranges = listOf("1M" to 30, "3M" to 90, "6M" to 180, "1Y" to 365)

    private fun showHistory(t: HTarget) {
        historyShown = true
        if (pageShown) { pageShown = false; webHost.translationX = 20_000f; pageBtn.text = "Show page" }
        scroll.visibility = View.GONE
        controls.visibility = View.GONE
        historyScroll.visibility = View.VISIBLE
        historyScroll.scrollTo(0, 0)
        renderHistory(t)
    }

    private fun hideHistory() {
        historyShown = false
        historyJob?.cancel()
        historyScroll.visibility = View.GONE
        scroll.visibility = View.VISIBLE
        controls.visibility = View.VISIBLE
    }

    private fun renderHistory(t: HTarget) {
        historyJob?.cancel()
        val col = historyCol
        col.removeAllViews()
        val days = prefs.getInt("range_days", 180)
        val rangeName = when (days) { 30 -> "month"; 90 -> "3 months"; 365 -> "year"; else -> "6 months" }

        col.addView(text("←  Back to results", 14f, C.ORANGE, bold = true).apply { setPadding(0, d(8), 0, d(8)); setOnClickListener { hideHistory() } })
        col.addView(text(t.title, 15f, C.TEXT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })

        val chipRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        for ((name, n) in ranges) {
            val on = n == days
            chipRow.addView(text(name, 14f, if (on) Color.BLACK else C.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                background = round(if (on) C.ORANGE else C.CARD, 30, stroke = if (on) null else C.LINE)
                setOnClickListener { prefs.edit().putInt("range_days", n).apply(); renderHistory(t) }
            }, LinearLayout.LayoutParams(d(58), d(38)).apply { marginEnd = d(8) })
        }
        col.addView(chipRow, lp(top = 12))

        val amazonChart = t.store == Store.AMAZON || t.asin != null
        var status: TextView? = null
        var chartWeb: android.webkit.WebView? = null
        var links: LinearLayout? = null
        if (amazonChart) {
            col.addView(text("Amazon.ca price · last $rangeName", 16f, C.TEXT, bold = true), lp(top = 18))
            // A real browser view: chart sites sit behind Cloudflare, which lets a browser through more readily than a plain download.
            chartWeb = android.webkit.WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.userAgentString = Store.TEMU.userAgent
                setBackgroundColor(Color.WHITE); visibility = View.GONE
                background = round(Color.WHITE, 14); clipToOutline = true
                isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
            }
            val chartW = ctx.resources.displayMetrics.widthPixels - d(36)
            col.addView(chartWeb, LinearLayout.LayoutParams(-1, chartW * 460 / 900 + d(8)).apply { topMargin = d(8) })
            status = text("Loading the chart…", 13f, C.DIM)
            col.addView(status, lp(top = 6))
            links = LinearLayout(ctx).apply { visibility = View.GONE }
            col.addView(links, lp(top = 4))
        }

        col.addView(text("Prices PricePeek has seen", 16f, C.TEXT, bold = true), lp(top = 20))
        val own = HistoryChart(ctx).apply { this.days = days; visibility = View.GONE }
        col.addView(own, lp(top = 8))
        val ownText = text("", 13f, C.DIM)
        col.addView(ownText, lp(top = 6))
        if (t.store == Store.TEMU) col.addView(text(
            "Temu doesn't publish price history, so this only covers prices PricePeek has seen while you check items.", 12f, C.DIM), lp(top = 6))

        historyJob = scope.launch {
            var asin = t.asin
            // Amazon app pages don't show the listing id: find it with an Amazon search for this exact title.
            if (amazonChart && asin == null && t.lookup != null) {
                status?.text = "Finding this item's Amazon.ca listing…"
                val r = web(Store.AMAZON).search(t.lookup)
                val best = Parse.rank(t.lookup, r.offers, byMatch = true).firstOrNull { it.match >= 0.75 }
                asin = best?.let { History.asin(it.url) }
                status?.text = when {
                    best != null -> "Matched to: ${best.title.take(90)}"
                    r.blocked -> "Amazon wants a robot check, so the listing couldn't be found. Tap Show page, do it, then try again."
                    else -> "Couldn't find this exact item on Amazon.ca, so there's no Amazon chart."
                }
            }
            if (amazonChart && asin != null) {
                val a = asin
                val source = chartWeb?.let { loadChart(it, a, days) }
                if (source == "none") {
                    val note = "Keepa has no price history for this listing yet (it's new, or nobody tracks it)."
                    if (t.asin != null) status?.text = note else status?.append("\n$note")
                } else if (source != null) {
                    chartWeb?.visibility = View.VISIBLE
                    val note = "Chart from $source."
                    if (t.asin != null) status?.text = note else status?.append("\n$note")
                } else {
                    val msg = "The chart didn't load. Open it on:"
                    if (t.asin != null) status?.text = msg else status?.append("\n$msg")
                }
                links?.apply {
                    visibility = View.VISIBLE
                    addView(text("Keepa ↗", 14f, C.ORANGE, bold = true).apply { setPadding(0, d(8), d(20), d(8)); setOnClickListener { openUrl(History.keepaPage(a)) } })
                    addView(text("camelcamelcamel ↗", 14f, C.ORANGE, bold = true).apply { setPadding(0, d(8), 0, d(8)); setOnClickListener { openUrl(History.camelPage(a)) } })
                }
            } else if (amazonChart && asin == null && t.lookup == null) status?.text = "No Amazon listing id for this item."

            // our own record (plus the Amazon listing's, once matched)
            val keys = listOfNotNull(t.key, asin?.let { History.amazonKey(it) }).distinct()
            val pts = withContext(Dispatchers.IO) { keys.flatMap { History.get(ctx, it, days) } }
                .groupBy { it.t / (24 * 3600_000L) }.map { (_, v) -> v.maxBy { it.t } }.sortedBy { it.t }
            val df = java.text.SimpleDateFormat("MMM d", Locale.CANADA)
            when {
                pts.size >= 2 -> {
                    own.points = pts; own.visibility = View.VISIBLE
                    ownText.text = "Lowest ${money(pts.minOf { it.price })} · Highest ${money(pts.maxOf { it.price })} · " +
                        "Last ${money(pts.last().price)} (${df.format(java.util.Date(pts.last().t))}) · ${pts.size} checks"
                }
                pts.size == 1 -> ownText.text = "Seen once so far: ${money(pts[0].price)} on ${df.format(java.util.Date(pts[0].t))}. Check it again on other days and the line fills in."
                else -> ownText.text = "Nothing recorded yet. Every time you check an item, PricePeek saves its price here."
            }
            Log.i("PPHISTORY", "asin=$asin chart=${chartWeb?.visibility == View.VISIBLE} status=${status?.text?.toString()?.replace('\n', ' ')} own=${pts.size}")
        }
    }

    /**
     * Shows Keepa's chart, or camelcamelcamel's if Keepa sends an error picture (smaller than asked for).
     * Returns the source name, or null if neither loaded.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadChart(w: android.webkit.WebView, asin: String, days: Int): String? =
        kotlinx.coroutines.withTimeoutOrNull(20_000) {
            kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                w.webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onReceivedTitle(view: android.webkit.WebView, title: String?) {
                        if (!cont.isActive) return
                        when {
                            title == "ok:keepa" -> cont.resumeWith(Result.success("Keepa"))
                            title == "ok:camel" -> cont.resumeWith(Result.success("camelcamelcamel"))
                            title == "fail" -> cont.resumeWith(Result.success(null))
                            title == "nohist" -> cont.resumeWith(Result.success("none"))
                        }
                    }
                }
                val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;background:#fff}img{width:100%;display:block}</style></head><body><img id="i">
<script>
var K="${History.keepaChart(asin, days)}", C="${History.camelChart(asin, days)}";
function show(s,n){document.getElementById('i').src=s;document.title='ok:'+n;}
var kSmall=false;
function fail(){document.title=kSmall?'nohist':'fail';}
function camel(){var c=new Image();c.onload=function(){c.naturalWidth>=400?show(C,'camel'):fail();};c.onerror=fail;c.src=C;}
var k=new Image();k.onload=function(){if(k.naturalWidth>=800)show(K,'keepa');else{kSmall=true;camel();}};k.onerror=camel;k.src=K;
</script></body></html>"""
                w.loadDataWithBaseURL("https://ca.camelcamelcamel.com/", html, "text/html", "utf-8", null)
                w.setOnTouchListener { _, e -> if (e.action == android.view.MotionEvent.ACTION_UP) openUrl(History.keepaPage(asin)); true }
            }
        }

    private fun openUrl(u: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        close()
    }

    // ------------------------------------------------------------------ views

    private fun build() {
        val screenH = ctx.resources.displayMetrics.heightPixels
        val rootView = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    when { historyShown -> hideHistory(); pageShown -> togglePage(false); else -> close() }; return true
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

        // everything above the results; hidden while the price history is open
        controls = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        sheet.addView(controls, lp())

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
            if (r.pick != null) addView(text("📈  Price history", 14f, C.ORANGE, bold = true).apply {
                setPadding(0, d(10), d(16), d(2)); setOnClickListener { showHistory(onScreenTarget(r)) }
            })
        }
        controls.addView(on, lp(top = 12))

        // check chips
        val chipRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        chipRow.addView(text("Check:", 15f, C.DIM).apply { setPadding(0, 0, d(8), 0) })
        for (name in listOf("Temu", "Amazon", "Both")) {
            val c = text(name, 15f, C.TEXT, bold = true).apply {
                setPadding(d(14), d(9), d(14), d(9))
                setOnClickListener {
                    check = when (name) { "Temu" -> setOf(Store.TEMU); "Amazon" -> setOf(Store.AMAZON); else -> setOf(Store.TEMU, Store.AMAZON) }
                    paintChips()
                    read?.pick?.let { p -> query.setText(queryFor(p)) }
                    go()
                }
            }
            chips[name] = c
            chipRow.addView(c, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = d(6) })
        }
        controls.addView(chipRow, lp(top = 12))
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
        controls.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(query, LinearLayout.LayoutParams(0, d(52), 1f))
            addView(text("Go", 17f, Color.BLACK, bold = true).apply {
                gravity = Gravity.CENTER; background = round(C.ORANGE, 16); setOnClickListener { go() }
            }, LinearLayout.LayoutParams(d(68), d(52)).apply { marginStart = d(10) })
        }, lp(top = 12))

        summary = text("", 16f, Color.BLACK, bold = true).apply { setPadding(d(16), d(12), d(16), d(12)); visibility = View.GONE }
        controls.addView(summary, lp(top = 12))

        // info row
        info = text("", 12f, C.DIM)
        sortBtn = text("Sort: cheapest", 13f, C.ORANGE, bold = true).apply {
            setPadding(d(8), d(8), d(8), d(8)); setOnClickListener { sortByMatch = !sortByMatch; render() }
        }
        pageBtn = text("Show page", 13f, C.ORANGE, bold = true).apply {
            setPadding(d(8), d(8), 0, d(8)); setOnClickListener { togglePage() }
        }
        controls.addView(LinearLayout(ctx).apply {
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
        historyCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, d(16)) }
        historyScroll = ScrollView(ctx).apply { addView(historyCol); visibility = View.GONE; setBackgroundColor(C.BG) }
        body.addView(historyScroll, FrameLayout.LayoutParams(-1, -1))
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
        row.addView(text("📈", 20f, C.ORANGE).apply {
            gravity = Gravity.CENTER; contentDescription = "Price history"
            setOnClickListener { showHistory(HTarget(o.title, o.store, History.asin(o.url).takeIf { o.store == Store.AMAZON }, History.key(o), null)) }
        }, LinearLayout.LayoutParams(d(44), d(56)))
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
        scope.launch { loadBitmap(url, 200)?.let { iv.setImageBitmap(it) } }
    }

    /** Downloads and decodes an image; null if it fails or is a tiny placeholder. */
    private suspend fun loadBitmap(url: String, maxPx: Int, minBytes: Int = 0): Bitmap? {
        images.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
                try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    c.setRequestProperty("User-Agent", Store.TEMU.userAgent)
                    if (c.responseCode !in 200..299) return@withContext null
                    val bytes = c.inputStream.use { it.readBytes() }
                    if (bytes.size < minBytes) return@withContext null
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                    if (o.outWidth <= 0) return@withContext null
                    var s = 1
                    while (o.outWidth / (s * 2) >= maxPx && o.outHeight / (s * 2) >= maxPx) s *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
                        ?.also { images.put(url, it) }
                } catch (_: Exception) { null }
        }
    }

    companion object {
        private val images = LruCache<String, Bitmap>(60)
    }
}
