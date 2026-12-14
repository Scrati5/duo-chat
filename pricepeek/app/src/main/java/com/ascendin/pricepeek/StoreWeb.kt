package com.ascendin.pricepeek

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import kotlin.coroutines.resume

/** Page scripts. Each returns "" until results are there, then JSON for [Parse.results]. */
object Scripts {
    const val AMAZON = """(function(){
 if(document.querySelector('form[action*="validateCaptcha"]')||/captcha/i.test(location.href)) return JSON.stringify({blocked:true});
 if(/something went wrong|sorry!? something|page not found/i.test(document.title)) return JSON.stringify({blocked:true});
 var els=document.querySelectorAll('div[data-component-type="s-search-result"][data-asin]');
 if(!els.length){ return document.querySelector('.s-no-outline, .s-no-results, [data-component-type="s-no-results"]')?JSON.stringify({items:[]}):''; }
 var out=[];
 els.forEach(function(el){
  var asin=el.getAttribute('data-asin'); if(!asin) return;
  var h=el.querySelector('h2'); var lab=h?(h.getAttribute('aria-label')||''):'';
  var t=(lab||(h?h.innerText:'')||'').replace(/^Sponsored Ad\s*[-–]\s*/i,'').trim();
  var p=el.querySelector('.a-price:not(.a-text-price) .a-offscreen')||el.querySelector('.a-price .a-offscreen');
  var img=el.querySelector('img.s-image');
  var ad=/^Sponsored/i.test(lab)||!!el.querySelector('.puis-sponsored-label-text,.s-sponsored-label-text,.puis-label-popover-default');
  out.push({t:t,p:p?p.textContent:'',u:'https://www.amazon.ca/dp/'+asin,i:img?img.src:'',ad:ad});
 });
 return JSON.stringify({items:out});
})()"""

    /** Temu's class names are scrambled, so this goes by product links (…-g-123456.html) and the price text near them. */
    const val TEMU = """(function(){
 if(/login/i.test(location.pathname)) return JSON.stringify({blocked:true,login:true});
 if(/verification|captcha|bgn_verif/i.test(location.pathname)) return JSON.stringify({blocked:true});
 if(document.querySelector('[class*="captcha"],[id*="captcha"],iframe[src*="captcha"]')) return JSON.stringify({blocked:true});
 var P=/(?:CA\$|C\$|\$)\s?\d[\d,]*(?:\.\d{1,2})?/;
 function txt(e){return (e.innerText||'').replace(/\$\s+/g,'$').replace(/(\d)\s*\n\s*(\.\d)/g,'$1$2');}
 function gid(h){var m=(h||'').match(/-g-(\d{6,})\.html/);return m?m[1]:null;}
 var out=[],seen={};
 document.querySelectorAll('a[href*="-g-"]').forEach(function(a){
  var id=gid(a.href); if(!id||seen[id]) return;
  var card=a,k=0;
  while(card&&k<7&&!P.test(txt(card))){card=card.parentElement;k++;}
  if(!card) return;
  var ids={};card.querySelectorAll('a[href*="-g-"]').forEach(function(x){var g=gid(x.href);if(g)ids[g]=1;});
  if(Object.keys(ids).length>1&&!P.test(txt(a))) return; // climbed into a row of several products
  var src=P.test(txt(a))?a:card;
  var img=src.querySelector('img')||card.querySelector('img');
  var title=(img&&img.alt)||a.getAttribute('aria-label')||a.title||'';
  if(!title||title.length<8){title=txt(src).split('\n').filter(function(s){return s.length>12&&!P.test(s)})[0]||'';}
  var pm=txt(src).match(P);
  if(!title||!pm) return;
  seen[id]=1;
  out.push({t:title.trim(),p:pm[0],u:a.href.split('?')[0],i:img?(img.currentSrc||img.src||img.getAttribute('data-src')||''):'',ad:false});
 });
 if(out.length<4&&!window.__ppScrolled){window.__ppScrolled=1;window.scrollBy(0,900);return '';}
 return out.length?JSON.stringify({items:out}):'';
})()"""
}

/**
 * One real Chromium WebView per store. It stays attached (invisible) in the panel so Temu's
 * page actually runs, and "Show page" just makes it visible so you can pass a robot check or log in.
 * Cookies are shared with every WebView in the app, so a check passed once sticks.
 */
@SuppressLint("SetJavaScriptEnabled")
class StoreWeb(ctx: Context, val store: Store) {
    val web: WebView = WebView(ctx).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.userAgentString = store.userAgent
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            // Stay in the WebView; app links (temu://, intent://) would yank you out of the app you were in.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                !request.url.scheme.orEmpty().startsWith("http")
        }
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
    var lastUrl: String = ""

    suspend fun search(query: String, timeoutMs: Long = 25_000): StoreResult {
        lastUrl = store.searchUrl(query)
        web.evaluateJavascript("window.__ppScrolled=0", null)
        web.loadUrl(lastUrl)
        val js = if (store == Store.AMAZON) Scripts.AMAZON else Scripts.TEMU
        val end = SystemClock.uptimeMillis() + timeoutMs
        delay(1500)
        while (SystemClock.uptimeMillis() < end) {
            val v = eval(js)
            if (!v.isNullOrBlank()) {
                val r = Parse.results(store, v)
                Log.i("PPSEARCH", "${store.label} '$query' -> ${r.offers.size} offers blocked=${r.blocked} ${r.error}")
                return r
            }
            delay(1000)
        }
        Log.i("PPSEARCH", "${store.label} '$query' timed out at ${web.url}")
        return StoreResult(store, emptyList(), error = "timed out")
    }

    private suspend fun eval(js: String): String? = suspendCancellableCoroutine { c ->
        web.evaluateJavascript(js) { raw -> if (c.isActive) c.resume(decode(raw)) }
    }

    fun destroy() = try { (web.parent as? ViewGroup)?.removeView(web); web.stopLoading(); web.destroy() } catch (_: Exception) {}

    private fun decode(raw: String?): String? = try {
        if (raw == null || raw == "null") null else JSONArray("[$raw]").optString(0, null)
    } catch (_: Exception) { null }
}
