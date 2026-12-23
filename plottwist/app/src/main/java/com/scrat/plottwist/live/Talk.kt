package com.scrat.plottwist.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.scrat.plottwist.data.Original
import com.scrat.plottwist.media.Reels
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Films an actor saying something new, right now: their voice, their face, and a mouth that forms the words. */
class Talk(private val ctx: Context, private val o: Original) : AutoCloseable {
    /** What to draw at this moment. */
    class Picture(val frame: Bitmap, val patch: Bitmap?, val box: Rect)

    var picture by mutableStateOf<Picture?>(null); private set
    private var speech: Speech? = null
    private var mouth: Mouth? = null
    private val voices = HashMap<Char, Speech.Voice>()
    private val opens = HashMap<Char, IntArray>()
    private var takeKey = ""; private var take: Take? = null
    private class Take(val frames: List<Bitmap>, val boxes: List<Rect>) {
        private val loop = maxOf(1, frames.size * 2 - 2)
        /** The take runs there and back again, like the clip that it came from. */
        fun at(i: Int) = (i % loop).let { if (it < frames.size) it else loop - it }
    }

    suspend fun open() = withContext(Dispatchers.Default) {
        if (speech == null) speech = Speech(Kit.file(ctx, Kit.Piece.VOICE)); if (mouth == null) mouth = Mouth(Kit.file(ctx, Kit.Piece.MOUTH))
    }

    private fun take(who: Char, look: String): Take {
        take?.takeIf { takeKey == "$who$look" }?.let { return it }
        val boxes = Reels.faces(ctx, o, who, look); val n = boxes.size / 2 + 1; val m = MediaMetadataRetriever()
        try {
            m.setDataSource(Reels.listening(ctx, o, who, look).path)
            // A few pictures at a time, made a little smaller, so that a whole take fits in memory.
            val f = ArrayList<Bitmap>(); var k = 1f
            fun add(b: Bitmap) { k = WIDE.toFloat() / b.width; f += Bitmap.createScaledBitmap(b, WIDE, (b.height * k).toInt(), true).let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) } }
            if (Build.VERSION.SDK_INT >= 28) for (at in 0 until n step 8) m.getFramesAtIndex(at, minOf(8, n - at)).forEach { add(it) } else m.getFrameAtTime(0)?.let { add(it) }
            return Take(f, boxes.take(f.size).map { Rect((it.left * k).toInt(), (it.top * k).toInt(), (it.right * k).toInt(), (it.bottom * k).toInt()) }).also { take = it; takeKey = "$who$look" }
        } finally { m.release() }
    }

    /** Says [text]. [begin] runs at the moment the actor starts to speak, with the length in milliseconds. */
    suspend fun say(who: Char, look: String, text: String, begin: suspend (Long) -> Unit) = coroutineScope {
        open(); val t0 = System.currentTimeMillis()
        // The lines of a smile around a talking mouth look wrong, so warm words are spoken with a calm face, as in the filmed scenes.
        val shot = async(Dispatchers.Default) { take(who, Reels.speaking(ctx, o, who, if (look == "warm") "calm" else look)) }
        val voice = withContext(Dispatchers.Default) {
            val like = voices.getOrPut(who) { Speech.read(Reels.voice(ctx, o, who)) }; val v = speech!!.say(text, like); val pad = v.rate / 4
            Speech.Voice(FloatArray(v.pcm.size + pad * 2) { i -> v.pcm.getOrElse(i - pad) { 0f } }, v.rate)
        }
        val t1 = System.currentTimeMillis(); val mel = withContext(Dispatchers.Default) { Mel.of(Mel.resample(voice.pcm, voice.rate, Mel.RATE)) }
        val film = shot.await(); val ms = voice.pcm.size * 1000L / voice.rate; val total = (ms * FPS / 1000).toInt()
        val open = opens.getOrPut(who) { Reels.openMouth(ctx, o, who) }; val patches = ConcurrentHashMap<Int, Bitmap>(); fun make(i: Int) { val k = film.at(i); patches[i] = mouth!!.patch(film.frames[k], film.boxes[k], mel, i * Mel.PER_SECOND / FPS - LEAD, open) }
        val each = withContext(Dispatchers.Default) { make(0); val a = System.nanoTime(); make(1); (System.nanoTime() - a) / 1e6 }
        // Slower phones redraw the mouth on every second or third picture, and start once the rest is sure to be ready in time.
        val gap = when { each < 34 -> 1; each < 80 -> 2; else -> 3 }; val need = (total / gap) * each * 1.15; val wait = (need - ms * .9).toLong().coerceAtLeast(gap * 6L)
        val work = launch(Dispatchers.Default) { for (i in 0 until total step gap) { ensureActive(); if (i > 1) make(i) } }
        delay(wait); Log.i("PTTEST", "live line ready: voice ${t1 - t0} ms, mouth ${each.toInt()} ms each, every $gap, waited $wait ms, says ${ms} ms")
        val track = track(voice)
        var late = 0; val stamp = AudioTimestamp()
        try {
            track.write(voice.pcm, 0, voice.pcm.size, AudioTrack.WRITE_BLOCKING); begin(ms); track.play(); val start = System.nanoTime(); var last = -1
            while (true) {
                // The sound card's own clock keeps the lips on the words. The wall clock takes over where there is no sound output.
                // Its timestamp says what is leaving the speaker right now, headphones included. The position alone runs ahead by the length of the buffer.
                val wall = (System.nanoTime() - start) / 1_000_000; val heard = track.playbackHeadPosition
                val at = if (track.getTimestamp(stamp) && stamp.framePosition > 0) stamp.framePosition * 1000L / voice.rate + (System.nanoTime() - stamp.nanoTime) / 1_000_000
                    else if (heard > 0) heard * 1000L / voice.rate - BUFFER_MS else if (wall > 600) wall else 0
                val i = (at.coerceAtLeast(0) * FPS / 1000).toInt(); if (i >= total || wall > ms + 1500) break
                if (i != last) {
                    last = i; val k = film.at(i); var p = i; while (p > 0 && patches[p] == null && p > i - 4) p--
                    if (patches[p] == null) late++
                    picture = Picture(film.frames[k], patches[p], film.boxes[k]); patches.keys.removeAll { it < i - 6 }
                }
                delay(8)
            }
            Log.i("PTTEST", "live line played, $late of $total pictures without a mouth")
        } finally { track.release(); work.cancel() }
    }

    /** The narrator's voice for [text], made ahead. Null when this film came without one. */
    suspend fun narrator(text: String): Speech.Voice? = withContext(Dispatchers.Default) {
        val f = Reels.voice(ctx, o, 'N'); if (!f.exists()) return@withContext null
        open(); speech!!.say(text, voices.getOrPut('N') { Speech.read(f) })
    }

    /** Plays a voice over whatever is on screen. */
    suspend fun tell(v: Speech.Voice) {
        val t = track(v)
        try { t.write(v.pcm, 0, v.pcm.size, AudioTrack.WRITE_BLOCKING); t.play(); delay(v.pcm.size * 1000L / v.rate + 250) } finally { t.release() }
    }

    private fun track(v: Speech.Voice) = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(v.rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(v.pcm.size * 4).build()

    fun clear() { picture = null }
    override fun close() { speech?.close(); mouth?.close(); speech = null; mouth = null; take = null; picture = null }
    companion object { const val FPS = 24
        /** The mouth model learned from sound that starts two pictures before the picture it draws. Without this the lips run ahead of the voice. */
        private const val LEAD = 6
        /** A usual delay between the player and the speaker, for phones that do not report theirs. */
        private const val BUFFER_MS = 60
        private const val WIDE = 512 }
}
