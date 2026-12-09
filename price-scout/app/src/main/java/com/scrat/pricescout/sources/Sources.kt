package com.scrat.pricescout.sources

import android.content.Context
import com.scrat.pricescout.Gemini
import com.scrat.pricescout.HistoryStats
import com.scrat.pricescout.Net
import com.scrat.pricescout.Offer
import com.scrat.pricescout.Prefs
import com.scrat.pricescout.Query
import com.scrat.pricescout.WebFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

interface Source {
    val id: String
    val label: String
    val blurb: String
    suspend fun search(ctx: Context, q: Query): List<Offer>
}

/** Thrown with a short human message the UI shows next to the store name. */
class SourceError(msg: String) : Exception(msg)

private const val JS_JSON_BODY =
    "(function(){var t=document.body?document.body.innerText.trim():'';return (t[0]=='{'||t[0]=='[')?t:''})()"

/** Logs a slice of a page that parsed to nothing, so a changed layout can be fixed from the logs. */
fun diag(src: String, body: String) {
    val i = listOf("priceInfo", "s-search-result", "a-price", "price").map { body.indexOf(it) }.firstOrNull { it >= 0 } ?: 0
    android.util.Log.i("PSDIAG", "$src len=${body.length} title=${pageTitle(body)} at=$i: " + body.substring(maxOf(0, i - 600), minOf(body.length, i + 1400)).replace("\n", " "))
}

fun pageTitle(html: String) = Regex("<title[^>]*>([^<]{0,80})").find(html)?.groupValues?.get(1)?.trim() ?: "?"

/** Plain HTTP first (fast); if the store's bot wall answers, retry once in a real WebView. */
private suspend fun smartGet(ctx: Context, url: String, json: Boolean, readyJs: String, headers: Map<String, String> = emptyMap(), accept: (String) -> Boolean = { true }): String {
    val r = try { withContext(Dispatchers.IO) { Net.get(url, headers, json) } } catch (e: Exception) { null }
    if (r != null && r.code in 200..299 && !Net.looksBlocked(r.code, r.body) && accept(r.body)) return r.body
    val w = WebFetcher.fetch(ctx, url, readyJs) ?: throw SourceError(if (r != null) "blocked (HTTP ${r.code})" else "no connection")
    if (Net.looksBlocked(200, w)) throw SourceError("store's bot check blocked it, retry later")
    return w
}

object BestBuySource : Source {
    override val id = "bestbuy"
    override val label = "Best Buy"
    override val blurb = "Live prices with regular vs. sale price"
    override suspend fun search(ctx: Context, q: Query): List<Offer> {
        val term = q.text.ifBlank { q.upc }
        val url = "https://www.bestbuy.ca/api/v2/json/search?query=${Net.enc(term)}&lang=en-CA&page=1&pageSize=24&sortBy=relevance&sortDir=desc"
        val body = smartGet(ctx, url, true, JS_JSON_BODY, mapOf("Referer" to "https://www.bestbuy.ca/en-ca/search?search=${Net.enc(term)}"))
        return Parsers.bestBuy(body)
    }
}

object AmazonSource : Source {
    override val id = "amazon"
    override val label = "Amazon.ca"
    override val blurb = "Search results; price history via Keepa/camel charts"
    override suspend fun search(ctx: Context, q: Query): List<Offer> {
        val url = "https://www.amazon.ca/s?k=${Net.enc(q.text.ifBlank { q.upc })}"
        val html = smartGet(ctx, url, false, headers = mapOf("User-Agent" to Net.DESKTOP_UA), readyJs =
            "(function(){return document.querySelector('div[data-component-type=\"s-search-result\"]')?document.documentElement.outerHTML:''})()",
            accept = { it.contains("s-search-result") })
        val out = Parsers.amazonSearch(html)
        if (out.isEmpty()) diag("amazon", html)
        if (out.isEmpty() && html.contains("s-search-result").not()) throw SourceError("unexpected page: " + pageTitle(html).take(40))
        return out
    }
}

object WalmartSource : Source {
    override val id = "walmart"
    override val label = "Walmart.ca"
    override val blurb = "Loaded in a hidden browser (bot protection)"
    private const val NEXT = "(function(){var e=document.getElementById('__NEXT_DATA__');return (e&&e.textContent.indexOf('priceInfo')>0)?e.textContent:''})()"
    override suspend fun search(ctx: Context, q: Query): List<Offer> {
        val url = "https://www.walmart.ca/en/search?q=${Net.enc(q.text.ifBlank { q.upc })}"
        // Walmart blocks plain HTTP clients almost always, so go straight to the WebView.
        val data = WebFetcher.fetch(ctx, url, NEXT, timeoutMs = 35_000) ?: throw SourceError("timed out")
        if (!data.trimStart().startsWith("{")) {
            throw SourceError(if (Net.looksBlocked(200, data)) "bot check: open walmart.ca in a browser once, then retry" else "page changed, no product data")
        }
        val out = Parsers.walmart(data)
        if (out.isEmpty()) diag("walmart", data)
        return out
    }
}

class FlippSource(private val prefs: Prefs) : Source {
    override val id = "flipp"
    override val label = "Flyers (Flipp)"
    override val blurb = "This week's flyers: Canadian Tire, Costco, Walmart, Staples, London Drugs, grocers…"
    override suspend fun search(ctx: Context, q: Query): List<Offer> {
        val pc = prefs.postalCode.replace(" ", "")
        val url = "https://backflipp.wishabi.com/flipp/items/search?locale=en-ca&postal_code=${Net.enc(pc)}&q=${Net.enc(q.text)}"
        val body = withContext(Dispatchers.IO) { Net.get(url, json = true) }
        if (body.code !in 200..299) throw SourceError("HTTP ${body.code}")
        return Parsers.flipp(body.body)
    }
}

/** Gemini with Google Search: reaches every store we can't query directly (Costco, Canadian Tire, Home Depot, Staples…). */
class AiSearchSource(private val prefs: Prefs) : Source {
    override val id = "gemini"
    override val label = "AI web search (Gemini)"
    override val blurb = "Google-grounded sweep of other Canadian stores; uses your Gemini key"
    override suspend fun search(ctx: Context, q: Query): List<Offer> {
        val g = Gemini(prefs)
        if (!g.enabled) throw SourceError("add a Gemini key in Settings")
        if (System.currentTimeMillis() < prefs.groundingBlockedUntil) throw SourceError("search quota used up, retry later")
        val prompt = """
            Find the current price of this exact product at Canadian retailers, in Canadian dollars: "${q.text}"${if (q.upc.isNotBlank()) " (UPC ${q.upc})" else ""}.
            Search Canadian stores such as Costco.ca, Canadian Tire, Home Depot Canada, Staples.ca, The Source, London Drugs, Visions,
            Memory Express, Canada Computers, Rona, Lowe's/Rona, Real Canadian Superstore, Shoppers, Indigo, Sport Chek, Lee Valley,
            as well as Amazon.ca, Walmart.ca and Best Buy Canada.
            Only include offers you actually found on a retailer page or listing for the SAME model (not accessories, not used).
            If a store shows a regular/was price as well as a sale price, give both.
            Reply with ONLY a JSON array, no prose: [{"store": "...", "product": "listing title", "price_cad": 0.0,
            "regular_price_cad": null, "url": "https://...", "in_stock": true, "note": "e.g. online only, member price, ends Dec 14"}]
        """.trimIndent()
        val (text, sources) = try {
            withContext(Dispatchers.IO) { g.generate(JSONArray().put(g.textPart(prompt)), json = true, search = true, kind = "search") }
        } catch (e: Gemini.Fail) {
            if (e.code == 429) prefs.groundingBlockedUntil = System.currentTimeMillis() + 60 * 60_000L
            throw SourceError(e.message ?: "Gemini error")
        }
        val hosts = sources.map { it.first.lowercase().removePrefix("www.") }.toSet()
        return Parsers.aiOffers(Gemini.extractJson(text), hosts)
    }
}

/** Turns a barcode into a searchable product name. */
object UpcLookup {
    suspend fun lookup(ctx: Context, prefs: Prefs, upc: String): String? = withContext(Dispatchers.IO) {
        // 1. UPCitemdb free trial endpoint (about 100 lookups/day per IP)
        try {
            val r = Net.get("https://api.upcitemdb.com/prod/trial/lookup?upc=$upc", json = true)
            if (r.code == 200) {
                val t = org.json.JSONObject(r.body).optJSONArray("items")?.optJSONObject(0)?.optString("title").orEmpty()
                if (t.isNotBlank()) return@withContext cleanTitle(t)
            }
        } catch (_: Exception) {}
        // 2. Open Food Facts / Open Products Facts (groceries, household)
        for (host in listOf("world.openfoodfacts.org", "world.openproductsfacts.org")) try {
            val r = Net.get("https://$host/api/v2/product/$upc.json?fields=product_name,brands,quantity", json = true)
            if (r.code == 200) {
                val p = org.json.JSONObject(r.body).optJSONObject("product")
                val n = p?.optString("product_name").orEmpty()
                if (n.isNotBlank()) return@withContext listOf(p?.optString("brands")?.substringBefore(','), n, p?.optString("quantity"))
                    .filter { !it.isNullOrBlank() }.joinToString(" ")
            }
        } catch (_: Exception) {}
        // 3. Best Buy search understands UPCs for electronics
        try {
            val bb = BestBuySource.search(ctx, Query(upc, upc = upc))
            if (bb.size in 1..3) return@withContext cleanTitle(bb.first().title)
        } catch (_: Exception) {}
        // 4. Ask Gemini with search
        val g = Gemini(prefs)
        if (g.enabled) try {
            val (t, _) = g.generate(JSONArray().put(g.textPart(
                "What retail product has the barcode UPC/EAN $upc? Search the web. Reply with ONLY JSON: {\"name\": \"brand + product + model\", \"found\": true}")),
                json = true, search = true, kind = "search")
            val o = Gemini.extractJson(t) as? org.json.JSONObject
            if (o != null && o.optBoolean("found", false)) return@withContext o.optString("name").ifBlank { null }
        } catch (_: Exception) {}
        null
    }

    fun cleanTitle(t: String) = t.replace(Regex("\\s+"), " ").take(90).trim()
}

/** A link the user shared from a store app or browser. */
object LinkResolver {
    fun urlIn(text: String): String? = Regex("""https?://\S+""").find(text)?.value?.trimEnd('.', ',', ')', '"')

    suspend fun resolve(ctx: Context, shared: String): Query? {
        val url = urlIn(shared) ?: return shared.trim().takeIf { it.isNotBlank() }?.let { Query(it.take(120)) }
        val first = try { withContext(Dispatchers.IO) { Net.get(url) } } catch (_: Exception) { null }
        val finalUrl = first?.finalUrl ?: url
        val asin = Parsers.asinFrom(finalUrl) ?: Parsers.asinFrom(url)
        var html = first?.body?.takeIf { first.code in 200..299 && !Net.looksBlocked(first.code, it) }
        if (html == null) html = WebFetcher.fetch(ctx, finalUrl, WebFetcher.JS_HTML)
        if (asin != null) {
            val p = html?.let { Parsers.amazonProduct(it, asin) }
            if (p != null) return Query(shortName(p.title), asin = asin, shared = p)
        }
        val page = html?.let { Parsers.productPage(it, finalUrl) }?.takeIf { !isErrorTitle(it.name) }
        if (page != null && page.name.isNotBlank()) {
            val name = shortName(listOf(page.brand.takeIf { b -> b.isNotBlank() && !page.name.contains(b, true) }, page.name).filterNotNull().joinToString(" "))
            val offer = page.price?.let { Offer(storeName(page.store), page.name, it, page.was, finalUrl, page.image, "link", finalUrl) }
            return Query(name, upc = page.gtin, asin = asin.orEmpty(), shared = offer)
        }
        // Fall back to a readable chunk of the shared text (store apps often send "Product name https://…")
        val words = shared.replace(url, "").trim()
        if (words.isBlank()) return null
        return if (words.length > 3) Query(shortName(words)) else null
    }

    fun isErrorTitle(t: String) = Regex("""(?i)(page not found|not found|404|access denied|something went wrong|robot|captcha|are you a human|oops|error)""").containsMatchIn(t)

    /** Store titles are long ("Apple AirPods Pro 2 Wireless Earbuds, Active Noise Cancellation, …"): keep the identifying part. */
    fun shortName(t: String): String {
        // Keep "(2nd generation)", "(256GB)"; drop "(Black)"-style parentheticals and marketing tails.
        val noFluff = t.replace(Regex("""\(([^)]*)\)""")) { m -> if (m.groupValues[1].any { it.isDigit() }) m.value else "" }
        val cut = noFluff.split(Regex("""\s[|–—]\s|,\s|\s-\s""")).first().trim()
        return (if (cut.length >= 12) cut else noFluff).replace(Regex("\\s+"), " ").take(90).trim()
    }

    fun storeName(host: String): String = when {
        host.contains("amazon") -> "Amazon.ca"
        host.contains("walmart") -> "Walmart"
        host.contains("bestbuy") -> "Best Buy"
        host.contains("canadiantire") -> "Canadian Tire"
        host.contains("costco") -> "Costco"
        host.contains("homedepot") -> "Home Depot"
        host.contains("staples") -> "Staples"
        else -> host.substringBeforeLast('.').replaceFirstChar { it.uppercase() }
    }
}

/** Amazon price history charts. Keepa and camelcamelcamel both serve a free PNG per ASIN. */
object Charts {
    fun keepa(asin: String, days: Int = 365) = "https://graph.keepa.com/pricehistory.png?asin=$asin&domain=ca&amazon=1&new=1&used=0&range=$days&salesrank=0&width=900&height=420"
    fun camel(asin: String) = "https://charts.camelcamelcamel.com/ca/$asin/amazon-new.png?force=1&zero=0&w=900&h=460&desired=false&legend=1&ilt=1&tp=1y&fo=0&lang=en"

    /** Gemini reads the chart image into numbers the fake-sale check can use. */
    suspend fun read(prefs: Prefs, png: ByteArray): HistoryStats? = withContext(Dispatchers.IO) {
        val g = Gemini(prefs)
        if (!g.enabled) return@withContext null
        val today = java.time.LocalDate.now()
        val prompt = """
            This is a price-history chart for one product on Amazon.ca (prices in CAD). Today is $today.
            Read the Amazon / New price line carefully (ignore third-party used lines if shown separately).
            Reply with ONLY JSON:
            {"no_data": false, "lowest": 0.0, "highest": 0.0, "current": 0.0, "typical_90d": 0.0, "typical_180d": 0.0,
             "points": [{"date": "YYYY-MM-DD", "price": 0.0}]}
            "points" = the price at roughly every 2 weeks across the chart, plus every visible jump, oldest first.
            typical = the price it sat at most of the time in that window. If the chart is empty, reply {"no_data": true}.
        """.trimIndent()
        try {
            val (t, _) = g.generate(JSONArray().put(g.imagePart(png, "image/png")).put(g.textPart(prompt)), json = true, kind = "chart")
            Parsers.chartStats(Gemini.extractJson(t))
        } catch (_: Exception) { null }
    }
}

/** Stores we can't query for free: one tap opens their own search. */
object StoreLinks {
    val all = listOf(
        "Costco" to "https://www.costco.ca/CatalogSearch?keyword=",
        "Canadian Tire" to "https://www.canadiantire.ca/en/search-results.html?q=",
        "Home Depot" to "https://www.homedepot.ca/search?q=",
        "Staples" to "https://www.staples.ca/search?query=",
        "London Drugs" to "https://www.londondrugs.com/search/?q=",
        "Memory Express" to "https://www.memoryexpress.com/Search/Products?Search=",
        "Canada Computers" to "https://www.canadacomputers.com/search/results_details.php?keywords=",
        "Visions" to "https://www.visions.ca/catalogsearch/result?q=",
        "Google Shopping" to "https://www.google.ca/search?tbm=shop&gl=ca&hl=en&q=",
        "RedFlagDeals" to "https://forums.redflagdeals.com/search/?keywords=",
    )
}
