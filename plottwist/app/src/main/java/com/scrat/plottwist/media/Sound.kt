package com.scrat.plottwist.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.SoundPool
import com.scrat.plottwist.R
import com.scrat.plottwist.data.Mood
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import java.io.File

/** Score, stings and spoken lines. Use from the main thread. */
class Sound(private val ctx: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build()
    private val sfx = listOf(R.raw.sfx_hit, R.raw.sfx_riser, R.raw.sfx_whoosh, R.raw.sfx_heart, R.raw.sfx_choice).associateWith { pool.load(ctx, it, 1) }
    private var music: MediaPlayer? = null
    private var track = 0
    private var voice: MediaPlayer? = null
    private var level = 0f
    var musicOn = true

    fun play(id: Int, vol: Float = .7f) { if (musicOn) sfx[id]?.let { pool.play(it, vol, vol, 1, 0, 1f) } }

    suspend fun score(mood: Mood, n: Int) {
        val want = when (mood) { Mood.SOFT -> R.raw.music_love; Mood.SAD -> R.raw.music_sad; Mood.CALM -> R.raw.music_mystery; Mood.HIT -> if (n >= 7) R.raw.music_epic else R.raw.music_tense; Mood.TENSE -> if (track != 0) track else R.raw.music_mystery }
        if (!musicOn || want == track) return
        repeat(6) { duck(level * .6f); delay(40) }
        music?.release(); track = want
        music = MediaPlayer.create(ctx, want)?.apply { isLooping = true; setVolume(.22f, .22f); start() }
        level = .22f
    }

    private fun duck(v: Float) { level = v; music?.setVolume(v, v) }

    /** Plays a line and returns when it ends. */
    suspend fun speak(f: File) {
        val done = CompletableDeferred<Unit>()
        val p = MediaPlayer()
        try {
            p.setDataSource(f.path); p.prepare(); p.setOnCompletionListener { done.complete(Unit) }; p.setOnErrorListener { _, _, _ -> done.complete(Unit); true }
            voice = p; duck(.12f); p.start(); done.await()
        } catch (e: java.io.IOException) { delay(1500) } finally { voice = null; duck(.22f); p.release() }
    }

    fun pause() { music?.takeIf { it.isPlaying }?.pause(); voice?.takeIf { it.isPlaying }?.pause() }
    fun resume() { if (musicOn) music?.start(); voice?.start() }
    fun stopMusic() { music?.release(); music = null; track = 0 }
    fun close() { stopMusic(); pool.release() }

    companion object {
        fun millis(f: File): Long = MediaMetadataRetriever().let { r -> try { r.setDataSource(f.path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0 } catch (e: RuntimeException) { 0 } finally { r.release() } }
    }
}
