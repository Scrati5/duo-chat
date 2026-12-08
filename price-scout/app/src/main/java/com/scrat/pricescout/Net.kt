package com.scrat.pricescout

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object Net {
    /** A current Chrome-on-Android UA. Stores serve their normal mobile pages to it. */
    const val UA = "Mozilla/5.0 (Linux; Android 15; SM-S948W) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val jar = object : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val l = store.getOrPut(url.host) { mutableListOf() }
            synchronized(l) { l.removeAll { c -> cookies.any { it.name == c.name } }; l.addAll(cookies) }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            store[url.host]?.let { l -> synchronized(l) { l.filter { it.expiresAt > System.currentTimeMillis() } } } ?: emptyList()
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .cookieJar(jar)
        .followRedirects(true)
        .build()

    class Resp(val code: Int, val body: String, val finalUrl: String)

    fun get(url: String, headers: Map<String, String> = emptyMap(), json: Boolean = false): Resp {
        val b = Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Accept-Language", "en-CA,en;q=0.9,fr-CA;q=0.6")
            .header("Accept", if (json) "application/json, text/plain, */*" else "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        headers.forEach { (k, v) -> b.header(k, v) }
        client.newCall(b.build()).execute().use { r -> return Resp(r.code, r.body?.string().orEmpty(), r.request.url.toString()) }
    }

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap(), timeoutSec: Long = 60): Resp {
        val c = client.newBuilder().readTimeout(timeoutSec, TimeUnit.SECONDS).callTimeout(timeoutSec + 10, TimeUnit.SECONDS).build()
        val b = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType()))
        headers.forEach { (k, v) -> b.header(k, v) }
        c.newCall(b.build()).execute().use { r -> return Resp(r.code, r.body?.string().orEmpty(), url) }
    }

    fun bytes(url: String): ByteArray? = try {
        client.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (r.isSuccessful) r.body?.bytes() else null
        }
    } catch (_: Exception) { null }

    /** Bot walls: Akamai, PerimeterX, Amazon captcha, Cloudflare. */
    fun looksBlocked(code: Int, body: String): Boolean =
        code == 403 || code == 429 || code == 503 ||
            body.contains("api-services-support@amazon.com") ||
            body.contains("/errors/validateCaptcha") ||
            body.contains("px-captcha") || body.contains("Robot or human", true) ||
            body.contains("cf-chl-") || body.contains("Access Denied</") ||
            body.contains("Pardon Our Interruption") ||
            body.contains("To discuss automated access to Amazon data") ||
            (body.length < 6000 && body.contains("Something Went Wrong", true))

    fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}
