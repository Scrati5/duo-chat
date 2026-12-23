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
            engine = make(f, Backend.GPU())?.also { onGpu = true } ?: make(f, Backend.CPU()); if (engine != null) source = "download"
        } catch (e: CancellationException) { throw e }
    }

    private fun make(f: java.io.File, b: Backend): Engine? = try { Engine(EngineConfig(modelPath = f.path, backend = b, cacheDir = ctx.cacheDir.path)).also { it.initialize() } } catch (e: Exception) { Log.i("PTTEST", "model on $b: $e"); null }

    val awake get() = source != "none"

    suspend fun ask(prompt: String): String? = withContext(Dispatchers.IO) {
        try {
            withTimeoutOrNull(25_000) {
                when {
                    key != null -> runInterruptible { Gemini(key).text(prompt, false) }
                    nano != null -> nano!!.generateContent(prompt).candidates.firstOrNull()?.text
                    engine != null -> try { engine!!.reply(prompt) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        if (!onGpu) throw e
                        // Some phones only find out while answering that their graphics chip cannot run the model.
                        Log.i("PTTEST", "graphics chip refused: $e"); onGpu = false; runCatching { engine?.close() }
                        engine = make(Kit.file(ctx, Kit.Piece.MIND), Backend.CPU()); engine?.reply(prompt)
                    }
                    else -> null
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.i("PTTEST", "brain failed: $e"); null }
    }

    private fun Engine.reply(prompt: String) = createConversation().use { c -> c.sendMessage(prompt).toString() }

    override fun close() { runCatching { nano?.close() }; runCatching { engine?.close() } }

    private companion object { val background = CoroutineScope(SupervisorJob() + Dispatchers.IO) }
}
