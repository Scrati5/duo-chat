package com.scrat.pricescout

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Plain REST calls to the Gemini API with the user's own (free) key.
 * Used for: naming a product from a photo, reading a price-history chart, and (optionally)
 * a Google-Search-grounded sweep of Canadian stores we can't query directly.
 */
class Gemini(private val prefs: Prefs) {
    class Fail(val code: Int, msg: String) : Exception(msg)

    val enabled get() = prefs.geminiKey.isNotBlank()

    private val working = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Returns the model's text and the grounding source titles/urls (if search was used). */
    fun generate(parts: JSONArray, json: Boolean, search: Boolean = false, kind: String = "text"): Pair<String, List<Pair<String, String>>> {
        if (!enabled) throw Fail(0, "No Gemini key set (Settings)")
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                if (json && !search) put("responseMimeType", "application/json")
            })
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val configured = prefs.geminiModel
        var last: Exception? = null
        for (m in listOfNotNull(working[configured]) + Prefs.fallbacksFor(configured)) {
            val r = try {
                Net.postJson(
                    "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent",
                    body.toString(), mapOf("x-goog-api-key" to prefs.geminiKey), timeoutSec = if (search) 90 else 45,
                )
            } catch (e: Exception) { throw Fail(-1, "Network: ${e.message}") }
            if (r.code == 404) { last = Fail(404, "Model $m not found"); continue }
            if (r.code !in 200..299) throw Fail(r.code, errorText(r.code, r.body))
            working[configured] = m
            prefs.countGemini(kind)
            val root = JSONObject(r.body)
            val cand = root.optJSONArray("candidates")?.optJSONObject(0) ?: throw Fail(200, "Empty answer")
            val text = buildString {
                val ps = cand.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
                for (i in 0 until ps.length()) append(ps.optJSONObject(i)?.optString("text").orEmpty())
            }
            val sources = mutableListOf<Pair<String, String>>()
            cand.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")?.let { ch ->
                for (i in 0 until ch.length()) ch.optJSONObject(i)?.optJSONObject("web")?.let { w ->
                    sources += w.optString("title") to w.optString("uri")
                }
            }
            return text to sources
        }
        throw last ?: Fail(404, "No model")
    }

    private fun errorText(code: Int, body: String): String {
        val msg = try { JSONObject(body).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
        return when {
            code == 429 -> "Gemini free quota used up for now" + (msg?.let { " ($it)" } ?: "")
            code == 400 && body.contains("API key", true) -> "Gemini key rejected: check it in Settings"
            code == 403 -> "Gemini refused: " + (msg ?: "key not allowed")
            else -> "Gemini HTTP $code: ${msg ?: body.take(160)}"
        }
    }

    fun textPart(s: String) = JSONObject().put("text", s)
    fun imagePart(bytes: ByteArray, mime: String = "image/jpeg") =
        JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)))

    companion object {
        /** Pulls the first JSON object/array out of a model answer (handles ```json fences). */
        fun extractJson(text: String): Any? {
            val s = text.replace("```json", "").replace("```", "")
            val o = s.indexOf('{'); val a = s.indexOf('[')
            val start = listOf(o, a).filter { it >= 0 }.minOrNull() ?: return null
            val end = if (s[start] == '{') s.lastIndexOf('}') else s.lastIndexOf(']')
            if (end <= start) return null
            return try { if (s[start] == '{') JSONObject(s.substring(start, end + 1)) else JSONArray(s.substring(start, end + 1)) } catch (_: Exception) { null }
        }
    }
}
