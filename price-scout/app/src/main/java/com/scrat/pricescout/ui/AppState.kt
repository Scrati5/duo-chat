package com.scrat.pricescout.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.scrat.pricescout.Analysis
import com.scrat.pricescout.Engine
import com.scrat.pricescout.HistoryStats
import com.scrat.pricescout.Matching
import com.scrat.pricescout.Offer
import com.scrat.pricescout.Query
import com.scrat.pricescout.SourceResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { SEARCH, WATCH, SETTINGS }

/** One per process, so a rotation or activity restart keeps the current search and its results. */
class AppState private constructor(ctx: Context, private val scope: CoroutineScope) {
    companion object {
        @Volatile private var inst: AppState? = null
        fun get(ctx: Context): AppState = inst ?: synchronized(this) {
            inst ?: AppState(ctx.applicationContext, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)).also { inst = it }
        }
    }

    private val appCtx = ctx.applicationContext
    val engine = Engine(ctx)
    val prefs get() = engine.prefs

    var tab by mutableStateOf(Tab.SEARCH)
    var input by mutableStateOf(prefs.lastQuery)
    var query by mutableStateOf<Query?>(null)
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    val results = mutableStateMapOf<String, SourceResult>()
    val running = mutableStateListOf<String>()
    var offers by mutableStateOf<List<Offer>>(emptyList())
    val analyses = mutableStateMapOf<String, Analysis>()
    var detail by mutableStateOf<Offer?>(null)
    var watchRev by mutableStateOf(0)
    /** Chart (Amazon) per ASIN */
    val charts = mutableStateMapOf<String, Pair<ByteArray?, HistoryStats?>>()

    val chartLoading = mutableStateListOf<String>()

    fun launch(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)

    private var job: Job? = null

    fun runQuery(q: Query) {
        job?.cancel()
        query = q
        input = q.text
        prefs.lastQuery = q.text
        results.clear(); analyses.clear(); offers = emptyList(); detail = null; tab = Tab.SEARCH
        running.clear(); running.addAll(engine.enabledSources().map { it.id })
        busy = true
        status = ""
        job = scope.launch {
            engine.search(q) { r ->
                results[r.source] = r
                running.remove(r.source)
                offers = engine.merge(q, results.values.toList())
            }
            val merged = engine.merge(q, results.values.toList())
            offers = merged
            withContext(Dispatchers.IO) { engine.record(q, merged) }
            analyzeAll()
            busy = false
            // Amazon: fetch the history chart for the best Amazon match so its verdict can use real history.
            merged.firstOrNull { it.source == "amazon" && it.match >= Matching.SAME }?.let { loadChart(it.listingId) }
            q.asin.takeIf { it.isNotBlank() }?.let { loadChart(it) }
        }
    }

    suspend fun analyzeAll() {
        val list = offers
        val market = list.filter { it.match >= Matching.SAME }
        val out = withContext(Dispatchers.IO) {
            list.filter { it.match >= Matching.MAYBE }.associate { o ->
                val chart = if (o.source == "amazon") charts[o.listingId]?.second else null
                o.key to engine.analyze(o, market, chart)
            }
        }
        analyses.putAll(out)
    }

    fun loadChart(asin: String) {
        if (asin.isBlank() || charts.containsKey(asin)) return
        charts[asin] = null to null
        chartLoading.add(asin)
        scope.launch {
            val c = try { engine.chartFor(asin) } catch (e: Exception) { null to null }
            charts[asin] = c
            chartLoading.remove(asin)
            if (c.second != null) analyzeAll()
        }
    }

    fun toggleWatch() {
        val q = query ?: return
        if (engine.db.isWatched(q.text)) engine.db.removeWatch(q.text)
        else engine.db.addWatch(q, offers.filter { it.match >= Matching.SAME && it.confidence != com.scrat.pricescout.Confidence.AI }.minByOrNull { it.price })
        com.scrat.pricescout.WatchWorker.schedule(appCtx)
        watchRev++
    }

}
