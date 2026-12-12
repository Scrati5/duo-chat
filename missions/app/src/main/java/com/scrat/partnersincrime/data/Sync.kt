package com.scrat.partnersincrime.data

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pairing code -> relay topic + AES-256 key. The relay (ntfy.sh, free, no account) only ever sees
 * encrypted blobs on a topic name derived from the code; the code itself never leaves the phones.
 */
class CrewCode private constructor(val code: String) {
    val topic: String = "pic_" + sha("topic:$code").take(16).joinToString("") { "%02x".format(it) }
    private val key = SecretKeySpec(sha("key:$code"), "AES")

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
        private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789" // no 0/O/1/I/L

        fun generate(): CrewCode = CrewCode((1..16).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString(""))

        /** Accepts any spacing/dashes/case. Null if it isn't 16 code characters. */
        fun parse(input: String): CrewCode? {
            val up = input.uppercase()
            val grouped = Regex("[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}").find(up)?.value
            val c = (grouped ?: up).filter { it.isLetterOrDigit() }
            return if (c.length == 16 && c.all { it in ALPHABET }) CrewCode(c) else null
        }

        fun pretty(code: String) = code.chunked(4).joinToString("-")

        private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        private fun gzip(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
        private fun gunzip(b: ByteArray) = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
    }
}

data class RelayMessage(val id: String, val time: Long, val body: String)

/** Minimal ntfy.sh client: publish, poll and stream. */
object Relay {
    var base = "https://ntfy.sh"
    private const val UA = "PartnersInCrime-Android"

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

    /** Everything cached on the topic after [since] (a message id, or "all"). */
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
        c.connectTimeout = 10_000; c.readTimeout = 90_000 // ntfy sends keepalives every ~45 s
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

    private fun parse(line: String): RelayMessage? = try {
        val j = JSONObject(line)
        if (j.optString("event") == "message") RelayMessage(j.getString("id"), j.optLong("time"), j.optString("message")) else null
    } catch (e: Exception) { null }
}
