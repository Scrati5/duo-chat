package com.scrat.plottwist.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Log
import com.scrat.plottwist.data.Original
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** The finished film of the originals: one pack for the cast, and one for each episode, fetched as the story needs them. */
object Reels {
    private const val BASE = "https://github.com/Scrati5/duo-chat/releases/download/plottwist-originals"
    private val names = Regex("[A-Za-z0-9_]+\\.(mp4|webp|wav|json)")
    private val lock = Mutex()
    private fun dir(c: Context, name: String) = File(c.filesDir, "$FOLDER/$name")
    /** Goes up when the films are cut again, so that phones fetch the new ones. */
    private const val FOLDER = "reels3"
    private fun has(c: Context, name: String) = File(dir(c, name), "done").exists()

    /** Removes films from before the last new cut. */
    fun tidy(c: Context) { c.filesDir.listFiles()?.filter { it.name.startsWith("reels") && it.name != FOLDER }?.forEach { it.deleteRecursively() } }

    fun cast(o: Original) = "o${o.id}"
    fun part(o: Original, n: Int) = "o${o.id}_$n"
    fun ready(c: Context, o: Original, n: Int) = has(c, cast(o)) && has(c, part(o, n))

    suspend fun fetch(c: Context, name: String): Boolean = withContext(Dispatchers.IO) { lock.withLock {
        if (has(c, name)) return@withLock true
        try {
            val con = URL("$BASE/$name.zip").openConnection() as HttpURLConnection; con.connectTimeout = 12_000; con.readTimeout = 25_000
            if (con.responseCode != 200) { Log.i("PTTEST", "$name http ${con.responseCode}"); return@withLock false }
            val d = dir(c, name).apply { mkdirs() }
            ZipInputStream(con.inputStream.buffered()).use { z -> while (true) { val e = z.nextEntry ?: break; if (names.matches(e.name)) File(d, e.name).outputStream().use { z.copyTo(it) } } }
            File(d, "done").writeText("1"); Log.i("PTTEST", "$name ready"); true
        } catch (e: java.io.IOException) { Log.i("PTTEST", "$name failed $e"); false }
    } }

    fun line(c: Context, o: Original, l: Original.Line) = File(dir(c, part(o, l.id.substringBefore('_').toInt())), "${l.id}.mp4")
    fun acts(o: Original) = "o${o.id}_acts"
    /** How the actor reacts to one of the common deeds, filmed ahead. */
    fun act(c: Context, o: Original, who: Char, act: String?): File? = act?.let { File(dir(c, acts(o)), "${who}_act_$it.mp4") }?.takeIf { it.exists() }
    /** The look with a face at work under closed lips, made for new words to be put on. */
    fun speaking(c: Context, o: Original, who: Char, look: String) = "${look}talk".takeIf { listening(c, o, who, it).exists() } ?: look
    /** The actor listening, looking at the viewer. It loops without a jump. */
    fun listening(c: Context, o: Original, who: Char, look: String) = File(dir(c, cast(o)), "${who}_$look.mp4")
    fun voice(c: Context, o: Original, who: Char) = File(dir(c, cast(o)), "$who.wav")
    fun portrait(c: Context, o: Original, who: Char): Bitmap? = BitmapFactory.decodeFile(File(dir(c, cast(o)), "$who.webp").path)
    fun openMouth(c: Context, o: Original, who: Char): IntArray = BitmapFactory.decodeFile(File(dir(c, cast(o)), "${who}_open.webp").path).let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }
    fun poster(c: Context, id: String): Bitmap? = runCatching { c.assets.open("originals/$id.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()

    fun faces(c: Context, o: Original, who: Char, look: String): List<Rect> {
        val a = JSONObject(File(dir(c, cast(o)), "boxes.json").readText()).getJSONArray("${who}_$look")
        return List(a.length()) { i -> a.getJSONArray(i).let { Rect(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)) } }
    }

    fun look(mood: String) = when (mood) { "soft", "warm", "smile", "laugh" -> "warm"; "cold", "angry", "shout" -> "dark"; "sad", "broken", "scared", "shock" -> "sad"; else -> "calm" }
}
