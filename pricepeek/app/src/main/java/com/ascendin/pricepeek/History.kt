package com.ascendin.pricepeek

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Prices PricePeek has seen, per product, kept on the phone for about 13 months.
 * Temu publishes no price history, so for Temu this is the only history there is; for Amazon it sits
 * next to the Keepa / camelcamelcamel chart.
 */
object History {
    data class Point(val t: Long, val price: Double)

    private const val DAY = 24 * 3600_000L
    private const val KEEP = 400 * DAY
    private var cache: JSONObject? = null
    private val lock = Any()

    fun asin(url: String?): String? =
        url?.let { Regex("""(?:/dp/|/gp/product/|/gp/aw/d/|/product/|/d/)([A-Z0-9]{10})(?:[/?#]|$)""").find(it)?.groupValues?.get(1) }

    fun temuId(url: String?): String? = url?.let { Regex("""-g-(\d{6,})\.html""").find(it)?.groupValues?.get(1) }

    /** Without a listing id: the product name's first words, normalised. */
    fun titleKey(store: Store?, title: String) = "n:${store?.name ?: "x"}:" + Matching.tokens(title).take(10).joinToString(" ")

    fun key(o: Offer): String = when (o.store) {
        Store.AMAZON -> asin(o.url)?.let { "a:$it" }
        Store.TEMU -> temuId(o.url)?.let { "t:$it" }
    } ?: titleKey(o.store, o.title)

    fun amazonKey(asin: String) = "a:$asin"

    private fun file(ctx: Context) = File(ctx.filesDir, "history.json")

    private fun db(ctx: Context): JSONObject = cache ?: try {
        JSONObject(file(ctx).readText())
    } catch (_: Exception) { JSONObject() }.also { cache = it }

    /** One point per product per day (the latest price that day). Call off the main thread. */
    fun record(ctx: Context, entries: List<Pair<String, Double>>, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        if (entries.isEmpty()) return@synchronized
        val db = db(ctx)
        for ((key, price) in entries) {
            val pts = db.optJSONArray(key) ?: JSONArray().also { db.put(key, it) }
            val last = if (pts.length() > 0) pts.getJSONArray(pts.length() - 1) else null
            if (last != null && last.getLong(0) / DAY == now / DAY) pts.remove(pts.length() - 1)
            pts.put(JSONArray().put(now).put(price))
            while (pts.length() > 0 && now - pts.getJSONArray(0).getLong(0) > KEEP) pts.remove(0)
        }
        // keep the file small: drop products not seen for the longest
        if (db.length() > 3000) {
            val oldest = db.keys().asSequence().toList().sortedBy { k -> db.optJSONArray(k)?.let { a -> a.optJSONArray(a.length() - 1)?.optLong(0) } ?: 0L }
            oldest.take(db.length() - 2500).forEach { db.remove(it) }
        }
        try { file(ctx).writeText(db.toString()) } catch (_: Exception) {}
    }

    fun get(ctx: Context, key: String, days: Int, now: Long = System.currentTimeMillis()): List<Point> = synchronized(lock) {
        val a = db(ctx).optJSONArray(key) ?: return@synchronized emptyList()
        (0 until a.length()).map { a.getJSONArray(it) }.map { Point(it.getLong(0), it.getDouble(1)) }
            .filter { now - it.t <= days * DAY }
    }

    // Amazon charts. Keepa takes an exact number of days; camelcamelcamel is the fallback.
    fun keepaChart(asin: String, days: Int) =
        "https://graph.keepa.com/pricehistory.png?asin=$asin&domain=ca&amazon=1&new=1&used=0&range=$days&salesrank=0&width=900&height=460"

    fun camelChart(asin: String, days: Int): String {
        val tp = when { days <= 31 -> "1m"; days <= 92 -> "3m"; days <= 183 -> "6m"; else -> "1y" }
        return "https://charts.camelcamelcamel.com/ca/$asin/amazon-new.png?force=1&zero=0&w=900&h=460&desired=false&legend=1&ilt=1&tp=$tp&fo=0&lang=en"
    }

    fun keepaPage(asin: String) = "https://keepa.com/#!product/6-$asin"
    fun camelPage(asin: String) = "https://ca.camelcamelcamel.com/product/$asin"
}
