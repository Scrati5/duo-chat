package com.ascendin.pricepeek

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.TextView
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlin.math.abs

/**
 * The floating $ bubble. Shows in Amazon, Temu and browsers (or every app, if turned on).
 * Tap it: read the product title on screen, open the panel, search the other store.
 */
class PeekService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private var bubble: TextView? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var panel: Panel? = null
    private var fg = ""
    private var autotestDone = false

    /** Last strong title seen per app (and page, in browsers), so a tap after scrolling still knows the product. */
    private data class Seen(val pick: TitlePicker.Pick, val url: String?, val at: Long, val asin: String?)
    private val seen = HashMap<String, Seen>()
    private val lastUrl = HashMap<String, Pair<String, Long>>()

    private val prefs get() = getSharedPreferences("pp", Context.MODE_PRIVATE)

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        running = true
        panel = Panel(this, wm, scope) { updateBubble() }
        Log.i("PPOVERLAY", "service connected")
    }

    override fun onDestroy() {
        running = false
        panel?.close()
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        scope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) {
            // Our own settings screen (not the bubble/panel overlays): hide the bubble there.
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.className?.toString()?.startsWith("com.ascendin.pricepeek.") == true) {
                fg = pkg; updateBubble()
            }
            return
        }
        if (pkg in IGNORE || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg != fg) { fg = pkg; updateBubble() }
                scheduleScan()
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED ->
                if (pkg == fg && isShopping(pkg)) scheduleScan()
        }
    }

    private fun isShopping(pkg: String) = pkg == Store.AMAZON_APP || pkg.startsWith("com.amazon.mShop") || pkg == Store.TEMU_APP || pkg in Store.BROWSERS

    // ------------------------------------------------------------------ background scans (remember the title)

    private val scanRunnable = Runnable { scan(remember = true) }
    private var lastScan = 0L

    private fun scheduleScan() {
        if (panel?.isOpen == true) return
        main.removeCallbacks(scanRunnable)
        val wait = if (SystemClock.uptimeMillis() - lastScan > 2500) 600L else 1500L
        main.postDelayed(scanRunnable, wait)
    }

    /** Reads the screen. Returns what to show in the panel. */
    private fun scan(remember: Boolean): ScreenRead? {
        lastScan = SystemClock.uptimeMillis()
        val root = appRoot() ?: return null
        val pkg = root.packageName?.toString() ?: return null
        val nodes = ArrayList<TitlePicker.Node>(512)
        val webNodes = ArrayList<TitlePicker.Node>(512) // inside a web page (not the browser's own toolbar/popups)
        var url: String? = null
        val r = Rect()
        fun walk(n: AccessibilityNodeInfo?, depth: Int, inWebIn: Boolean) {
            if (n == null || depth > 70 || nodes.size > 4000) return
            val inWeb = inWebIn || n.className?.toString() == "android.webkit.WebView"
            val id = n.viewIdResourceName.orEmpty()
            var t = (n.text ?: n.contentDescription)?.toString().orEmpty()
            // Web pages put the id on the heading and the words on its children.
            if (t.isBlank() && id.substringAfterLast(":id/").substringAfterLast('/').lowercase() in TitlePicker.TITLE_IDS) t = textUnder(n)
            if (t.isNotBlank()) {
                if (url == null && URL_IDS.any { id.endsWith(it) }) url = t
                else {
                    n.getBoundsInScreen(r)
                    val node = TitlePicker.Node(t, id, r.top, r.left, r.height())
                    nodes += node
                    if (inWeb) webNodes += node
                }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1, inWeb)
        }
        walk(root, 0, false)
        // In a browser, only the page counts: Chrome's "connection not secure" popup is not a product name.
        if (pkg in Store.BROWSERS && webNodes.isNotEmpty()) { nodes.clear(); nodes.addAll(webNodes) }
        // Browsers hide the address bar when you scroll: use the last one seen in this browser.
        if (url != null) lastUrl[pkg] = url to SystemClock.uptimeMillis()
        else lastUrl[pkg]?.takeIf { SystemClock.uptimeMillis() - it.second < 15 * 60_000 }?.let { url = it.first }
        val store = Store.onScreen(pkg, url)
        val pick = TitlePicker.pick(nodes, resources.displayMetrics.heightPixels)
        val key = pkg
        val pageUrl = url?.substringBefore('?')?.substringBefore('#')
        // Amazon listing id: in the address (/dp/B0…) or the "ASIN: B0…" line of Product details.
        val asin = if (store != Store.AMAZON) null else History.asin(url) ?: nodes.firstNotNullOfOrNull { n ->
            Regex("""\bASIN\b[\s:：\u200e\u200f]*([A-Z0-9]{10})\b""").find(n.text)?.groupValues?.get(1) ?: History.asin(n.text)
        }
        var result = ScreenRead(store, pick, url = url, asin = asin)
        if (pick != null && pick.strong) {
            if (remember) seen[key] = Seen(pick, pageUrl, SystemClock.uptimeMillis(), asin ?: seen[key]?.takeIf { it.pick.title == pick.title }?.asin)
            if (asin == null) seen[key]?.takeIf { it.pick.title == pick.title }?.asin?.let { result = result.copy(asin = it) }
        } else {
            val s = seen[key]
            val fresh = s != null && SystemClock.uptimeMillis() - s.at < 15 * 60_000 && (pageUrl == null || s.url == null || s.url == pageUrl)
            if (fresh) result = ScreenRead(store, s!!.pick, fromEarlier = true, url = url, asin = asin ?: s.asin)
        }
        if (prefs.getBoolean("autotest", false) && remember && !autotestDone && pkg in Store.BROWSERS && result.pick != null) {
            autotestDone = true
            Log.i("PPOVERLAY", "read query=${result.pick?.title} strong=${result.pick?.strong} why=${result.pick?.why} store=$store url=$url nodes=${nodes.size}")
            main.postDelayed({ openPanel(result) }, 500)
        }
        return result
    }

    private fun textUnder(n: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun go(c: AccessibilityNodeInfo?, depth: Int) {
            if (c == null || depth > 6 || sb.length > 500) return
            c.text?.let { sb.append(it).append(' ') }
            for (i in 0 until c.childCount) go(c.getChild(i), depth + 1)
        }
        go(n, 0)
        return sb.toString().trim()
    }

    private fun appRoot(): AccessibilityNodeInfo? {
        val apps = try { windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } } catch (_: Exception) { emptyList() }
        val ordered = apps.sortedByDescending { (if (it.isActive) 2 else 0) + (if (it.isFocused) 1 else 0) }
        for (w in ordered) {
            val rr = w.root ?: continue
            if (rr.packageName?.toString() != packageName) return rr
        }
        return rootInActiveWindow?.takeIf { it.packageName?.toString() != packageName }
    }

    // ------------------------------------------------------------------ bubble

    private fun updateBubble() {
        val show = panel?.isOpen != true && (isShopping(fg) || (prefs.getBoolean("all_apps", false) && fg !in LAUNCHERS))
        if (show) ensureBubble()?.visibility = View.VISIBLE else bubble?.visibility = View.GONE
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun ensureBubble(): TextView? {
        bubble?.let { return it }
        val dp = resources.displayMetrics.density
        val size = (58 * dp).toInt()
        val v = TextView(this).apply {
            text = "$"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.ORANGE) }
            elevation = 8 * dp
            contentDescription = "PricePeek"
        }
        val sw = resources.displayMetrics.widthPixels
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("bx", sw - size - (6 * dp).toInt())
            y = prefs.getInt("by", (resources.displayMetrics.heightPixels * 0.22).toInt())
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX; val dy = ev.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) { lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt(); wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onBubbleTap()
                    else {
                        lp.x = if (lp.x + size / 2 < sw / 2) (6 * dp).toInt() else sw - size - (6 * dp).toInt()
                        wm.updateViewLayout(v, lp)
                        prefs.edit().putInt("bx", lp.x).putInt("by", lp.y).apply()
                    }
                }
            }
            true
        }
        try { wm.addView(v, lp) } catch (e: Exception) { Log.w("PPOVERLAY", "bubble: $e"); return null }
        bubble = v; bubbleLp = lp
        return v
    }

    private fun onBubbleTap() {
        main.removeCallbacks(scanRunnable)
        val r = scan(remember = true) ?: ScreenRead(null, null)
        Log.i("PPOVERLAY", "tap: store=${r.store} title=${r.pick?.title} strong=${r.pick?.strong} why=${r.pick?.why} earlier=${r.fromEarlier} asin=${r.asin}")
        openPanel(r)
    }

    private fun openPanel(r: ScreenRead) {
        bubble?.visibility = View.GONE
        panel?.open(r)
    }

    companion object {
        @Volatile var running = false
        private val IGNORE = setOf("com.android.systemui", "android", "com.samsung.android.honeyboard", "com.touchtype.swiftkey", "com.sec.android.app.launcher.edge")
        private val LAUNCHERS = setOf("com.sec.android.app.launcher", "com.google.android.apps.nexuslauncher", "com.android.launcher3")
        private val URL_IDS = listOf("url_bar", "location_bar_edit_text", "mozac_browser_toolbar_url_view", "url_field", "address_bar_edit_text")
    }
}
