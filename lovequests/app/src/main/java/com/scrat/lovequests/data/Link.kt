package com.scrat.lovequests.data

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A link code (any 4+ letters/digits, e.g. 4421) -> relay topic + AES-256 key, both stretched with PBKDF2.
 * The relay (ntfy.sh, free, no account) only sees encrypted blobs; the code never leaves the phones.
 */
class LinkKey private constructor(val code: String) {
    private val derived: ByteArray = run {
        val spec = PBEKeySpec(code.toCharArray(), "lovequests-link-v1".toByteArray(), 60_000, 384)
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
    private val key = SecretKeySpec(derived.copyOfRange(0, 32), "AES")
    val topic: String = "lvq_" + derived.copyOfRange(32, 48).joinToString("") { "%02x".format(it) }

    fun seal(plain: String): String {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return Base64.getEncoder().encodeToString(iv + c.doFinal(gzip(plain.toByteArray())))
    }

    fun open(blob: String): String? = try {
        val raw = Base64.getDecoder().decode(blob.trim())
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 0, 12)) }
        String(gunzip(c.doFinal(raw, 12, raw.size - 12)))
    } catch (e: Exception) { null }

    companion object {
        private val rnd = SecureRandom()
        private val cache = HashMap<String, LinkKey>()
        fun normalize(input: String) = input.uppercase().filter { it.isLetterOrDigit() }
        fun valid(input: String) = normalize(input).length in 4..32

        @Synchronized fun of(input: String): LinkKey? {
            val c = normalize(input)
            if (c.length !in 4..32) return null
            return cache.getOrPut(c) { LinkKey(c) }
        }

        private fun gzip(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
        private fun gunzip(b: ByteArray) = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
    }
}

data class RelayMessage(val id: String, val time: Long, val body: String)

/** Minimal ntfy.sh client. Messages are cached ~12 h on the free server. */
object Relay {
    var base = "https://ntfy.sh"
    private const val UA = "LoveQuests-Android"

    fun publish(topic: String, body: String) {
        val c = URL("$base/$topic").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Cache", "yes")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        c.disconnect()
        if (code !in 200..299) throw java.io.IOException("relay publish HTTP $code")
    }

    fun poll(topic: String, since: String): List<RelayMessage> {
        val c = URL("$base/$topic/json?poll=1&since=$since").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", UA)
        val out = c.inputStream.bufferedReader().useLines { lines -> lines.mapNotNull { parse(it) }.toList() }
        c.disconnect()
        return out
    }

    /** Blocks, calling [onMessage] for each message, until the connection drops or [stop] returns true. */
    fun stream(topic: String, since: String, stop: () -> Boolean, onMessage: (RelayMessage) -> Unit) {
        val c = URL("$base/$topic/json?since=$since").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 90_000
        c.setRequestProperty("User-Agent", UA)
        try {
            c.inputStream.bufferedReader().use { r ->
                while (!stop()) {
                    val line = r.readLine() ?: break
                    parse(line)?.let(onMessage)
                }
            }
        } finally { c.disconnect() }
    }

    fun parse(line: String): RelayMessage? = try {
        val j = JSONObject(line)
        if (j.optString("event") == "message") RelayMessage(j.getString("id"), j.optLong("time"), j.optString("message")) else null
    } catch (e: Exception) { null }
}

/** Pure merge rules, shared by the app and tests. */
object LinkMerge {
    /** Newest edit wins per note key. Returns null when nothing changed. */
    fun mergeNotes(s: AppState, incoming: Map<String, Pair<String, Long>>): AppState? {
        var notes = s.notes; var u = s.notesU; var changed = false
        for ((k, v) in incoming) {
            if (v.second > (u[k] ?: 0L)) { notes = notes + (k to v.first); u = u + (k to v.second); changed = true }
        }
        return if (changed) s.copy(notes = notes, notesU = u) else null
    }

    fun notesJson(s: AppState, keys: Collection<String> = s.notes.keys): JSONObject = JSONObject().apply {
        for (k in keys) { val v = s.notes[k] ?: continue; put(k, org.json.JSONArray().put(v.take(1500)).put(s.notesU[k] ?: 0L)) }
    }

    fun parseNotes(o: JSONObject): Map<String, Pair<String, Long>> =
        o.keys().asSequence().mapNotNull { k -> o.optJSONArray(k)?.let { k to (it.optString(0) to it.optLong(1)) } }.toMap()
}
