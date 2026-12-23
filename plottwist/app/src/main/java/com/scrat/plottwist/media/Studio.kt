package com.scrat.plottwist.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.scrat.plottwist.Repo
import com.scrat.plottwist.ai.Gemini
import com.scrat.plottwist.ai.Writer
import com.scrat.plottwist.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Films key shots live with the video model, inside the viewer's daily budget. */
object Studio {
    class Result(val clips: Map<Int, File>, val note: String?)

    private fun file(c: Context, show: Show, s: Shot, hd: Boolean) =
        File(File(c.filesDir, "film").apply { mkdirs() }, "${show.id}_" + Integer.toHexString("${s.line}|${s.action}|${s.visual}|$hd".hashCode()) + ".mp4")

    /** Shots filmed earlier are free to watch again. */
    fun existing(c: Context, show: Show, e: Episode): Map<Int, File> =
        e.shots.indices.mapNotNull { i -> listOf(true, false).map { file(c, show, e.shots[i], it) }.firstOrNull { it.exists() }?.let { i to it } }.toMap()

    fun estimate(e: Episode, s: Settings): Double = Writer.keyShots(e, s.liveShots).sumOf { Writer.seconds(e.shots[it]) } * s.ratePerSecond

    suspend fun film(c: Context, show: Show, e: Episode, s: Settings, progress: (String) -> Unit): Result = coroutineScope {
        val have = existing(c, show, e).toMutableMap()
        val todo = Writer.keyShots(e, s.liveShots).filter { it !in have }
        if (todo.isEmpty()) return@coroutineScope Result(have, null)
        var left = s.budget - s.spentOn(Repo.today())
        val go = todo.filter { i -> val cost = Writer.seconds(e.shots[i]) * s.ratePerSecond; (cost <= left).also { if (it) left -= cost } }
        if (go.isEmpty()) return@coroutineScope Result(have, "Today's live video budget is used up, so this episode uses the show's own footage.")
        val done = AtomicInteger(); var note: String? = null
        progress("Filming your scene, 0 of ${go.size} shots")
        val gate = Semaphore(3)
        go.map { i -> launch(Dispatchers.IO) { gate.withPermit {
            val shot = e.shots[i]; val sec = Writer.seconds(shot); val out = file(c, show, shot, s.hd); val tmp = File(out.path + ".part")
            try {
                runInterruptible { Gemini(s.key).film(Writer.filmPrompt(show, shot, sec), jpeg(Packs.stillFile(c, show, shot.visual)), sec, s.hd, tmp) }
                Repo.spend(sec * s.ratePerSecond)
                if (tmp.length() > 1000 && tmp.renameTo(out)) synchronized(have) { have[i] = out }
            } catch (x: CancellationException) { throw x } catch (x: Exception) { Log.i("PTTEST", "film: ${x.message}"); note = x.message ?: "A shot could not be filmed." } finally { tmp.delete() }
            withContext(Dispatchers.Main) { progress("Filming your scene, ${done.incrementAndGet()} of ${go.size} shots") }
        } } }.joinAll()
        Result(have.toMap(), note)
    }

    private fun jpeg(f: File?): ByteArray? {
        val b = f?.let { BitmapFactory.decodeFile(it.path) } ?: return null
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    }
}
