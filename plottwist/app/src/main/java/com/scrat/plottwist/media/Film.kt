package com.scrat.plottwist.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.core.graphics.scale
import com.scrat.plottwist.data.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The free allowance is used up until later. */
class FilmLimit(val detail: String) : IOException("The free filming allowance is used up for now.") {
    /** How long the server says to wait, in milliseconds, when it says so. */
    val wait: Long? = Regex("again in (\\d+):(\\d+):(\\d+)").find(detail)?.destructured?.let { (h, m, s) -> ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000 }
}

/**
 * Films a brand-new scene from the viewer's words on a free public video server (Hugging Face Spaces running LTX-2.5).
 * No account is needed for a few scenes a day. A free account's token raises the allowance.
 */
object Film {
    private const val W = 512
    private const val H = 896
    private const val SECONDS = 5

    // Both run the same model. The first reserves less time per scene, so the free allowance gives three scenes instead of two.
    private class Server(val host: String, val call: String)

    private val servers = listOf(Server("https://upsampler-ltx-2-5.hf.space", "generate_video"), Server("https://lightricks-ltx-2-5.hf.space", "run"))

    private fun dir(c: Context) = File(c.filesDir, "films").apply { mkdirs() }

    /** Where the scene typed at the end of episode [n] is kept, so that rewatching shows the same footage. */
    fun file(c: Context, show: Show, seed: Int, n: Int, typed: String) = File(dir(c), "${show.id}_${seed}_${n}_${Integer.toHexString(typed.trim().hashCode())}.mp4")

    /** The same for what the viewer did in an original. [step] counts the viewer's deeds, so that the same words later make new footage. */
    fun file(c: Context, o: Original, step: Int, typed: String) = File(dir(c), "o${o.id}_${step}_${Integer.toHexString(typed.trim().hashCode())}.mp4")

    suspend fun shoot(c: Context, show: Show, typed: String, token: String, out: File) = shoot(c, Scene.prompt(show, typed), typed, token, out) { Packs.still(c, show, Scene.from(show, typed)) }

    /** Films [typed] in an original, seen through the viewer's eyes, from the picture of [who] that is on screen. */
    suspend fun shoot(c: Context, o: Original, who: Char, look: String, typed: String, token: String, out: File) = shoot(c, Scene.seen(o, who, typed), typed, token, out) {
        val r = MediaMetadataRetriever(); try { r.setDataSource(Reels.listening(c, o, who, look).path); r.getFrameAtTime(0) } catch (e: RuntimeException) { null } finally { r.release() }
    }

    private suspend fun shoot(c: Context, prompt: String, typed: String, token: String, out: File, picture: () -> Bitmap?) = withContext(Dispatchers.IO) {
        if (out.exists()) return@withContext
        val still = picture() ?: throw IOException("no picture of the cast yet")
        val jpg = jpeg(still); val began = System.currentTimeMillis()
        var limit: FilmLimit? = null; var failed: IOException? = null
        // A crashed worker is common enough on a shared server that the best one gets a second try.
        for ((i, s) in (listOf(servers[0]) + servers).withIndex()) {
            if (i == 1 && limit != null) continue
            try {
                val tmp = File(out.path + ".part"); film(s, prompt, jpg, token, tmp)
                if (seconds(tmp) <= 0f) throw IOException("the clip was empty")
                tmp.renameTo(out); tidy(c)
                Log.i("PTTEST", "filmed '$typed' in ${(System.currentTimeMillis() - began) / 1000}s on ${s.host}, ${out.length()} bytes")
                return@withContext
            } catch (e: FilmLimit) { Log.i("PTTEST", "film limit reached on ${s.host}: ${e.detail}"); if (limit == null) limit = e } // the next server may ask for less time
            catch (e: IOException) { ensureActive(); Log.i("PTTEST", "film failed on ${s.host}: $e"); failed = e }
            catch (e: org.json.JSONException) { Log.i("PTTEST", "film answer unreadable on ${s.host}: $e"); failed = IOException(e) }
        }
        // A failure may work next time, so the wait only starts when every server is out of free time.
        throw failed ?: limit ?: IOException("no video server")
    }

    fun seconds(f: File): Float {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(f.path); (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000f } catch (e: RuntimeException) { 0f } finally { r.release() }
    }

    private suspend fun film(s: Server, prompt: String, jpg: ByteArray, token: String, out: File) {
        val mark = "----plottwist${System.nanoTime()}"
        val up = open("${s.host}/gradio_api/upload", token, 30_000).run {
            requestMethod = "POST"; doOutput = true; setRequestProperty("Content-Type", "multipart/form-data; boundary=$mark")
            outputStream.use { it.write("--$mark\r\nContent-Disposition: form-data; name=\"files\"; filename=\"cast.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray()); it.write(jpg); it.write("\r\n--$mark--\r\n".toByteArray()) }
            JSONArray(text(this)).getString(0)
        }
        val image = JSONObject().put("path", up).put("meta", JSONObject().put("_type", "gradio.FileData"))
        // prompt, picture, height, width, seconds, seed, decoder, automatic length, random seed, let the server expand the prompt
        val args = JSONArray().put(prompt).put(image).put(H).put(W).put(SECONDS).put(42).put("conv").put(false).put(true).put(true)
        val id = open("${s.host}/gradio_api/call/${s.call}", token, 30_000).run {
            requestMethod = "POST"; doOutput = true; setRequestProperty("Content-Type", "application/json")
            outputStream.use { it.write(JSONObject().put("data", args).toString().toByteArray()) }
            JSONObject(text(this)).getString("event_id")
        }
        val url = result(open("${s.host}/gradio_api/call/${s.call}/$id", token, 45_000))
        val c = open(url, token, 45_000)
        if (c.responseCode != 200) throw IOException("clip download ${c.responseCode}")
        c.inputStream.use { i -> out.outputStream().use { i.copyTo(it) } }
    }

    /** Follows the server's progress events until the clip is ready. Heartbeats arrive every 15 seconds. */
    private suspend fun result(c: HttpURLConnection): String = coroutineScope {
        // Closing the connection is what stops a blocking read when the viewer skips the wait.
        val stop = launch { try { awaitCancellation() } finally { c.disconnect() } }
        try {
            if (c.responseCode != 200) throw IOException("queue ${c.responseCode}")
            var kind = ""
            c.inputStream.bufferedReader().useLines { lines ->
                for (l in lines) {
                    ensureActive()
                    if (l.startsWith("event:")) kind = l.drop(6).trim()
                    else if (l.startsWith("data:")) when (kind) {
                        "complete" -> return@coroutineScope JSONArray(l.drop(5).trim()).getJSONObject(0).let { it.optJSONObject("video") ?: it }.getString("url")
                        "error" -> {
                            val m = l.drop(5).trim()
                            if (Regex("runs limit|quota", RegexOption.IGNORE_CASE).containsMatchIn(m)) throw FilmLimit(m.take(300))
                            throw IOException(m.take(300))
                        }
                    }
                }
            }
            throw IOException("the server stopped answering")
        } finally { stop.cancel() }
    }

    private fun open(url: String, token: String, timeout: Int) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = timeout
        if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
    }

    private fun text(c: HttpURLConnection): String {
        if (c.responseCode !in 200..299) throw IOException("server ${c.responseCode}: " + (c.errorStream?.bufferedReader()?.use { it.readText() } ?: "").take(200))
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    private fun jpeg(b: Bitmap): ByteArray {
        val r = W.toFloat() / H; val w = minOf(b.width, (b.height * r).toInt()); val h = minOf(b.height, (w / r).toInt())
        val cut = Bitmap.createBitmap(b, (b.width - w) / 2, 0, w, h).scale(W, H)
        return ByteArrayOutputStream().also { cut.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    }

    /** Keeps the newest hundred scenes, about 100 MB. */
    private fun tidy(c: Context) { dir(c).listFiles()?.sortedByDescending { it.lastModified() }?.drop(100)?.forEach { it.delete() } }
}
