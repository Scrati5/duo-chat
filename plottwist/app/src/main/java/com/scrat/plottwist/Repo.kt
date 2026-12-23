package com.scrat.plottwist

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.scrat.plottwist.ai.AiError
import com.scrat.plottwist.ai.Gemini
import com.scrat.plottwist.ai.Writer
import com.scrat.plottwist.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.time.LocalDate

/** All app state, saved to one JSON file. */
@SuppressLint("StaticFieldLeak")
object Repo {
    private lateinit var ctx: Context
    lateinit var catalog: List<Show> private set
    private val _state = MutableStateFlow(AppState())
    val state = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Off for demos so that they leave no trace. */
    var persist = true

    @OptIn(FlowPreview::class)
    fun init(c: Context) {
        if (::ctx.isInitialized) return
        ctx = c.applicationContext
        catalog = Catalog.parse(ctx.assets.open("shows.txt").bufferedReader().readText())
        val f = File(ctx.filesDir, "state.json")
        if (f.exists()) runCatching { _state.value = Codec.decode(f.readText()) }.onFailure {
            Log.e("PTTEST", "state unreadable, kept a copy", it); f.copyTo(File(ctx.filesDir, "state.broken.json"), true)
        }
        scope.launch { state.drop(1).debounce(300).collect { save(it) } }
    }

    private fun save(s: AppState) {
        if (!persist) return
        val tmp = File(ctx.filesDir, "state.tmp"); tmp.writeText(Codec.encode(s)); tmp.renameTo(File(ctx.filesDir, "state.json"))
    }

    fun flush() { scope.launch { save(state.value) } }

    fun show(id: String): Show? = state.value.custom.firstOrNull { it.id == id } ?: catalog.firstOrNull { it.id == id }
    fun settings(f: (Settings) -> Settings) = _state.update { it.copy(settings = f(it.settings)) }
    fun like(id: String) = _state.update { it.copy(liked = if (id in it.liked) it.liked - id else it.liked + id) }

    fun saveShow(s: Show) = _state.update { st ->
        val old = st.custom.firstOrNull { it.id == s.id }
        // A rewritten script starts again, because the saved play-through may no longer fit it.
        val plays = if (old != null && old != s) st.plays - s.id else st.plays
        st.copy(custom = if (old == null) listOf(s) + st.custom else st.custom.map { if (it.id == s.id) s else it }, plays = plays)
    }

    fun deleteShow(id: String) = _state.update { it.copy(custom = it.custom.filter { s -> s.id != id }, plays = it.plays - id, liked = it.liked - id, endings = it.endings - id) }

    private fun put(p: Play) = _state.update { st ->
        val end = p.current.ending
        st.copy(plays = st.plays + (p.showId to p.copy(updated = System.currentTimeMillis())),
            endings = if (end == null) st.endings else st.endings + (p.showId to (st.endings[p.showId].orEmpty() + end)))
    }

    fun playOrStart(show: Show): Play = state.value.plays[show.id] ?: restart(show)

    fun restart(show: Show): Play {
        val seed = (state.value.plays[show.id]?.seed ?: (show.id.hashCode() and 0xfff)) + 1
        return Engine.start(show, seed).also { put(it) }
    }

    /** Goes back so that the viewer can type something different at the end of episode [n]. */
    fun rewind(show: Show, n: Int): Play {
        val p = playOrStart(show); val i = p.turns.indexOfFirst { it.episode.n == n }.coerceAtLeast(0)
        val kept = p.turns.take(i + 1)
        var s = Stats(); kept.dropLast(1).forEach { t -> t.typed?.let { s = Engine.shift(s, Intents.read(it, show)) } }
        return p.copy(turns = kept.dropLast(1) + kept.last().copy(typed = null), stats = s).also { put(it) }
    }

    /** Writes the next episode. Uses the AI when there is a key, and the built-in story engine otherwise or on failure. */
    suspend fun advance(show: Show, typed: String): Pair<Play, String?> = withContext(Dispatchers.IO) {
        val p = playOrStart(show); val s = state.value.settings
        var note: String? = null
        val next = if (s.key.isNotBlank() && s.aiStory && Engine.scriptedNext(show, p.current, typed) == null) {
            try {
                val stats = Engine.shift(p.stats, Intents.read(typed, show))
                val ep = Writer.parseEpisode(Gemini(s.key).text(Writer.episodePrompt(show, p, typed, stats), true), show, p.current.n + 1)
                Engine.append(p, typed, stats, ep)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                note = (if (e is AiError) e.message else "Could not reach the AI writer.") + " The built-in writer took this episode."
                Engine.advance(show, p, typed)
            }
        } else Engine.advance(show, p, typed)
        put(next); next to note
    }

    fun today(): String = LocalDate.now().toString()
    fun spend(usd: Double) = settings { it.withSpend(today(), usd) }
    fun demo(s: AppState) { persist = false; _state.value = s }
}
