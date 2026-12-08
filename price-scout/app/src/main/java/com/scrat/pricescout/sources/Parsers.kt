package com.scrat.pricescout.sources

import com.scrat.pricescout.Confidence
import com.scrat.pricescout.Offer
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

/**
 * Pure parsers (no Android) so they can be unit tested. Every parser is defensive: these are
 * undocumented endpoints and page layouts, so any field can move, and a miss returns fewer offers
 * instead of crashing.
 */
object Parsers {

    fun money(s: String?): Double? {
        if (s.isNullOrBlank()) return null
        val m = Regex("""(\d{1,3}(?:[ ,]\d{3})*(?:[.,]\d{2})|\d+(?:[.,]\d{1,2})?)""").find(s.replace(" ", " ")) ?: return null
        var t = m.value.replace(" ", "")
        // "1,299.99" vs French "1 299,99"
        t = if (Regex(""",\d{2}$""").containsMatchIn(t) && !t.contains('.')) t.replace(",", ".") else t.replace(",", "")
        return t.toDoubleOrNull()
    }

    private fun JSONObject.num(vararg keys: String): Double? {
        for (k in keys) {
            if (!has(k) || isNull(k)) continue
            when (val v = opt(k)) {
                is Number -> return v.toDouble().takeIf { it > 0 }
                is String -> money(v)?.let { return it }
                is JSONObject -> v.num("price", "amount", "value")?.let { return it }
            }
        }
        return null
    }

    private fun JSONObject.str(vararg keys: String): String {
        for (k in keys) optString(k, "").takeIf { it.isNotBlank() && it != "null" }?.let { return it }
        return ""
    }

    // ---------------------------------------------------------------- Best Buy Canada
    fun bestBuy(json: String): List<Offer> {
        val arr = JSONObject(json).optJSONArray("products") ?: return emptyList()
        val out = mutableListOf<Offer>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val sale = p.num("salePrice")
            val reg = p.num("regularPrice")
            val price = sale ?: reg ?: continue
            val url = p.str("productUrl").let { if (it.startsWith("/")) "https://www.bestbuy.ca$it" else it }
            val end = p.str("saleEndDate").take(10)
            val marketplace = p.optBoolean("isMarketplace", false)
            out += Offer(
                store = if (marketplace) "Best Buy (Marketplace)" else "Best Buy",
                title = p.str("name"),
                price = price,
                wasPrice = reg?.takeIf { it > price + 0.005 },
                url = url,
                imageUrl = p.str("highResImage", "thumbnailImage"),
                source = "bestbuy",
                listingId = p.str("sku"),
                note = if (end.isNotBlank() && reg != null && reg > price) "Sale ends $end" else "",
            )
        }
        return out
    }

    // ---------------------------------------------------------------- Flipp (flyers from most Canadian chains)
    fun flipp(json: String): List<Offer> {
        val root = JSONObject(json)
        val out = mutableListOf<Offer>()
        root.optJSONArray("items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val price = it.num("current_price", "price") ?: continue
                val post = it.str("post_price_text")
                val pre = it.str("pre_price_text")
                // "2/$5", "/lb", "each when you buy 2" can't be compared with a unit price
                if (post.contains("lb", true) || post.contains("kg", true) || pre.contains("/")) continue
                val to = it.str("valid_to").take(10)
                val id = it.str("flyer_item_id", "id")
                out += Offer(
                    store = it.str("merchant_name", "merchant").ifBlank { "Flyer" },
                    title = it.str("name"),
                    price = price,
                    wasPrice = it.num("original_price")?.takeIf { o -> o > price },
                    url = if (id.isNotBlank()) "https://flipp.com/en-ca/item/$id" else "",
                    imageUrl = it.str("clean_image_url", "image_url"),
                    source = "flipp",
                    listingId = "flyer-$id",
                    note = listOf(if (to.isNotBlank()) "Flyer until $to" else "Flyer", it.str("sale_story"), post).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    confidence = Confidence.FLYER,
                )
            }
        }
        root.optJSONArray("ecom_items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val price = it.num("current_price", "sale_price", "price") ?: continue
                out += Offer(
                    store = it.str("merchant", "merchant_name").ifBlank { "Online store" },
                    title = it.str("name", "description"),
                    price = price,
                    wasPrice = it.num("original_price", "regular_price")?.takeIf { o -> o > price },
                    url = it.str("url", "item_url", "click_url"),
                    imageUrl = it.str("image_url", "clean_image_url"),
                    source = "flipp",
                    listingId = "ecom-" + it.str("global_id", "id", "sku"),
                    note = "Online (via Flipp)",
                )
            }
        }
        return out
    }

    // ---------------------------------------------------------------- Amazon.ca search results page
    fun amazonSearch(html: String): List<Offer> {
        val doc = Jsoup.parse(html, "https://www.amazon.ca/")
        val out = mutableListOf<Offer>()
        for (el in doc.select("div[data-component-type=s-search-result][data-asin]")) {
            val asin = el.attr("data-asin")
            if (asin.isBlank()) continue
            val title = el.selectFirst("h2")?.let { h -> h.attr("aria-label").ifBlank { h.text() } }?.removePrefix("Sponsored Ad - ")?.trim().orEmpty()
            if (title.isBlank()) continue
            val price = el.select(".a-price:not(.a-text-price) .a-offscreen").firstOrNull()?.text()?.let(::money)
                ?: el.selectFirst(".a-price .a-offscreen")?.text()?.let(::money) ?: continue
            val was = el.select(".a-price.a-text-price .a-offscreen").firstOrNull()?.text()?.let(::money)?.takeIf { it > price }
            val sponsored = el.selectFirst(".puis-sponsored-label-text, .s-sponsored-label-text") != null
            out += Offer(
                store = "Amazon.ca", title = title, price = price, wasPrice = was,
                url = "https://www.amazon.ca/dp/$asin",
                imageUrl = el.selectFirst("img.s-image")?.attr("src").orEmpty(),
                source = "amazon", listingId = asin,
                note = listOfNotNull(if (sponsored) "Sponsored" else null, if (was != null) "Amazon \"List/Was\" price shown" else null).joinToString(" · "),
            )
        }
        return out
    }

    /** Amazon product page: title, price, list/was price. */
    fun amazonProduct(html: String, asin: String): Offer? {
        val doc = Jsoup.parse(html, "https://www.amazon.ca/")
        val title = doc.selectFirst("#productTitle, #title")?.text()?.trim().orEmpty().ifBlank { doc.title().substringBefore(" : Amazon").trim() }
        val price = listOf(
            "#corePrice_feature_div .a-price .a-offscreen", "#corePriceDisplay_desktop_feature_div .a-price .a-offscreen",
            "#corePriceDisplay_mobile_feature_div .a-price .a-offscreen", ".priceToPay .a-offscreen", "#price_inside_buybox", "#priceblock_ourprice",
            ".a-price .a-offscreen",
        ).firstNotNullOfOrNull { doc.selectFirst(it)?.text()?.let(::money) } ?: return null
        val was = listOf(".basisPrice .a-offscreen", ".a-price.a-text-price[data-a-strike=true] .a-offscreen", ".a-text-price .a-offscreen")
            .firstNotNullOfOrNull { doc.selectFirst(it)?.text()?.let(::money) }?.takeIf { it > price }
        if (title.isBlank()) return null
        return Offer("Amazon.ca", title, price, was, "https://www.amazon.ca/dp/$asin",
            doc.selectFirst("#landingImage, #imgBlkFront")?.attr("src").orEmpty(), "amazon", asin)
    }

    fun asinFrom(url: String): String? =
        Regex("""(?:/dp/|/gp/product/|/gp/aw/d/|/product/|/d/)([A-Z0-9]{10})(?:[/?#]|$)""").find(url)?.groupValues?.get(1)

    // ---------------------------------------------------------------- Walmart.ca (Next.js __NEXT_DATA__)
    /** Walks the page JSON for anything that looks like a product with a price. */
    fun walmart(nextData: String): List<Offer> {
        val out = LinkedHashMap<String, Offer>()
        fun visit(o: Any?, depth: Int) {
            if (depth > 40) return
            when (o) {
                is JSONObject -> {
                    val pi = o.optJSONObject("priceInfo")
                    val name = o.optString("name", "")
                    if (pi != null && name.isNotBlank()) {
                        val cur = pi.optJSONObject("currentPrice")?.num("price", "priceString")
                            ?: pi.optJSONObject("linePrice")?.num("price", "priceString")
                            ?: pi.num("priceDisplay", "currentPrice")
                        if (cur != null) {
                            val was = pi.optJSONObject("wasPrice")?.num("price", "priceString")?.takeIf { it > cur }
                            val path = o.str("canonicalUrl", "productPageUrl")
                            val id = o.str("usItemId", "id", "productId")
                            val url = when {
                                path.startsWith("http") -> path
                                path.isNotBlank() -> "https://www.walmart.ca$path"
                                else -> ""
                            }
                            val seller = o.str("sellerName")
                            val key = id.ifBlank { name }
                            if (!out.containsKey(key)) out[key] = Offer(
                                store = "Walmart", title = name, price = cur, wasPrice = was, url = url,
                                imageUrl = o.optJSONObject("imageInfo")?.str("thumbnailUrl").orEmpty().ifBlank { o.str("image") },
                                source = "walmart", listingId = id,
                                note = if (seller.isNotBlank() && !seller.contains("walmart", true)) "Sold by $seller" else "",
                            )
                        }
                    }
                    for (k in o.keys()) visit(o.opt(k), depth + 1)
                }
                is JSONArray -> for (i in 0 until o.length()) visit(o.opt(i), depth + 1)
            }
        }
        visit(JSONObject(nextData), 0)
        return out.values.toList()
    }

    // ---------------------------------------------------------------- Any product page: schema.org JSON-LD
    data class PageProduct(val name: String, val price: Double?, val was: Double?, val gtin: String, val brand: String, val image: String, val store: String)

    fun productPage(html: String, url: String): PageProduct? {
        val doc = Jsoup.parse(html, url)
        val host = try { java.net.URI(url).host.orEmpty().removePrefix("www.") } catch (_: Exception) { "" }
        var best: PageProduct? = null
        for (s in doc.select("script[type=application/ld+json]")) {
            val parsed = try { org.json.JSONTokener(s.data()).nextValue() } catch (_: Exception) { continue }
            fun visit(o: Any?) {
                when (o) {
                    is JSONArray -> for (i in 0 until o.length()) visit(o.opt(i))
                    is JSONObject -> {
                        val type = o.opt("@type").toString()
                        if (type.contains("Product") && best == null) {
                            val offers = o.opt("offers")
                            val off = when (offers) { is JSONArray -> offers.optJSONObject(0); is JSONObject -> offers; else -> null }
                            val price = off?.num("price", "lowPrice") ?: off?.optJSONObject("priceSpecification")?.num("price")
                            val brand = when (val b = o.opt("brand")) { is JSONObject -> b.optString("name"); is String -> b; else -> "" }
                            val img = when (val i = o.opt("image")) { is JSONArray -> i.optString(0); is String -> i; is JSONObject -> i.optString("url"); else -> "" }
                            best = PageProduct(o.optString("name"), price, null, o.str("gtin13", "gtin12", "gtin", "gtin14", "upc"), brand, img, host)
                        }
                        o.opt("@graph")?.let { visit(it) }
                    }
                }
            }
            visit(parsed)
        }
        if (best != null && best!!.name.isNotBlank()) return best
        val og = doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().ifBlank { doc.title() }
        val ogPrice = doc.selectFirst("meta[property=product:price:amount], meta[property=og:price:amount], meta[itemprop=price]")?.attr("content")?.let(::money)
        return if (og.isNotBlank()) PageProduct(og.trim(), ogPrice, null, "", "", doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty(), host) else null
    }

    // ---------------------------------------------------------------- Gemini grounded search answer
    fun aiOffers(answer: Any?, groundedHosts: Set<String>): List<Offer> {
        val arr = when (answer) {
            is JSONArray -> answer
            is JSONObject -> answer.optJSONArray("offers") ?: answer.optJSONArray("results") ?: JSONArray()
            else -> return emptyList()
        }
        val out = mutableListOf<Offer>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val price = o.num("price_cad", "price") ?: continue
            val store = o.str("store", "retailer")
            if (store.isBlank()) continue
            val url = o.str("url", "link")
            val host = try { java.net.URI(url).host.orEmpty().removePrefix("www.") } catch (_: Exception) { "" }
            val grounded = groundedHosts.any { h -> h.isNotBlank() && (host.endsWith(h) || h.endsWith(host) && host.isNotBlank() || store.lowercase().replace(" ", "").contains(h.substringBefore('.'))) }
            out += Offer(
                store = store, title = o.str("product", "title", "name"), price = price,
                wasPrice = o.num("regular_price_cad", "was_price", "regular_price")?.takeIf { it > price },
                url = url, source = "gemini", listingId = "ai-" + store.lowercase(),
                note = listOf(if (grounded) "AI web search" else "AI web search (unconfirmed source)", o.str("note")).filter { it.isNotBlank() }.joinToString(" · "),
                confidence = Confidence.AI,
            )
        }
        return out
    }

    // ---------------------------------------------------------------- chart numbers read by Gemini
    fun chartStats(answer: Any?): com.scrat.pricescout.HistoryStats? {
        val o = answer as? JSONObject ?: return null
        if (o.optBoolean("no_data", false)) return null
        val pts = mutableListOf<com.scrat.pricescout.PricePoint>()
        o.optJSONArray("points")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i) ?: continue
                val d = p.optString("date")
                val price = p.num("price") ?: continue
                val ts = parseDate(d) ?: continue
                pts += com.scrat.pricescout.PricePoint(ts, price)
            }
        }
        return com.scrat.pricescout.HistoryStats(
            lowest = o.num("lowest"), highest = o.num("highest"),
            typical90 = o.num("typical_90d"), typical180 = o.num("typical_180d"),
            points = pts.sortedBy { it.ts }, from = "chart",
        )
    }

    fun parseDate(d: String): Long? = try {
        val t = d.trim()
        val ld = when {
            Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(t) -> java.time.LocalDate.parse(t.take(10))
            Regex("""^\d{4}-\d{2}$""").matches(t) -> java.time.LocalDate.parse("$t-15")
            else -> return null
        }
        ld.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (_: Exception) { null }
}
