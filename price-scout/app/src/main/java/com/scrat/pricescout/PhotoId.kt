package com.scrat.pricescout

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Product photo or shelf tag -> a search query, plus the in-store price if a tag is visible. */
object PhotoId {
    suspend fun identify(ctx: Context, prefs: Prefs, uri: Uri): Query = withContext(Dispatchers.IO) {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Couldn't read the photo")
        val bmp = Images.decode(raw, 1400) ?: throw Exception("Couldn't decode the photo")
        val rotated = rotateFromExif(raw, bmp)
        val jpg = ByteArrayOutputStream().also { rotated.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        val g = Gemini(prefs)
        if (!g.enabled) throw Exception("Photo recognition needs a Gemini key (Settings)")
        val prompt = """
            A shopper in Canada took this photo of a product, its box, or a shelf price tag.
            Identify the exact product. Reply with ONLY JSON:
            {"product": "brand + product name + model number, as specific as the photo allows",
             "search_query": "short query (brand + model) that finds exactly this item at other stores",
             "upc": "barcode digits if clearly readable, else empty",
             "store": "store name if the tag or setting shows it, else empty",
             "price": null or the current price on the tag in CAD,
             "was_price": null or a regular/was price on the tag,
             "confidence": 0.0}
        """.trimIndent()
        val (t, _) = g.generate(JSONArray().put(g.imagePart(jpg)).put(g.textPart(prompt)), json = true, kind = "text")
        val o = Gemini.extractJson(t) as? JSONObject ?: throw Exception("Gemini didn't recognise it")
        val q = o.optString("search_query").ifBlank { o.optString("product") }.trim()
        if (q.isBlank() || o.optDouble("confidence", 0.0) < 0.2) throw Exception("Couldn't tell what the product is. Try closer, or the barcode.")
        val price = o.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0 }
        val was = o.optDouble("was_price", Double.NaN).takeIf { !it.isNaN() && it > (price ?: 0.0) }
        val store = o.optString("store").ifBlank { "In store" }
        val shared = price?.let {
            Offer(store, o.optString("product").ifBlank { q }, it, was, "", "", "photo", "photo-" + System.currentTimeMillis() / 3_600_000, "From your shelf-tag photo")
        }
        Query(q, upc = o.optString("upc").filter { it.isDigit() }, shared = shared)
    }

    private fun rotateFromExif(raw: ByteArray, bmp: Bitmap): Bitmap = try {
        val e = android.media.ExifInterface(raw.inputStream())
        val deg = when (e.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
    } catch (_: Exception) { bmp }
}
