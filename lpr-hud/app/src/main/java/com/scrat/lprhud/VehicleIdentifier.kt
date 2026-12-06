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

    val enabled get() = prefs.apiKey.isNotBlank()

    private fun client(): AnthropicClient {
        val key = prefs.apiKey
        val c = client
        if (c != null && key == clientKey) return c
        val n = AnthropicOkHttpClient.builder().apiKey(key).maxRetries(1).build()
        client = n; clientKey = key
        return n
    }

    fun canSubmit(): Boolean = enabled && inFlight.get() < 2 && System.currentTimeMillis() > backoffUntil

    fun identifyVehicle(crop: Bitmap, onDone: (VehicleIdent?, String?) -> Unit) {
        inFlight.incrementAndGet()
        pool.execute {
            try {
                val j = ask(
                    crop,
                    "This is a crop of one vehicle from a live phone camera mounted in a car. " +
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

    fun identifyHost(crop: Bitmap, onDone: (HostIdent?, String?) -> Unit) {
        inFlight.incrementAndGet()
        pool.execute {
            try {
                val j = ask(
                    crop,
                    "This photo is taken from inside a car through its windshield. The bottom of the image shows the " +
                        "car's own hood (and maybe dashboard). Identify the HOST car from its hood only: paint color, " +
                        "a short body descriptor from the hood shape (e.g. \"long-hood coupe\", \"short-hood hatchback\", " +
                        "\"tall-hood SUV\", \"pickup\"), your top make/model/generation guess, and confidence 0-1 " +
                        "(be honest: hoods are hard, so it is usually low).",
                    HOST_SCHEMA,
                )
                onDone(
                    HostIdent(
                        paint = j.optString("paint"),
                        body = j.optString("body"),
                        topMatch = j.optString("top_match"),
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

    private fun ask(crop: Bitmap, prompt: String, schema: Map<String, Any>): JSONObject {
        val out = ByteArrayOutputStream()
        crop.compress(Bitmap.CompressFormat.JPEG, 85, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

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
                listOf(
                    BetaContentBlockParam.ofImage(
                        BetaImageBlockParam.builder()
                            .source(
                                BetaBase64ImageSource.builder()
                                    .data(b64)
                                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                                    .build()
                            )
                            .build()
                    ),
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
                "years" to str("model years of this generation, e.g. 2021+"),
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
                "confidence" to mapOf("type" to "number"),
            ),
            "required" to listOf("paint", "body", "top_match", "confidence"),
            "additionalProperties" to false,
        )
    }
}
