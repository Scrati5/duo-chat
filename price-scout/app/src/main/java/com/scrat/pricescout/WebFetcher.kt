package com.scrat.pricescout

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import kotlin.coroutines.resume

/**
 * Loads a page in an invisible, real Chromium WebView and runs a script once it has settled.
 * Sites with JavaScript bot checks (Walmart's PerimeterX, Amazon's captcha) usually let a real
 * browser engine on a home/mobile IP through where a plain HTTP client gets blocked.
 */
object WebFetcher {
    private val main = Handler(Looper.getMainLooper())
    private val gate = Semaphore(2)

    /** Returns the page's full HTML. */
    const val JS_HTML = "(function(){return document.documentElement.outerHTML})()"

    /**
     * [readyJs] must return a non-empty string once the data is there (polled every 1.2 s after load).
     */
    suspend fun fetch(ctx: Context, url: String, readyJs: String = JS_HTML, timeoutMs: Long = 30_000): String? =
        gate.withPermit {
            withTimeoutOrNull(timeoutMs) {
                withContext(Dispatchers.Main) { load(ctx.applicationContext, url, readyJs) }
            }
        }


    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun load(ctx: Context, url: String, readyJs: String): String? = suspendCancellableCoroutine { cont ->
        val wv = WebView(ctx)
        var done = false
        fun finish(v: String?) {
            if (done) return
            done = true
            main.removeCallbacksAndMessages(wv)
            try { wv.stopLoading(); wv.destroy() } catch (_: Exception) {}
            if (cont.isActive) cont.resume(v)
        }
        cont.invokeOnCancellation { main.post { finish(null) } }
        with(wv.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = false
            blockNetworkImage = true
            userAgentString = Net.UA
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.layout(0, 0, 1080, 2200)
        var tries = 0
        var loaded = false
        fun poll() {
            if (done) return
            wv.evaluateJavascript(readyJs) { raw ->
                val s = decode(raw)
                if (!s.isNullOrBlank() && s != "null") finish(s)
                else if (++tries < 18) main.postAtTime({ poll() }, wv, android.os.SystemClock.uptimeMillis() + 1200)
                else wv.evaluateJavascript(JS_HTML) { finish(decode(it)) }
            }
        }
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !request.url.scheme.orEmpty().startsWith("http")
            override fun onPageFinished(view: WebView, u: String) {
                if (loaded) return
                loaded = true
                main.postAtTime({ poll() }, wv, android.os.SystemClock.uptimeMillis() + 1500)
            }
        }
        wv.loadUrl(url)
    }

    private fun decode(raw: String?): String? = try {
        if (raw == null || raw == "null") null else JSONArray("[$raw]").optString(0, null)
    } catch (_: Exception) { raw }
}
