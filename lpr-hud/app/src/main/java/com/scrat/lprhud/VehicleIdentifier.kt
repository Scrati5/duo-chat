package com.scrat.lprhud

import android.graphics.Bitmap
import android.util.Base64
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Make / model / generation identification through the Claude API.
 * Only runs when the user has entered an API key in settings.
 */
class VehicleIdentifier(private val prefs: Prefs) {
    private val pool = Executors.newFixedThreadPool(2)
    val inFlight = AtomicInteger(0)
    @Volatile private var client: AnthropicClient? = null
    @Volatile private var clientKey: String = ""
    @Volatile var lastError: String? = null; private set
    @Volatile var backoffUntil = 0L; private set

    private val gemini get() = prefs.provider == "gemini"
    val enabled get() = if (gemini) prefs.geminiKey.isNotBlank() else prefs.apiKey.isNotBlank()
    val providerTag get() = if (gemini) "GEMINI" else "CLAUDE"
    @Volatile private var lastCallAt = 0L
    private val workingModels = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun client(): AnthropicClient {
        val key = prefs.apiKey
        val c = client
        if (c != null && key == clientKey) return c
        val n = AnthropicOkHttpClient.builder().apiKey(key).maxRetries(1).build()
        client = n; clientKey = key
        return n
    }

    fun canSubmit(): Boolean {
        if (!enabled) return false
        val now = System.currentTimeMillis()
        if (now < backoffUntil) return false
        if (!gemini) return inFlight.get() < 2
        // Free tier: one at a time, spaced out, and a daily cap.
        val m = activeGeminiModel() ?: run { lastError = "DAILY CAP"; return false }
        if (inFlight.get() > 0 || now - lastCallAt < Prefs.minIntervalMs(m)) return false
        return true
    }

    /** The Gemini model to use right now, or null if every allowed model is out of free quota today. */
    fun activeGeminiModel(): String? {
        val configured = prefs.geminiModel
        fun ok(m: String) = !prefs.isExhausted(m) && prefs.callsToday(m) < Prefs.dailyCap(m)
        if (ok(configured)) return configured
        if (!Prefs.isLite(configured) && prefs.geminiAutoLite && ok(Prefs.GEMINI_LITE)) return Prefs.GEMINI_LITE
        return null
    }

    /** Short label for the HUD, e.g. "FLASH 7/18". */
    fun quotaLabel(): String {
        if (!gemini) return "CLAUDE"
        val m = activeGeminiModel() ?: return "FREE QUOTA USED"
        val tag = if (Prefs.isLite(m)) "LITE" else "FLASH"
        return "$tag ${prefs.callsToday(m)}/${Prefs.dailyCap(m)}"
    }

    private fun reserve() {
        inFlight.incrementAndGet()
        lastCallAt = System.currentTimeMillis()
        if (gemini) activeGeminiModel()?.let { prefs.countCall(it) }
    }

    fun identifyVehicle(crops: List<Bitmap>, onDoneRaw: (VehicleIdent?, String?) -> Unit) {
        val onDone = safe(onDoneRaw)
        reserve()
        pool.execute {
            try {
                val j = ask(
                    crops,
                    "These ${crops.size} images are crops of the SAME vehicle from consecutive frames of a live phone camera " +
                        "mounted in a car. Use every frame together: badges and lettering, grille, headlight and taillight " +
                        "shapes, body lines, wheels and proportions. " +
                        "Identify it as precisely as you can: make, model, generation (e.g. \"7th gen\") and model years " +
                        "for that generation (e.g. \"2021+\" or \"2016-22\"), paint color, and body class " +
                        "(e.g. \"compact sedan\", \"midsize SUV\", \"full-size pickup\"). " +
                        "confidence is 0-1 for make+model. If the plate is legible, give its characters, else an empty string. " +
                        "If it isn't a vehicle or is too unclear, use \"UNKNOWN\" for make and model and confidence 0.",
                    VEHICLE_SCHEMA,
                )
                onDone(
                    VehicleIdent(
                        make = j.optString("make"),
                        model = j.optString("model"),
                        generation = j.optString("generation"),
                        years = j.optString("years"),
                        color = j.optString("color"),
                        bodyClass = j.optString("body_class"),
                        confidence = j.optDouble("confidence", 0.0).toFloat(),
                        plate = j.optString("plate"),
                    ),
                    null,
                )
            } catch (e: Exception) {
                onDone(null, describe(e))
            } finally {
                inFlight.decrementAndGet()
            }
        }
    }

    fun identifyHost(crop: Bitmap, onDoneRaw: (HostIdent?, String?) -> Unit) {
        val onDone = safe(onDoneRaw)
        reserve()
        pool.execute {
            try {
                val j = ask(
                    listOf(crop),
                    "This photo is taken from inside a car through its windshield. The bottom of the image shows the " +
                        "car's own hood (and maybe dashboard). Identify the HOST car from its hood only: paint color, " +
                        "a short body descriptor from the hood shape (e.g. \"long-hood coupe\", \"short-hood hatchback\", " +
                        "\"tall-hood SUV\", \"pickup\"), your top make/model/generation guess, the model year or year range for that guess (e.g. \"1999-2002\" or \"2021+\"), and confidence 0-1 " +
                        "(be honest: hoods are hard, so it is usually low).",
                    HOST_SCHEMA,
                )
                onDone(
                    HostIdent(
                        paint = j.optString("paint"),
                        body = j.optString("body"),
                        topMatch = j.optString("top_match"),
                        years = j.optString("years"),
                        confidence = j.optDouble("confidence", 0.0).toFloat(),
                    ),
                    null,
                )
            } catch (e: Exception) {
                onDone(null, describe(e))
            } finally {
                inFlight.decrementAndGet()
            }
        }
    }

    private fun ask(crops: List<Bitmap>, prompt: String, schema: Map<String, Any>): JSONObject {
        val images = crops.map { crop ->
            val out = ByteArrayOutputStream()
            crop.compress(Bitmap.CompressFormat.JPEG, 90, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
        return if (gemini) askGemini(images, prompt, schema) else askClaude(images, prompt, schema)
    }

    private class HttpFail(val code: Int, val body: String) : Exception("HTTP $code")

    private fun askGemini(images: List<String>, prompt: String, schema: Map<String, Any>): JSONObject {
        @Suppress("UNCHECKED_CAST")
        val keys = (schema["required"] as List<String>).joinToString(", ")
        val fullPrompt = "$prompt\n\nReply with only a JSON object with exactly these keys: $keys. " +
            "confidence is a number from 0 to 1; every other value is a string."
        val parts = org.json.JSONArray()
        for (b64 in images) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
        parts.put(JSONObject().put("text", fullPrompt))
        val body = JSONObject()
            .put("contents", org.json.JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject()
                .put("responseMimeType", "application/json")
                .put("temperature", 0.2))
            .toString()

        val active = activeGeminiModel() ?: throw IllegalStateException("DAILY CAP")
        try {
            return geminiWithFallbacks(active, body)
        } catch (e: HttpFail) {
            // Flash overloaded (503/500) or per-minute limited: answer from Flash-Lite instead of giving up.
            val transient = e.code >= 500 || (e.code == 429 && !e.body.contains("PerDay", true) && !e.body.contains("per day", true))
            if (transient && !Prefs.isLite(active) && prefs.geminiAutoLite && !prefs.isExhausted(Prefs.GEMINI_LITE)) {
                Thread.sleep(800)
                prefs.countCall(Prefs.GEMINI_LITE)
                return geminiWithFallbacks(Prefs.GEMINI_LITE, body)
            }
            throw e
        }
    }

    private fun geminiWithFallbacks(active: String, body: String): JSONObject {
        val remembered = workingModels[active]
        val candidates = (listOfNotNull(remembered, active) + Prefs.fallbacksFor(active)).distinct()
        var last: Exception? = null
        for (m in candidates) {
            try {
                val text = geminiCall(m, body)
                workingModels[active] = m
                lastError = null
                return JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
            } catch (e: HttpFail) {
                last = e
                if (e.code == 429 && (e.body.contains("PerDay", true) || e.body.contains("per day", true))) {
                    // Out of today's free quota for this model: mark it so the next call moves on (Flash -> Lite).
                    prefs.markExhausted(active)
                    if (activeGeminiModel() != null) throw IllegalStateException("SWITCHING TO LITE")
                }
                if (e.code != 404) throw e // only walk the list when the model name is unknown
            }
        }
        throw last ?: IllegalStateException("NO MODEL")
    }

    private fun geminiCall(model: String, body: String): String {
        val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val conn = url.openConnection() as java.net.HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15_000; conn.readTimeout = 45_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", prefs.geminiKey)
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode
        val resp = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw HttpFail(code, resp)
        val j = JSONObject(resp)
        val cand = j.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw IllegalStateException(if (j.has("promptFeedback")) "DECLINED" else "EMPTY REPLY")
        val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: throw IllegalStateException("EMPTY REPLY")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought", false)) continue
            sb.append(p.optString("text"))
        }
        if (sb.indexOf("{") < 0) throw IllegalStateException("NO JSON")
        return sb.toString()
    }

    private fun askClaude(images: List<String>, prompt: String, schema: Map<String, Any>): JSONObject {

        val model = prefs.model
        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(4000L)
            .outputConfig(
                BetaOutputConfig.builder()
                    .effort(BetaOutputConfig.Effort.LOW)
                    .format(
                        BetaJsonOutputFormat.builder()
                            .schema(
                                BetaJsonOutputFormat.Schema.builder()
                                    .putAllAdditionalProperties(schema.mapValues { JsonValue.from(it.value) })
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .addUserMessageOfContentBlockParams(
                images.map { b64 ->
                    BetaContentBlockParam.ofImage(
                        BetaImageBlockParam.builder()
                            .source(
                                BetaBase64ImageSource.builder()
                                    .data(b64)
                                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                                    .build()
                            )
                            .build()
                    )
                } + listOf(
                    BetaContentBlockParam.ofText(prompt),
                )
            )
        if (FALLBACK_MODELS.any { model.startsWith(it) }) {
            // Server-side fallback if a safety classifier declines the request.
            builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
        }
        val resp = client().beta().messages().create(builder.build())
        if (resp.stopReason().orElse(null) == BetaStopReason.REFUSAL) throw IllegalStateException("DECLINED")
        val text = resp.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
        lastError = null
        return JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
    }

    private fun describe(e: Exception): String {
        val msg = when (e) {
            is HttpFail -> when {
                e.code == 429 && (e.body.contains("PerDay", true) || e.body.contains("per day", true)) -> {
                    backoffUntil = System.currentTimeMillis() + 30 * 60_000L; "DAILY LIMIT"
                }
                e.code == 429 -> { backoffUntil = System.currentTimeMillis() + 65_000L; "FREE LIMIT, WAIT" }
                e.code == 400 && e.body.contains("API_KEY", true) -> { backoffUntil = System.currentTimeMillis() + 60_000; "BAD API KEY" }
                e.code == 401 || e.code == 403 -> { backoffUntil = System.currentTimeMillis() + 60_000; "BAD API KEY" }
                e.code == 404 -> { backoffUntil = System.currentTimeMillis() + 60_000; "MODEL NOT FOUND" }
                e.code >= 500 -> { backoffUntil = System.currentTimeMillis() + 8_000; "API OVERLOADED" }
                else -> "API ${e.code}"
            }
            is UnauthorizedException -> "BAD API KEY"
            is PermissionDeniedException -> "KEY NOT PERMITTED"
            is PaymentRequiredException -> "NO API CREDIT"
            is RateLimitException -> { backoffUntil = System.currentTimeMillis() + 20_000; "RATE LIMITED" }
            is OverloadedException -> { backoffUntil = System.currentTimeMillis() + 10_000; "API OVERLOADED" }
            is AnthropicServiceException -> "API ${e.statusCode()}"
            is IllegalStateException -> e.message ?: "ERROR"
            else -> (e.javaClass.simpleName.ifBlank { "ERROR" }).uppercase()
        }
        if (e is UnauthorizedException) backoffUntil = System.currentTimeMillis() + 60_000
        lastError = msg
        return msg
    }

    fun shutdown() = pool.shutdownNow()

    /** A callback that throws must never kill the worker thread (and with it the app). */
    private fun <A, B> safe(f: (A?, B?) -> Unit): (A?, B?) -> Unit = { a, b ->
        try { f(a, b) } catch (t: Throwable) { android.util.Log.e("LprId", "callback", t) }
    }

    companion object {
        private val FALLBACK_MODELS = listOf("claude-opus-5-5", "claude-opus-5", "claude-fable-5", "claude-sonnet-5-5")

        private fun str(desc: String? = null): Map<String, Any> =
            if (desc == null) mapOf("type" to "string") else mapOf("type" to "string", "description" to desc)

        val VEHICLE_SCHEMA: Map<String, Any> = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "make" to str(),
                "model" to str(),
                "generation" to str("e.g. 7th gen"),
                "years" to str("model year or year range of this generation, e.g. 2021+ or 2016-22"),
                "color" to str(),
                "body_class" to str("e.g. compact sedan, midsize SUV"),
                "confidence" to mapOf("type" to "number"),
                "plate" to str("legible plate characters or empty string"),
            ),
            "required" to listOf("make", "model", "generation", "years", "color", "body_class", "confidence", "plate"),
            "additionalProperties" to false,
        )

        val HOST_SCHEMA: Map<String, Any> = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "paint" to str(),
                "body" to str("e.g. long-hood coupe"),
                "top_match" to str("make model (generation)"),
                "years" to str("model year or year range, e.g. 2021+"),
                "confidence" to mapOf("type" to "number"),
            ),
            "required" to listOf("paint", "body", "top_match", "years", "confidence"),
            "additionalProperties" to false,
        )
    }
}
