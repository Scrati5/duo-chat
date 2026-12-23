package com.scrat.plottwist.live

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

/** The parts that let an actor answer live: a voice, a moving mouth, and for phones without a built-in model, a mind. Downloaded once, then used offline. */
object Kit {
    enum class Piece(val file: String, val url: String, val mb: Int) {
        VOICE("pocket", "https://github.com/Scrati5/duo-chat/releases/download/plottwist-models/pocket.zip", 104),
        MOUTH("mouth.onnx", "https://github.com/Scrati5/duo-chat/releases/download/plottwist-models/mouth.onnx", 102),
        MIND("mind.litertlm", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm", 2366),
        BIG_MIND("bigmind.litertlm", "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm", 3325),
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var job: Job? = null
    private val _progress = MutableStateFlow<Float?>(null)
    /** 0 to 1 while something is downloading. */
    val progress = _progress.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun file(c: Context, p: Piece) = File(File(c.filesDir, "kit"), p.file)
    fun has(c: Context, p: Piece) = file(c, p).exists()
    /** The mind that is on this phone. */
    fun mind(c: Context) = listOf(Piece.BIG_MIND, Piece.MIND).firstOrNull { has(c, it) }
    /** The mind that suits this phone. The bigger one answers far better, and needs a phone with a lot of memory. */
    fun bestMind(c: Context): Piece {
        val m = android.app.ActivityManager.MemoryInfo(); c.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(m)
        return if (m.totalMem > 9_500_000_000) Piece.BIG_MIND else Piece.MIND
    }
    fun ready(c: Context) = has(c, Piece.VOICE) && has(c, Piece.MOUTH)

    fun start(c: Context, pieces: List<Piece>) {
        if (job?.isActive == true) return
        val ctx = c.applicationContext
        job = scope.launch {
            val todo = pieces.filter { !has(ctx, it) }; val total = todo.sumOf { it.mb }.coerceAtLeast(1); var before = 0
            _error.value = null; _progress.value = 0f
            try {
                for (p in todo) { fetch(ctx, p) { mb -> _progress.value = ((before + mb) / total).coerceAtMost(.99f) }; before += p.mb; Log.i("PTTEST", "kit ${p.name} ready") }
            } catch (e: IOException) { Log.i("PTTEST", "kit failed $e"); _error.value = if ("ENOSPC" in e.toString()) "There is not enough free space on this phone." else "The download stopped. It continues from the same place when you try again." } finally { _progress.value = null }
        }
    }
    fun stop() { job?.cancel() }
    suspend fun join() { job?.join() }

    /** Continues a half-finished download instead of starting over. */
    private suspend fun fetch(c: Context, p: Piece, tick: (Float) -> Unit) = lock.withLock {
        val dest = file(c, p); dest.parentFile!!.mkdirs(); val part = File(dest.path + ".part")
        val con = URL(p.url).openConnection() as HttpURLConnection
        con.connectTimeout = 15_000; con.readTimeout = 30_000
        val have = part.length(); if (have > 0) con.setRequestProperty("Range", "bytes=$have-")
        val code = con.responseCode
        if (code != 416) {
            if (code !in 200..299) throw IOException("http $code")
            var n = if (code == 206) have else 0L; val want = n + con.contentLengthLong
            con.inputStream.use { i -> java.io.FileOutputStream(part, code == 206).use { o ->
                val b = ByteArray(1 shl 16)
                while (true) { currentCoroutineContext().ensureActive(); val r = i.read(b); if (r < 0) break; o.write(b, 0, r); n += r; tick(n / 1048576f) }
            } }
            if (n < want) throw IOException("short download")
        }
        if (p.url.endsWith(".zip")) {
            val tmp = File(dest.path + ".tmp"); tmp.deleteRecursively(); tmp.mkdirs()
            try { ZipFile(part).use { z -> for (e in z.entries()) z.getInputStream(e).use { i -> File(tmp, File(e.name).name).outputStream().use { i.copyTo(it) } } } }
            catch (e: java.util.zip.ZipException) { part.delete(); throw e }
            tmp.renameTo(dest); part.delete()
        } else part.renameTo(dest)
    }
}
