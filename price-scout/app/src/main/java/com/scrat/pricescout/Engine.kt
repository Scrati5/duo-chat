package com.scrat.pricescout

import android.content.Context
import com.scrat.pricescout.sources.AiSearchSource
import com.scrat.pricescout.sources.AmazonSource
import com.scrat.pricescout.sources.BestBuySource
import com.scrat.pricescout.sources.Charts
import com.scrat.pricescout.sources.FlippSource
import com.scrat.pricescout.sources.Source
import com.scrat.pricescout.sources.WalmartSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class Engine(private val ctx: Context) {
    val prefs = Prefs(ctx)
    val db = HistoryDb.get(ctx)

    fun sources(): List<Source> = listOf(BestBuySource, AmazonSource, WalmartSource, FlippSource(prefs), AiSearchSource(prefs))
    fun enabledSources() = sources().filter { prefs.sourceOn(it.id) && (it.id != "gemini" || (prefs.aiSearch && prefs.geminiKey.isNotBlank())) }

    /** Runs every enabled store in parallel; [onResult] fires as each one finishes. */
    suspend fun search(q: Query, onResult: (SourceResult) -> Unit = {}): List<SourceResult> = coroutineScope {
        enabledSources().map { s ->
            async {
                val t0 = System.currentTimeMillis()
                val r = try {
                    val offers = withTimeout(if (s.id == "gemini") 100_000 else 45_000) { s.search(ctx, q) }
                        .filter { it.title.isNotBlank() && it.price > 0 }
                    SourceResult(s.id, Matching.annotate(q.text, offers), null, System.currentTimeMillis() - t0)
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    SourceResult(s.id, emptyList(), "timed out", System.currentTimeMillis() - t0)
                } catch (e: Exception) {
                    SourceResult(s.id, emptyList(), e.message ?: e.javaClass.simpleName, System.currentTimeMillis() - t0)
                }
                withContext(Dispatchers.Main) { onResult(r) }
                r
            }
        }.awaitAll()
    }

    /** All offers, best matches first then by price, outliers demoted. Shared link included. */
    fun merge(q: Query, results: List<SourceResult>): List<Offer> {
        val all = results.flatMap { it.offers } + listOfNotNull(q.shared?.copy(match = 1.0))
        val dedup = all.groupBy { it.key }.map { (_, v) -> v.first() }
        return Matching.demoteOutliers(dedup).sortedWith(compareByDescending<Offer> { it.match >= Matching.SAME }.thenBy { it.price })
    }

    fun record(q: Query, offers: List<Offer>) = db.record(q.text, offers.filter { it.match >= Matching.MAYBE })

    fun analyze(offer: Offer, market: List<Offer>, chart: HistoryStats?): Analysis =
        FakeSale.analyze(offer, db.history(offer.key), chart, market)

    /** Amazon chart image + (optionally) Gemini's reading of it, cached for a day per ASIN. */
    suspend fun chartFor(asin: String): Pair<ByteArray?, HistoryStats?> = withContext(Dispatchers.IO) {
        val png = Net.bytes(Charts.keepa(asin))?.takeIf { it.size > 2000 } ?: Net.bytes(Charts.camel(asin))?.takeIf { it.size > 2000 }
        if (png == null || !prefs.aiReadCharts || prefs.geminiKey.isBlank()) return@withContext png to null
        val cached = db.get("chart_$asin", 24 * 3600_000L)
        val stats = if (cached != null) com.scrat.pricescout.sources.Parsers.chartStats(org.json.JSONObject(cached))
        else Charts.read(prefs, png)?.also { s -> db.put("chart_$asin", statsJson(s)) }
        png to stats
    }

    private fun statsJson(s: HistoryStats) = org.json.JSONObject().apply {
        put("lowest", s.lowest); put("highest", s.highest); put("typical_90d", s.typical90); put("typical_180d", s.typical180)
        put("points", org.json.JSONArray().apply {
            s.points.forEach { p -> put(org.json.JSONObject().put("date", java.time.Instant.ofEpochMilli(p.ts).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()).put("price", p.price)) }
        })
    }.toString()
}
