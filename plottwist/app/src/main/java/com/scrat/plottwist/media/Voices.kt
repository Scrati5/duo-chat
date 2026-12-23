package com.scrat.plottwist.media

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.scrat.plottwist.ai.Gemini
import com.scrat.plottwist.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Gives every character a voice: Gemini's AI voices when there is a key, the phone's own voices otherwise. */
class Voices(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private val ready = CompletableDeferred<Boolean>()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val dir = File(ctx.cacheDir, "voice").apply { mkdirs() }

    init {
        tts = TextToSpeech(ctx) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) {
                tts?.language = Locale.US
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onDone(id: String) { waiting.remove(id)?.complete(true) }
                    @Deprecated("Deprecated in Java") override fun onError(id: String) { waiting.remove(id)?.complete(false) }
                })
            }
            ready.complete(ok)
        }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(400)?.forEach { it.delete() }
    }

    fun close() { tts?.shutdown() }

    /** Prepares audio for the whole episode. Missing lines stay null and play as timed subtitles. */
    suspend fun prepare(show: Show, shots: List<Shot>, skip: Set<Int>, key: String?): List<File?> = coroutineScope {
        val out = arrayOfNulls<File>(shots.size)
        val todo = shots.indices.filter { it !in skip }
        if (key != null) {
            val gem = Gemini(key); val gate = Semaphore(4)
            withTimeoutOrNull(30_000) {
                todo.map { i -> launch(Dispatchers.IO) {
                    val s = shots[i]; val v = geminiVoice(show, s.speaker)
                    val f = File(dir, "g" + Integer.toHexString("$v|${s.mood}|${s.line}".hashCode()) + s.line.length + ".wav")
                    gate.withPermit { if (!f.exists()) runCatching { runInterruptible { gem.speak(s.line, v, style(s), f) } }.onFailure { Log.i("PTTEST", "ai voice: ${it.message}") } }
                    if (f.exists() && f.length() > 100) out[i] = f
                } }.joinAll()
            }
            // One actor must not change voice half way through an episode.
            todo.groupBy { shots[it].speaker }.values.forEach { l -> if (l.any { out[it] == null }) l.forEach { out[it] = null } }
        }
        val rest = todo.filter { out[it] == null }
        if (rest.isNotEmpty() && withTimeoutOrNull(6_000) { ready.await() } == true) for (i in rest) out[i] = device(show, shots[i])
        out.toList()
    }

    private suspend fun device(show: Show, s: Shot): File? {
        val t = tts ?: return null
        val (g, slot) = part(show, s.speaker)
        val pool = english(t, g)
        val voice = pool.getOrNull(if (pool.isEmpty()) 0 else (slot + show.pack) % pool.size)
        val pitch = (if (voice == null || genderOf(voice) == null) (if (g == 'm') 0.78f else 1.12f) else 1f) * when (slot) { 1 -> 0.97f; 2 -> 0.9f; 3 -> 0.94f; else -> 1f }
        val rate = when (s.mood) { Mood.HIT -> 1.12f; Mood.SOFT, Mood.SAD -> 0.9f; else -> 1f }
        val f = File(dir, "d" + Integer.toHexString("${voice?.name}|$pitch|$rate|${s.line}".hashCode()) + s.line.length + ".wav")
        if (f.exists() && f.length() > 100) return f
        voice?.let { t.voice = it }; t.setPitch(pitch); t.setSpeechRate(rate)
        val done = CompletableDeferred<Boolean>(); waiting[f.name] = done
        if (t.synthesizeToFile(s.line, Bundle(), f, f.name) != TextToSpeech.SUCCESS) return null
        val ok = withTimeoutOrNull(10_000) { done.await() } == true
        if (!ok) f.delete()
        return f.takeIf { ok && it.length() > 100 }
    }

    /** Gender and a slot number, so that the people in one show sound different from each other. */
    private fun part(show: Show, speaker: String?): Pair<Char, Int> = when (speaker) {
        null -> (if (show.hero.gender == 'f') 'm' else 'f') to 3
        show.hero.name -> show.hero.gender to 0
        show.love.name -> show.love.gender to 1
        show.villain.name -> show.villain.gender to 2
        else -> (if (speaker.hashCode() % 2 == 0) 'f' else 'm') to 4
    }

    private var sorted: List<Voice>? = null
    private fun english(t: TextToSpeech, g: Char): List<Voice> {
        val all = sorted ?: (runCatching { t.voices }.getOrNull().orEmpty().filter {
            it.locale.language == "en" && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }.sortedWith(compareBy({ it.locale.country !in setOf("US", "GB") }, { it.name }))).also { sorted = it }
        return all.filter { genderOf(it) == g }
    }

    private fun genderOf(v: Voice): Char? {
        val id = Regex("-x-([a-z]{3})").find(v.name)?.groupValues?.get(1) ?: return null
        return when (id) {
            "tpf", "sfg", "iob", "iog", "tpc", "gba", "gbc", "gbg", "fis", "aua", "auc", "afh", "ena", "enc" -> 'f'
            "iol", "iom", "tpd", "gbb", "gbd", "rjs", "aub", "aud", "ene", "end" -> 'm'
            else -> null
        }
    }

    private fun geminiVoice(show: Show, speaker: String?): String {
        val (g, slot) = part(show, speaker)
        val pools = if (g == 'f') listOf(listOf("Leda", "Zephyr", "Autonoe", "Aoede"), listOf("Despina", "Callirrhoe", "Achernar"), listOf("Gacrux", "Kore", "Pulcherrima"), listOf("Sulafat", "Vindemiatrix"), listOf("Laomedeia"))
        else listOf(listOf("Achird", "Zubenelgenubi", "Puck"), listOf("Algieba", "Enceladus", "Umbriel"), listOf("Algenib", "Orus", "Alnilam"), listOf("Charon", "Schedar"), listOf("Iapetus"))
        return pools[slot].let { it[show.pack % it.size] }
    }

    private fun style(s: Shot) = if (s.speaker == null) "a low, suspenseful trailer narrator" else when (s.mood) {
        Mood.HIT -> "furious and shocked"; Mood.SOFT -> "tender, almost a whisper"; Mood.SAD -> "heartbroken, holding back tears"; Mood.CALM -> "cold and controlled"; Mood.TENSE -> "tense and dramatic"
    }
}
