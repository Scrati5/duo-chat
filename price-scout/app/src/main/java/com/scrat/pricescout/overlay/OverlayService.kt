package com.scrat.pricescout.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.scrat.pricescout.Confidence
import com.scrat.pricescout.Engine
import com.scrat.pricescout.FakeSale
import com.scrat.pricescout.Gemini
import com.scrat.pricescout.MainActivity
import com.scrat.pricescout.Matching
import com.scrat.pricescout.Offer
import com.scrat.pricescout.Query
import com.scrat.pricescout.SourceResult
import com.scrat.pricescout.Verdict
import com.scrat.pricescout.sources.LinkResolver
import com.scrat.pricescout.sources.Parsers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * Floating price-check bubble over shopping apps and browsers.
 * An Accessibility service may add TYPE_ACCESSIBILITY_OVERLAY windows without the "draw over apps"
 * permission, and can read the text of the app on screen (or take a screenshot as a fallback).
 */
class OverlayService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private lateinit var engine: Engine
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var bubble: View? = null
    private var panel: View? = null
    private var currentPkg = ""
    private var job: Job? = null
    private var autoTested = false

    override fun onServiceConnected() {
        wm = getSystemService(WindowManager::class.java)
        engine = Engine(this)
        Log.i(TAG, "service connected")
        engine.prefs.overlaySeen = "service started, waiting for an app"
        // The service often starts while a shopping app is already open: no window event comes for it,
        // so look at what's on screen now (and again shortly, once the window list has settled).
        scope.launch { for (d in listOf(300L, 1500L)) { delay(d); onForeground(activePkg()) } }
        getSharedPreferences("prefs", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefListener)
    }

    private val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "bubble_size" || key == "overlay_on" || key == "overlay_all") scope.launch {
            val shown = bubble != null
            hideBubble()
            val p = currentPkg
            currentPkg = ""
            if (shown || key != "bubble_size") onForeground(p.ifBlank { activePkg() })
        }
    }

    private fun activePkg(): String? =
        runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
            ?: runCatching { windows.firstOrNull { it.isActive && it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }?.root?.packageName?.toString() }.getOrNull()

    private fun activeIsApp(): Boolean = runCatching {
        windows.any { it.isActive && it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == packageName }
    }.getOrDefault(false)

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onForeground(e.packageName?.toString(), fromStateChange = true)
            // Samsung/One UI doesn't always send a state change when switching apps; the window list change is reliable.
            // Our own bubble/panel windows also fire this, so it never counts as "Price Scout is open".
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> activePkg()?.takeIf { it != packageName }?.let { onForeground(it) }
        }
    }

    private fun onForeground(p: String?, fromStateChange: Boolean = false) {
        val pkg = p ?: return
        if (!::engine.isInitialized) return
        if (pkg in IGNORE || pkg.contains("inputmethod") || pkg.contains("keyboard") || pkg.contains("honeyboard")) return
        if (pkg == packageName) {
            // Our own overlay windows also send state changes: only hide when Price Scout's activity is really in front.
            if (fromStateChange && panel == null && bubble != null && activePkg() == packageName && activeIsApp()) { hideBubble(); currentPkg = pkg; Log.i(TAG, "own app: bubble hidden") }
            return
        }
        val show = engine.prefs.overlayOn && (pkg in TARGETS || engine.prefs.overlayEverywhere)
        if (pkg == currentPkg && (bubble != null) == show) return
        currentPkg = pkg
        Log.i(TAG, "foreground=$pkg bubble=$show")
        engine.prefs.overlaySeen = "last app: $pkg (" + (if (show) "bubble shown" else "not a shopping app") + ")"
        if (show) showBubble() else { hideBubble(); closePanel() }
        if (show && engine.prefs.overlayAutotest && !autoTested) {
            autoTested = true
            scope.launch { delay(12_000); check() }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        hideBubble(); closePanel(); scope.cancel()
        super.onDestroy()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun baseParams(w: Int, h: Int, focusable: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    )

    // ------------------------------------------------------------------ bubble
    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        if (bubble != null) return
        val sizeDp = engine.prefs.bubbleSizeDp
        val size = dp(sizeDp)
        val v = TextView(this).apply {
            text = "$"
            setTextColor(Color.parseColor("#06260F"))
            textSize = sizeDp * 0.42f
            alpha = 0.88f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#4ADE80")); setStroke(dp(if (sizeDp < 40) 1 else 2), Color.WHITE) }
            elevation = dp(4).toFloat()
            contentDescription = "Price Scout: check this item"
        }
        val lp = baseParams(size, size).apply {
            gravity = Gravity.TOP or Gravity.START
            val dm = resources.displayMetrics
            x = engine.prefs.bubbleX.takeIf { it >= 0 } ?: (dm.widthPixels - size - dp(6))
            y = engine.prefs.bubbleY.takeIf { it >= 0 } ?: (dm.heightPixels * 0.42).toInt()
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        v.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; startX = lp.x; startY = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX; val dy = ev.rawY - downY
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > dp(8)) moved = true
                    if (moved) { lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt(); runCatching { wm.updateViewLayout(v, lp) } }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) { engine.prefs.bubbleX = lp.x; engine.prefs.bubbleY = lp.y } else check()
                    true
                }
                else -> false
            }
        }
        runCatching { wm.addView(v, lp); bubble = v }.onFailure {
            Log.w(TAG, "bubble failed", it)
            engine.prefs.overlaySeen = "bubble could not be drawn: ${it.javaClass.simpleName} ${it.message}"
        }
    }

    private fun hideBubble() { bubble?.let { runCatching { wm.removeView(it) } }; bubble = null }
    private fun closePanel() { job?.cancel(); panel?.let { runCatching { wm.removeView(it) } }; panel = null }

    // ------------------------------------------------------------------ reading the screen
    private data class Read(val query: Query?, val how: String)

    private fun collect(root: AccessibilityNodeInfo?): Pair<List<ScreenReader.Node>, String?> {
        val out = mutableListOf<ScreenReader.Node>()
        var url: String? = null
        val r = Rect()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 60 || out.size > 1500) return
            val id = n.viewIdResourceName.orEmpty()
            val t = n.text?.toString()?.trim().orEmpty()
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            if (url == null && (id.endsWith("url_bar") || id.endsWith("location_bar_edit_text") || id.endsWith("url_field") || id.contains("address"))) {
                url = ScreenReader.urlFrom(t)
            }
            if (n.isVisibleToUser) {
                n.getBoundsInScreen(r)
                if (t.isNotEmpty()) out += ScreenReader.Node(t, r.top, r.left, r.height())
                else if (d.isNotEmpty() && d.length < 300) out += ScreenReader.Node(d, r.top, r.left, r.height())
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out to url
    }

    private fun storeFor(pkg: String) = when {
        pkg.contains("amazon") -> "Amazon.ca"
        pkg.contains("walmart") -> "Walmart"
        pkg.contains("bestbuy") -> "Best Buy"
        pkg.contains("costco") -> "Costco"
        else -> "On screen"
    }

    private suspend fun readScreen(): Read {
        val pkg = currentPkg
        val (nodes, url) = collect(rootInActiveWindow)
        Log.i(TAG, "read pkg=$pkg nodes=${nodes.size} url=$url")
        // 1. Browsers: the address bar gives us the product page itself.
        if (url != null && !ScreenReader.isSearchUrl(url)) {
            val q = runCatching { LinkResolver.resolve(this, url) }.getOrNull()
            if (q != null && q.text.length > 3) {
                // Stores that render prices with JavaScript give no price to a plain fetch: take it off the screen.
                if (q.shared == null) {
                    val seen = ScreenReader.extract(nodes, resources.displayMetrics.heightPixels)
                    if (seen?.price != null) return Read(q.copy(shared = Offer(LinkResolver.storeName(java.net.URI(url).host.orEmpty()), q.text, seen.price,
                        seen.was?.takeIf { it > seen.price }, url, "", "screen", url, "On your screen")), "page link + screen")
                }
                return Read(q, "page link")
            }
        }
        val h = resources.displayMetrics.heightPixels
        val g = Gemini(engine.prefs)
        // 2. App text -> Gemini (best) or heuristics.
        if (nodes.size >= 6) {
            if (g.enabled) runCatching { fromTextWithGemini(g, nodes, pkg) }.getOrNull()?.let { return Read(it, "screen text (Gemini)") }
            ScreenReader.extract(nodes, h)?.let { s ->
                return Read(toQuery(s.title, s.price, s.was, storeFor(pkg), url), "screen text")
            }
        }
        // 3. Nothing readable (game-engine / web canvas): screenshot -> Gemini.
        if (g.enabled && Build.VERSION.SDK_INT >= 30) {
            val png = screenshot()
            if (png != null) runCatching { fromImageWithGemini(g, png, pkg) }.getOrNull()?.let { return Read(it, "screenshot (Gemini)") }
        }
        return Read(null, if (g.enabled) "nothing readable" else "nothing readable; a Gemini key lets it use a screenshot")
    }

    private fun toQuery(title: String, price: Double?, was: Double?, store: String, url: String?): Query {
        val shared = price?.let { Offer(store, title, it, was?.takeIf { w -> w > it }, url.orEmpty(), "", "screen", "screen-" + title.lowercase().take(60), "On your screen") }
        return Query(LinkResolver.shortName(title), shared = shared)
    }

    private val EXTRACT = """
        Reply with ONLY JSON: {"product": "full product name with brand and model", "search_query": "brand + model, short",
        "price": null or current price in CAD, "was_price": null or the crossed-out / list / regular price, "store": "store name or empty",
        "is_product_page": true}
        If this is not a single product page (search results, cart, home page), set is_product_page false and pick the most prominent product.
    """.trimIndent()

    private fun parseGemini(text: String, pkg: String): Query? {
        val o = Gemini.extractJson(text) as? JSONObject ?: return null
        val name = o.optString("product").trim()
        val q = o.optString("search_query").ifBlank { name }.trim()
        if (q.length < 3) return null
        val price = o.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0 }
        val was = o.optDouble("was_price", Double.NaN).takeIf { !it.isNaN() }
        val store = o.optString("store").ifBlank { storeFor(pkg) }
        return toQuery(name.ifBlank { q }, price, was, store, null).copy(text = q)
    }

    private suspend fun fromTextWithGemini(g: Gemini, nodes: List<ScreenReader.Node>, pkg: String): Query? = withContext(Dispatchers.IO) {
        val text = nodes.sortedBy { it.top }.joinToString("\n") { it.text }.take(6000)
        val (t, _) = g.generate(JSONArray().put(g.textPart("Text from a shopping app screen (app: $pkg), top to bottom:\n---\n$text\n---\n$EXTRACT")), json = true, kind = "text")
        parseGemini(t, pkg)
    }

    private suspend fun fromImageWithGemini(g: Gemini, png: ByteArray, pkg: String): Query? = withContext(Dispatchers.IO) {
        val (t, _) = g.generate(JSONArray().put(g.imagePart(png, "image/jpeg")).put(g.textPart("Screenshot of a shopping app or website (app: $pkg).\n$EXTRACT")), json = true, kind = "text")
        parseGemini(t, pkg)
    }

    private suspend fun screenshot(): ByteArray? = if (Build.VERSION.SDK_INT < 30) null else suspendCancellableCoroutine { cont ->
        hideBubbleTemporarily(true)
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                hideBubbleTemporarily(false)
                val bmp = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                r.hardwareBuffer.close()
                val out = bmp?.let {
                    val scale = 1280f / maxOf(it.width, it.height)
                    val s = if (scale < 1f) Bitmap.createScaledBitmap(it, (it.width * scale).toInt(), (it.height * scale).toInt(), true) else it
                    ByteArrayOutputStream().also { o -> s.compress(Bitmap.CompressFormat.JPEG, 80, o) }.toByteArray()
                }
                if (cont.isActive) cont.resume(out)
            }
            override fun onFailure(code: Int) { hideBubbleTemporarily(false); if (cont.isActive) cont.resume(null) }
        })
    }

    private fun hideBubbleTemporarily(hide: Boolean) { bubble?.visibility = if (hide) View.INVISIBLE else View.VISIBLE; panel?.visibility = if (hide) View.INVISIBLE else View.VISIBLE }

    // ------------------------------------------------------------------ panel
    private lateinit var body: LinearLayout

    private fun tv(s: String, size: Float = 14f, color: String = "#FFFFFF", bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(Color.parseColor(color)); if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun openPanel() {
        closePanel()
        val dm = resources.displayMetrics
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.parseColor("#F2181B22")); setStroke(dp(1), Color.parseColor("#4ADE80")) }
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(tv("Price Scout", 16f, "#4ADE80", true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(tv("✕", 20f, "#9AA3B2").apply { setPadding(dp(12), 0, dp(4), 0); setOnClickListener { closePanel() } })
        card.addView(header)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(body) }
        card.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        val frame = FrameLayout(this).apply { setPadding(dp(8), 0, dp(8), dp(8)); addView(card) }
        val lp = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM
            y = dp(40)
        }
        scroll.isVerticalScrollBarEnabled = true
        // cap height at ~55% of the screen
        scroll.viewTreeObserver.addOnGlobalLayoutListener {
            val max = (dm.heightPixels * 0.55).toInt()
            if (scroll.height > max) { scroll.layoutParams = scroll.layoutParams.apply { height = max } }
        }
        runCatching { wm.addView(frame, lp); panel = frame }
    }

    private fun status(s: String) { body.addView(tv(s, 13f, "#9AA3B2")) }

    fun check() {
        openPanel()
        status("Reading the product on screen…")
        job = scope.launch {
            val r = readScreen()
            val q = r.query
            body.removeAllViews()
            if (q == null) {
                body.addView(tv("Couldn't find a product on this screen (${r.how}).", 14f))
                body.addView(tv("Open a single product page and tap the bubble again.", 13f, "#9AA3B2"))
                Log.i(TAG, "result none how=${r.how}")
                return@launch
            }
            Log.i(TAG, "read query=${q.text} price=${q.shared?.price} was=${q.shared?.wasPrice} how=${r.how}")
            body.addView(tv(q.shared?.title ?: q.text, 15f, bold = true).apply { maxLines = 3 })
            q.shared?.let { s ->
                body.addView(tv("On screen: ${FakeSale.money(s.price)}" + (s.wasPrice?.let { " (was ${FakeSale.money(it)})" } ?: "") + " · ${s.store}", 14f))
            }
            body.addView(tv("Read from ${r.how}. Checking stores…", 12f, "#9AA3B2"))
            val live = mutableMapOf<String, SourceResult>()
            val progress = tv("", 12f, "#9AA3B2")
            body.addView(progress)
            engine.search(q) { sr ->
                live[sr.source] = sr
                progress.text = live.values.joinToString("  ") { "${it.source}: ${it.error?.let { "×" } ?: it.offers.count { o -> o.match >= Matching.SAME }}" }
            }
            val offers = engine.merge(q, live.values.toList())
            withContext(Dispatchers.IO) { engine.record(q, offers) }
            show(q, offers)
        }
    }

    private suspend fun show(q: Query, offers: List<Offer>) {
        val market = offers.filter { it.match >= Matching.SAME }
        val solid = market.filter { it.confidence != Confidence.AI }
        val best = (solid.ifEmpty { market }).minByOrNull { it.price }
        val mine = q.shared
        if (mine != null) {
            // Amazon on screen: use the Keepa/camel history of the matching Amazon listing.
            val chart = if (mine.store.startsWith("Amazon")) market.firstOrNull { it.source == "amazon" }?.listingId?.let { engine.chartFor(it).second } else null
            val a = withContext(Dispatchers.IO) { engine.analyze(mine.copy(match = 1.0), market, chart) }
            body.addView(tv(a.verdict.label, 18f, colorFor(a.verdict), true))
            a.reasons.take(4).forEach { body.addView(tv("• $it", 13f)) }
            addHistory(mine, market, chart)
        }
        if (mine == null) market.maxByOrNull { it.match }?.let { addHistory(it, market, null) }
        if (best != null) {
            val diff = mine?.let { it.price - best.price }
            body.addView(tv("Lowest found: ${FakeSale.money(best.price)} at ${best.store}" +
                (if (diff != null && diff > 0.5) " (save ${FakeSale.money(diff)})" else ""), 15f, "#4ADE80", true).apply { setPadding(0, dp(8), 0, dp(2)) })
            if (Matching.tooBroad(market)) body.addView(tv("Matches vary a lot in price: they may be different models.", 12f, "#FBBF24"))
            market.sortedBy { it.price }.take(6).forEach { o ->
                body.addView(tv("${FakeSale.money(o.price)}  ${o.store}" + (if (o.confidence != Confidence.LIVE) " (${o.confidence.name.lowercase()})" else "") + "\n${o.title.take(70)}", 13f).apply {
                    setPadding(0, dp(6), 0, dp(6))
                    if (o.url.isNotBlank()) setOnClickListener { open(Intent(Intent.ACTION_VIEW, Uri.parse(o.url))) }
                })
            }
        } else body.addView(tv("No other store listing matched.", 13f, "#9AA3B2"))
        Log.i(TAG, "result matched=${market.size} best=${best?.store}|${best?.price}")
        body.addView(tv("Open in Price Scout ›", 14f, "#4ADE80", true).apply {
            setPadding(0, dp(10), 0, dp(4))
            setOnClickListener {
                val i = Intent(this@OverlayService, MainActivity::class.java).putExtra("query", q.text)
                q.shared?.let { s -> i.putExtra("shared_title", s.title).putExtra("shared_store", s.store).putExtra("shared_price", s.price).putExtra("shared_was", s.wasPrice ?: 0.0) }
                open(i)
            }
        })
    }

    /** 3-month chart: Amazon chart points (read by Gemini) + what this app has recorded. */
    private suspend fun addHistory(mine: Offer, market: List<Offer>, chart: com.scrat.pricescout.HistoryStats?) {
        val now = System.currentTimeMillis()
        val from = now - 90 * com.scrat.pricescout.History.DAY
        val own = withContext(Dispatchers.IO) {
            engine.db.history(mine.key).takeIf { it.size >= 2 }
                ?: market.filter { it.store == mine.store }.map { engine.db.history(it.key) }.maxByOrNull { it.size }.orEmpty()
        }
        val pts = com.scrat.pricescout.History.series(own, chart, 90, now)
        body.addView(tv("Price history · last 3 months", 14f, "#FFFFFF", true).apply { setPadding(0, dp(10), 0, dp(4)) })
        if (pts.size >= 2) {
            body.addView(PriceChartView(this, pts, from, now))
            com.scrat.pricescout.History.summary(pts, now)?.let { sm ->
                body.addView(tv("Now ${FakeSale.money(sm.current)} · usually ${FakeSale.money(sm.typical)} · low ${FakeSale.money(sm.low)} · high ${FakeSale.money(sm.high)}", 12f, "#9AA3B2"))
            }
            return
        }
        // Amazon without a Gemini key: show Keepa's own 3-month picture.
        val asin = market.firstOrNull { it.source == "amazon" }?.listingId
        if (mine.store.startsWith("Amazon") && asin != null) {
            val png = withContext(Dispatchers.IO) { com.scrat.pricescout.Net.bytes(com.scrat.pricescout.sources.Charts.keepa(asin, 90)) }
            val bmp = png?.takeIf { it.size > 2000 }?.let { com.scrat.pricescout.Images.decode(it, 900) }
            if (bmp != null) {
                body.addView(android.widget.ImageView(this).apply {
                    setImageBitmap(bmp); adjustViewBounds = true; setBackgroundColor(Color.WHITE)
                })
                return
            }
        }
        body.addView(tv("No history yet: this store doesn't publish it. It builds each time Price Scout sees the item (watch it to check twice a day).", 12f, "#9AA3B2"))
    }

    private fun open(i: Intent) { closePanel(); startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    private fun colorFor(v: Verdict) = when (v) {
        Verdict.GREAT -> "#4ADE80"; Verdict.REAL_SALE -> "#60A5FA"; Verdict.FAIR -> "#9AA3B2"; Verdict.SUSPICIOUS -> "#FBBF24"
        Verdict.FAKE -> "#F87171"; Verdict.CHEAPER_ELSEWHERE -> "#FB923C"; Verdict.UNKNOWN -> "#9AA3B2"
    }

    companion object {
        const val TAG = "PSOVERLAY"
        val TARGETS = setOf(
            "com.amazon.mShop.android.shopping", // Amazon
            "ca.walmart.ecommerceapp", // Walmart Canada
            "com.walmart.android",
            "com.coppi.bestbuy", // Best Buy Canada
            "com.bestbuy.android",
            "com.costco.app.android",
            "com.android.chrome", "com.chrome.beta",
            "com.sec.android.app.sbrowser", // Samsung Internet
            "org.mozilla.firefox", "com.microsoft.emmx", "com.brave.browser",
        )
        val IGNORE = setOf("com.android.systemui", "android")
    }
}
