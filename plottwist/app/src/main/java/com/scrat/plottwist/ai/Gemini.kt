package com.scrat.plottwist.ai

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class AiError(val code: Int, message: String) : IOException(message)

/** Google's Gemini API with the viewer's own key: story text and voices, both on the free tier. Blocking, call from IO. */
class Gemini(private val key: String) {
    private val base = "https://generativelanguage.googleapis.com/v1beta"

    fun text(prompt: String, json: Boolean): String = firstWorking(TEXT_MODELS) { model ->
        val cfg = JSONObject().put("temperature", 1.0).put("maxOutputTokens", 16000)
        if (json) cfg.put("responseMimeType", "application/json")
        val r = post("$base/models/$model:generateContent", JSONObject().put("contents", contents(JSONObject().put("text", prompt))).put("generationConfig", cfg), 90_000)
        val parts = r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: throw AiError(422, "The AI declined that scene. Try different wording.")
        (0 until parts.length()).mapNotNull { parts.getJSONObject(it).takeIf { p -> !p.optBoolean("thought") }?.optString("text") }.joinToString("").ifBlank { throw AiError(422, "The AI sent back an empty scene.") }
    }

    /** Speaks one line and writes a WAV file. */
    fun speak(line: String, voice: String, style: String, out: File) {
        val b64 = firstWorking(TTS_MODELS) { model ->
            val cfg = JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))))
            fun call(styled: Boolean): JSONObject {
                val part = JSONObject().put("text", line)
                if (styled) part.put("speech_metadata", JSONObject().put("style", style))
                return post("$base/models/$model:generateContent", JSONObject().put("contents", contents(part)).put("generationConfig", cfg), 30_000)
            }
            val r = try { call(true) } catch (e: AiError) { if (e.code == 400) call(false) else throw e }
            r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optJSONObject("inlineData")?.optString("data")?.takeIf { it.isNotEmpty() }
                ?: throw AiError(422, "No audio came back")
        }
        out.writeBytes(Wav.ensure(Base64.decode(b64, Base64.DEFAULT)))
    }

    /** Cheap call that proves that the key works. */
    fun check() { val c = open("$base/models?pageSize=1", 15_000); read(c) }

    private fun contents(part: JSONObject) = JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(part)))

    private fun <T> firstWorking(models: List<String>, f: (String) -> T): T {
        var last: AiError? = null
        for (m in models) try { return f(m) } catch (e: AiError) { if (e.code !in setOf(404, 429, 500, 503)) throw e; last = e }
        throw last!!
    }

    private fun open(url: String, timeout: Int) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = timeout; setRequestProperty("x-goog-api-key", key)
    }

    private fun post(url: String, body: JSONObject, timeout: Int): JSONObject {
        val c = open(url, timeout); c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        return read(c)
    }

    private fun read(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val t = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code in 200..299) return JSONObject(t)
        val m = runCatching { JSONObject(t).getJSONObject("error").getString("message") }.getOrDefault("Error $code")
        throw AiError(code, when (code) {
            400 -> if ("API key" in m) "Google did not accept that key." else m.take(200)
            401, 403 -> "Google did not accept that key."
            429 -> "The free limit for this key is used up for now."
            else -> m.take(200)
        })
    }

    companion object {
        val TEXT_MODELS = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite")
        val TTS_MODELS = listOf("gemini-3.8-flash-lite-tts", "gemini-3.8-flash-tts")
    }
}
