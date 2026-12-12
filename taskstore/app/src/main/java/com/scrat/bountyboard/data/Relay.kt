package com.scrat.bountyboard.data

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
 * Link code -> relay topic + AES-256 key. The relay (ntfy.sh, free, no account) only ever sees encrypted
 * blobs on a topic name derived from the code; the code itself never leaves the phones.
 */
class LinkCode private constructor(val code: String) {
    val topic: String = "bnty_" + sha("topic:$code").take(16).joinToString("") { "%02x".format(it) }
    private val key = SecretKeySpec(sha("key:$code"), "AES")

    fun seal(plain: String): String = Base64.getEncoder().encodeToString(sealBytes(gzip(plain.toByteArray())))

    fun open(blob: String): String? = try {
        String(gunzip(openBytes(Base64.getDecoder().decode(blob.trim()))!!))
    } catch (e: Exception) { null }

    fun sealBytes(plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(plain)
    }

    fun openBytes(raw: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 0, 12)) }
        c.doFinal(raw, 12, raw.size - 12)
    } catch (e: Exception) { null }

    companion object {
        private val rnd = SecureRandom()
        private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789" // no 0/O/1/I/L

        fun generate(): LinkCode = LinkCode((1..16).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString(""))

        /** Accepts any spacing/dashes/case. Null if it isn't 16 code characters. */
        fun parse(input: String): LinkCode? {
            val up = input.uppercase()
            val grouped = Regex("[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}").find(up)?.value
            val c = (grouped ?: up).filter { it.isLetterOrDigit() }
            return if (c.length == 16 && c.all { it in ALPHABET }) LinkCode(c) else null
        }

        fun pretty(code: String) = code.chunked(4).joinToString("-")

        fun sha(s: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        fun hashId(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).take(10).joinToString("") { "%02x".format(it) }
        private fun gzip(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
        private fun gunzip(b: ByteArray) = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
    }
}

data class RelayMessage(val id: String, val time: Long, val body: String, val attachmentUrl: String? = null)

/** Minimal ntfy.sh client: publish text, upload a file attachment, poll and stream. */
object Relay {
    var base = "https://ntfy.sh"
    private const val UA = "BountyBoard-Android"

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

    /**
     * Uploads [file] as an ntfy attachment (kept ~3 h on the free server) with [message] as the text.
     * Throws [AttachmentRefused] when the server won't take attachments, so callers can fall back to chunks.
     */
    fun publishFile(topic: String, file: ByteArray, message: String) {
        val c = URL("$base/$topic").openConnection() as HttpURLConnection
        c.requestMethod = "PUT"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Filename", "g.bin")
        c.setRequestProperty("Message", message)
        c.setRequestProperty("Content-Type", "application/octet-stream")
        c.setFixedLengthStreamingMode(file.size)
        c.outputStream.use { it.write(file) }
        val code = c.responseCode
        val err = if (code !in 200..299) runCatching { c.errorStream?.bufferedReader()?.readText() }.getOrNull() else null
        c.disconnect()
        if (code == 400 || code == 413 || code == 401 || code == 403) throw AttachmentRefused("HTTP $code $err")
        if (code !in 200..299) throw java.io.IOException("relay upload HTTP $code")
    }

    fun download(url: String, maxBytes: Int = 4_000_000): ByteArray? {
        if (!url.startsWith("https://")) return null
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", UA)
        return try {
            if (c.responseCode !in 200..299) null
            else c.inputStream.use { ins ->
                val out = ByteArrayOutputStream(); val buf = ByteArray(16384)
                while (true) { val n = ins.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > maxBytes) return null }
                out.toByteArray()
            }
        } catch (e: Exception) { null } finally { c.disconnect() }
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

    fun parse(line: String): RelayMessage? = try {
        val j = JSONObject(line)
        if (j.optString("event") == "message")
            RelayMessage(j.getString("id"), j.optLong("time"), j.optString("message"), j.optJSONObject("attachment")?.optString("url")?.takeIf { it.isNotEmpty() })
        else null
    } catch (e: Exception) { null }
}

class AttachmentRefused(msg: String) : Exception(msg)
