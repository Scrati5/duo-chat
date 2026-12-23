package com.scrat.plottwist.live

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.*
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.scrat.plottwist.ai.Gemini
import kotlinx.coroutines.*

/** Decides what a character answers. Uses the viewer's Gemini key, then the phone's own model, then a downloaded one. Null means that none can answer. */
class Brain(private val ctx: Context, private val key: String?) : AutoCloseable {
    private var nano: GenerativeModel? = null
    private var engine: Engine? = null
    private var onGpu = false
    @Volatile private var busy = false
    @Volatile private var closed = false
    var source = "none"; private set

    suspend fun open() = withContext(Dispatchers.IO) {
        if (script != null) { source = "script"; return@withContext }
        if (key != null) { source = "key"; return@withContext }
        try {
            val m = Generation.getClient(); val s = withTimeoutOrNull(8000) { m.checkStatus() }
            Log.i("PTTEST", "phone model status $s")
            if (s == FeatureStatus.AVAILABLE) { nano = m; source = "phone"; return@withContext }
            // Android fetches its own model once, in the background, and then every app can use it.
            if (s == FeatureStatus.DOWNLOADABLE) background.launch { runCatching { m.download().collect { } } }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.i("PTTEST", "no phone model: $e") }
        val f = Kit.mind(ctx)?.let { Kit.file(ctx, it) }
        if (f != null) try {
            val chip = runCatching { System.loadLibrary("OpenCL") }.isSuccess   // without it the engine starts, and then fails at the first answer
            engine = (if (chip) make(f, Backend.GPU())?.also { onGpu = true } else null) ?: make(f, Backend.CPU()); if (engine != null) source = "download"
        } catch (e: CancellationException) { throw e }
    }

    private fun make(f: java.io.File, b: Backend): Engine? = try { Engine(EngineConfig(modelPath = f.path, backend = b, cacheDir = ctx.cacheDir.path)).also { it.initialize() } } catch (e: Exception) { Log.i("PTTEST", "model on $b: $e"); null }

    val awake get() = source != "none"

    /** An answer that takes too long is no conversation. Then the filmed reactions take over, also while a late answer is still being worked out. */
    suspend fun ask(prompt: String): String? {
        script?.let { return it }
        if (busy) return null
        busy = true
        val work = background.async {
            try { answer(prompt) } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.i("PTTEST", "brain failed: $e"); null } finally { busy = false; if (closed) shut() }
        }
        val t = System.currentTimeMillis(); val r = withTimeoutOrNull(patience) { work.await() }
        Log.i("PTTEST", "brain $source took ${System.currentTimeMillis() - t} ms: ${r?.take(160)?.replace('\n', ' ')}")
        return r
    }

    private suspend fun answer(prompt: String): String? = when {
        key != null -> Gemini(key).text(prompt, false)
        nano != null -> nano!!.generateContent(prompt).candidates.firstOrNull()?.text
        engine != null -> try { engine!!.reply(prompt) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (!onGpu) throw e
            // Some phones only find out while answering that their graphics chip cannot run the model.
            Log.i("PTTEST", "graphics chip refused: $e"); onGpu = false; runCatching { engine?.close() }
            engine = make(Kit.file(ctx, Kit.mind(ctx)!!), Backend.CPU()); engine?.reply(prompt)
        }
        else -> null
    }

    private fun Engine.reply(prompt: String) = createConversation().use { c -> c.sendMessage(prompt).toString() }

    /** Closing the model while it is answering would crash it, so that waits until it is done. */
    override fun close() { closed = true; if (!busy) shut() }
    private fun shut() { runCatching { nano?.close() }; runCatching { engine?.close() }; nano = null; engine = null }

    companion object {
        /** The longest pause before a character answers, in milliseconds. */
        var patience = 20_000L
        /** A fixed answer, for testing the voice and the mouth on devices that are too slow for a model. */
        var script: String? = null
        private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
