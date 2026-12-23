package com.scrat.plottwist.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.scrat.plottwist.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** The pre-made AI footage. Each show has a small pack of clips and stills that is downloaded when it is first opened. */
object Packs {
    private const val BASE = "https://github.com/Scrati5/duo-chat/releases/download/plottwist-media"
    private val names = Regex("(hero|love|villain|two|a|b|clue)(_(hit|soft|sad))?\\.(mp4|webp)")
    private val lock = Mutex()
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount }

    private fun dir(c: Context, pack: Int) = File(c.filesDir, "packs/$pack")
    fun ready(c: Context, pack: Int) = File(dir(c, pack), "done").exists()

    /** True when the show has everything that has been published for it so far. */
    private fun complete(c: Context, pack: Int) = ready(c, pack) && File(dir(c, pack), "clips").exists() && File(dir(c, pack), "moods").exists()

    /** Downloads the stills, and the video clips too once they are published. False only when there is nothing to show. */
    suspend fun fetch(c: Context, pack: Int): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!ready(c, pack) && !download(c, pack, "$pack.zip", "done")) return@withLock false
            if (!File(dir(c, pack), "clips").exists()) download(c, pack, "v$pack.zip", "clips")
            if (!File(dir(c, pack), "moods").exists()) download(c, pack, "m$pack.zip", "moods")
            true
        }
    }

    fun missing(c: Context, show: Show) = packsOf(show).filter { !complete(c, it) }

    private fun download(c: Context, pack: Int, name: String, marker: String): Boolean = try {
        val d = dir(c, pack).apply { mkdirs() }
        val con = URL("$BASE/$name").openConnection() as HttpURLConnection
        con.connectTimeout = 12_000; con.readTimeout = 25_000
        if (con.responseCode != 200) { Log.i("PTTEST", "$name http ${con.responseCode}"); false } else {
            ZipInputStream(con.inputStream.buffered()).use { z ->
                while (true) { val e = z.nextEntry ?: break; if (names.matches(e.name)) File(d, e.name).outputStream().use { z.copyTo(it) } }
            }
            File(d, marker).writeText("1"); Log.i("PTTEST", "$name ready, ${d.list()?.size} files"); true
        }
    } catch (e: java.io.IOException) { Log.i("PTTEST", "$name failed $e"); false }

    /** Which files can illustrate a shot, best first. */
    private fun sources(show: Show, v: Visual): List<Pair<Int, String>> = when (v) {
        Visual.HERO -> show.face(Role.HERO).let { listOf(it.pack to it.role.file) }
        Visual.LOVE -> show.face(Role.LOVE).let { listOf(it.pack to it.role.file) }
        Visual.VILLAIN -> show.face(Role.VILLAIN).let { listOf(it.pack to it.role.file) }
        Visual.TWO -> if (show.hasTwoShot) listOf(show.pack to "two", show.pack to "love") else show.face(Role.LOVE).let { listOf(it.pack to it.role.file) }
        Visual.PLACE_A -> listOf(show.pack to "a", show.pack to "b")
        Visual.PLACE_B -> listOf(show.pack to "b", show.pack to "a")
        Visual.CLUE -> listOf(show.pack to "clue", show.pack to "b", show.pack to "a")
    }

    fun packsOf(show: Show): Set<Int> = Visual.entries.flatMap { sources(show, it) }.map { it.first }.toSet()

    /** The take that fits the moment: shouting, tender or in tears when there is one, the plain take otherwise. */
    fun clip(c: Context, show: Show, v: Visual, mood: Mood): File? {
        val take = when (mood) { Mood.HIT -> listOf("_hit", ""); Mood.SOFT -> listOf("_soft", ""); Mood.SAD -> listOf("_sad", "_soft", ""); else -> listOf("") }
        return sources(show, v).flatMap { (p, n) -> take.map { File(dir(c, p), "$n$it.mp4") } }.firstOrNull { it.exists() }
    }

    fun still(c: Context, show: Show, v: Visual): Bitmap? {
        for ((p, n) in sources(show, v)) file(File(dir(c, p), "$n.webp"))?.let { return it }
        val role = when (v) { Visual.HERO -> Role.HERO; Visual.LOVE -> Role.LOVE; Visual.VILLAIN -> Role.VILLAIN; else -> null }
        return (role?.let { face(c, show.face(it)) }) ?: poster(c, show.pack)
    }

    private fun file(f: File): Bitmap? = cache.get(f.path) ?: if (!f.exists()) null else BitmapFactory.decodeFile(f.path)?.also { cache.put(f.path, it) }

    private fun asset(c: Context, name: String): Bitmap? = cache.get(name) ?: runCatching { c.assets.open(name).use { BitmapFactory.decodeStream(it) } }.getOrNull()?.also { cache.put(name, it) }

    fun poster(c: Context, pack: Int) = asset(c, "posters/$pack.webp")
    fun face(c: Context, f: FaceRef) = asset(c, "faces/${f.pack}_${f.role.file}.webp")
}
