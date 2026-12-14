package com.ascendin.pricepeek

import org.json.JSONObject
import java.net.URLEncoder

enum class Store(val label: String) {
    AMAZON("Amazon"), TEMU("Temu");

    fun searchUrl(q: String): String {
        val e = URLEncoder.encode(q, "UTF-8")
        return when (this) {
            AMAZON -> "https://www.amazon.ca/s?k=$e"
            TEMU -> "https://www.temu.com/search_result.html?search_key=$e&search_method=user"
        }
    }

    /** Amazon serves its normal desktop results page to this; the mobile one changes more often. */
    val userAgent: String
        get() = when (this) {
            AMAZON -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            TEMU -> "Mozilla/5.0 (Linux; Android 15; SM-S938W) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }

    companion object {
        const val AMAZON_APP = "com.amazon.mShop.android.shopping"
        const val TEMU_APP = "com.einnovation.temu"
        val BROWSERS = setOf(
            "com.android.chrome", "com.chrome.beta", "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
            "org.mozilla.firefox", "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.duckduckgo.mobile.android",
            "com.vivaldi.browser",
        )

        /** Which store is on screen, from the app or (in a browser) the address bar. */
        fun onScreen(pkg: String, url: String?): Store? = when {
            pkg == AMAZON_APP || pkg.startsWith("com.amazon.mShop") -> AMAZON
            pkg == TEMU_APP -> TEMU
            url != null && Regex("""(?i)(^|[/.])amazon\.[a-z.]+|a\.co/""").containsMatchIn(url) -> AMAZON
            url != null && url.contains("temu.com", true) -> TEMU
            else -> null
        }
    }
}

data class Offer(
    val store: Store,
    val title: String,
    val price: Double,
    val url: String,
    val image: String,
    val ad: Boolean,
    val match: Double = 0.0,
)

/** What a store search came back with. */
data class StoreResult(val store: Store, val offers: List<Offer>, val blocked: Boolean = false, val error: String = "", val login: Boolean = false)

object Parse {
    fun money(s: String?): Double? {
        if (s.isNullOrBlank()) return null
        val m = Regex("""(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""").find(s.replace(' ', ' ').replace(Regex("""\$\s+"""), Regex.escapeReplacement("$"))) ?: return null
        return m.value.replace(",", "").toDoubleOrNull()?.takeIf { it > 0 }
    }

    /** JSON from the page scripts in [Scripts]: {"items":[{t,p,u,i,ad}]} or {"blocked":true}. */
    fun results(store: Store, json: String?): StoreResult {
        if (json.isNullOrBlank()) return StoreResult(store, emptyList(), error = "no results loaded")
        return try {
            val o = JSONObject(json)
            if (o.optBoolean("blocked")) return StoreResult(store, emptyList(), blocked = true, login = o.optBoolean("login"))
            val arr = o.optJSONArray("items") ?: return StoreResult(store, emptyList(), error = "no results")
            val out = LinkedHashMap<String, Offer>()
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val title = it.optString("t").trim()
                val price = money(it.optString("p")) ?: continue
                val url = it.optString("u")
                if (title.isBlank() || url.isBlank()) continue
                if (!out.containsKey(url)) out[url] = Offer(store, title, price, url, it.optString("i"), it.optBoolean("ad"))
            }
            StoreResult(store, out.values.toList())
        } catch (e: Exception) {
            StoreResult(store, emptyList(), error = "page changed (${e.javaClass.simpleName})")
        }
    }

    fun rank(query: String, offers: List<Offer>, byMatch: Boolean): List<Offer> {
        val scored = offers.map { it.copy(match = Matching.score(query, it.title)) }
        return if (byMatch) scored.sortedWith(compareByDescending<Offer> { it.match }.thenBy { it.price })
        else scored.sortedWith(compareBy<Offer> { it.price }.thenByDescending { it.match })
    }
}
