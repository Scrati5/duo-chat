package com.scrat.plottwist.live

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.*
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.scrat.plottwist.ai.Gemini
import com.scrat.plottwist.data.Journey
import com.scrat.plottwist.data.Original
import kotlinx.coroutines.*

/** What an actor says back to the viewer. */
data class Reply(val text: String, val feeling: Original.Kind)

/** Decides what a character answers. Uses the viewer's Gemini key, then the phone's own model, then a downloaded one. Null means that none can answer. */
class Brain(private val ctx: Context, private val key: String?) : AutoCloseable {
    private var nano: GenerativeModel? = null
    private var engine: Engine? = null
    var source = "none"; private set

    suspend fun open() = withContext(Dispatchers.IO) {
        if (key != null) { source = "key"; return@withContext }
        try {
            val m = Generation.getClient(); val s = withTimeoutOrNull(8000) { m.checkStatus() }
            Log.i("PTTEST", "phone model status $s")
            if (s == FeatureStatus.AVAILABLE) { nano = m; source = "phone"; return@withContext }
            // Android fetches its own model once, in the background, and then every app can use it.
            if (s == FeatureStatus.DOWNLOADABLE) background.launch { runCatching { m.download().collect { } } }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.i("PTTEST", "no phone model: $e") }
        val f = Kit.file(ctx, Kit.Piece.MIND)
        if (f.exists()) try {
            engine = make(f, Backend.GPU()) ?: make(f, Backend.CPU()); if (engine != null) source = "download"
        } catch (e: CancellationException) { throw e }
    }

    private fun make(f: java.io.File, b: Backend): Engine? = try { Engine(EngineConfig(modelPath = f.path, backend = b, cacheDir = ctx.cacheDir.path)).also { it.initialize() } } catch (e: Exception) { Log.i("PTTEST", "model on $b: $e"); null }

    val awake get() = source != "none"

    suspend fun ask(prompt: String): String? = withContext(Dispatchers.IO) {
        try {
            withTimeoutOrNull(20_000) {
                when {
                    key != null -> runInterruptible { Gemini(key).text(prompt, false) }
                    nano != null -> nano!!.generateContent(prompt).candidates.firstOrNull()?.text
                    engine != null -> engine!!.createConversation().use { c -> c.sendMessage(prompt).toString() }
                    else -> null
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.i("PTTEST", "brain failed: $e"); null }
    }

    override fun close() { runCatching { nano?.close() }; runCatching { engine?.close() } }

    private companion object { val background = CoroutineScope(SupervisorJob() + Dispatchers.IO) }
}

/** The words that go to the model, and what comes back. */
object Lines {
    fun prompt(o: Original, ep: Original.Part, who: Char, mood: String, j: Journey, said: String): String {
        val me = o.cast.getValue(who)
        return """You are ${me.name} in "${o.title}", a filmed drama. Story: ${o.logline}
Other characters: ${o.cast.filterKeys { it != who }.values.joinToString { it.name }}. You are talking face to face with ${o.you}. You call them "you" and never a name.
What has just happened, oldest first:
${j.said.takeLast(16).joinToString("\n")}
Your mood: $mood. The scene must soon reach this decision: ${ep.question}
They now say to you: "${said.take(300)}"
Answer as ${me.name}, out loud, in one or two short natural spoken sentences, 30 words at most. React to exactly what they said, and answer a question if they asked one. Stay in the scene and in character, invent nothing that ends the story, and do not decide for them. Keep it suitable for age 13.
Start with one word for how their words made you feel, WARM, COLD or OTHER, then a colon, then only the words you speak."""
    }

    fun bridge(o: Original, ep: Original.Part, who: Char, j: Journey, said: String, next: String) =
        """You are ${o.cast.getValue(who).name} in "${o.title}", a filmed drama. Story: ${o.logline}
What has just happened, oldest first:
${j.said.takeLast(12).joinToString("\n")}
The person you are with, ${o.you}, now does or says: "${said.take(300)}"
React in character in one or two short spoken sentences, 30 words at most, in a way that leads into what happens next: $next
Keep it suitable for age 13. Start with WARM, COLD or OTHER, then a colon, then only the words you speak."""

    fun pick(o: Original, ep: Original.Part, said: String) =
        """In the story "${o.title}" the question is: ${ep.question}
${ep.choices.mapIndexed { i, c -> "${i + 1}. ${c.first}" }.joinToString("\n")}
The viewer answered: "${said.take(300)}"
Which numbered way forward is closest to what the viewer wants? Answer with the number only."""

    /** Cleans up what a model wrote so that only words that can be spoken are left. */
    fun read(raw: String?, said: String): Reply? {
        var t = (raw ?: return null).replace(Regex("<[^>]*>"), " ").replace(Regex("\\*[^*]*\\*|\\([^)]*\\)|\\[[^]]*]"), " ").replace('’', '\'').replace(Regex("[\"“”*_#]"), "").replace(Regex("\\s+"), " ").trim()
        val f = Regex("^(WARM|COLD|OTHER)\\b[\\s:.-]*", RegexOption.IGNORE_CASE).find(t)
        val feel = when (f?.groupValues?.get(1)?.uppercase()) { "WARM" -> Original.Kind.WARM; "COLD" -> Original.Kind.COLD; "OTHER" -> Original.Kind.OTHER; else -> com.scrat.plottwist.data.Tone.of(said) }
        if (f != null) t = t.substring(f.range.last + 1)
        t = t.replace(Regex("^[A-Z][A-Za-z. ]{1,24}: "), "").replace(Regex(" ?[—–] ?"), ", ").trim()
        if (t.length > 230) { val cut = t.take(230); val e = cut.lastIndexOfAny(charArrayOf('.', '!', '?')); t = if (e > 40) cut.take(e + 1) else cut.substringBeforeLast(' ') + "." }
        return if (t.count { it.isLetter() } < 2) null else Reply(t, feel)
    }
}
