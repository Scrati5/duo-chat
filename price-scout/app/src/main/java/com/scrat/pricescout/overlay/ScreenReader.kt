package com.scrat.pricescout.overlay

import com.scrat.pricescout.sources.Parsers

/**
 * Pulls "what product is this and what does it cost" out of the text an app exposes to Accessibility.
 * Pure Kotlin so it can be unit tested. Works without Gemini; with a key, Gemini does a better job
 * from the same text (see OverlayService).
 */
object ScreenReader {
    data class Node(val text: String, val top: Int, val left: Int = 0, val height: Int = 40)
    data class Seen(val title: String, val price: Double?, val was: Double?, val url: String?)

    private val PRICE = Regex("""(?:CDN\$|C\$|CA\$|\$)\s?(\d{1,3}(?:,\d{3})*(?:\.\d{2})?|\d+(?:\.\d{2})?)|(\d{1,3}(?:[  ]\d{3})*,\d{2})\s?\$""")
    private val WAS_WORDS = Regex("""(?i)\b(was|list price|reg\.?|regular|typical price|compare at|original|msrp|strikethrough|before)\b""")
    private val NOISE = Regex(
        """(?i)^(add to cart|add to list|buy now|deliver to|search|sign in|share|see all|sponsored|visit the .* store|in stock|free delivery|free shipping|ships from|sold by|returns?|quantity|qty|subtotal|checkout|menu|home|account|cart|filters?|sort|back|close|ok|more|less|reviews?|ratings?|customer reviews|about this item|product details|specifications|overview|questions?|compare|save|share this|report|help|feedback)\b""")

    fun prices(s: String): List<Double> = PRICE.findAll(s).mapNotNull { m -> Parsers.money(m.value) }.filter { it in 0.5..100_000.0 }.toList()

    /** Browser address bars show "amazon.ca/dp/…" or a full URL. */
    fun urlFrom(text: String): String? {
        val t = text.trim()
        if (t.contains(' ') || !t.contains('.') || t.length < 6) return null
        if (!Regex("""^(https?://)?[a-z0-9.-]+\.[a-z]{2,}(/\S*)?$""", RegexOption.IGNORE_CASE).matches(t)) return null
        return if (t.startsWith("http")) t else "https://$t"
    }

    fun isSearchUrl(u: String) = Regex("""(?i)(google\.[a-z.]+/search|bing\.com/search|duckduckgo\.com|/search\?|/s\?k=)""").containsMatchIn(u)

    fun extract(nodes: List<Node>, screenHeight: Int): Seen? {
        if (nodes.isEmpty()) return null
        val sorted = nodes.filter { it.text.isNotBlank() }.sortedWith(compareBy({ it.top }, { it.left }))

        // Title: a product-name-looking line in the upper part of the screen.
        val titleNode = sorted
            .filter { n ->
                val w = n.text.trim().split(Regex("\\s+")).size
                n.top < screenHeight * 0.8 && n.text.length in 12..260 && w in 3..45 &&
                    prices(n.text).isEmpty() && !NOISE.containsMatchIn(n.text.trim()) &&
                    !n.text.contains("http") && !n.text.trim().endsWith("?") && n.text.count { it == '★' } == 0
            }
            .maxByOrNull { n ->
                val w = n.text.split(' ').size
                var s = minOf(w, 18).toDouble()
                if (n.height > 50) s += 3 // bigger font
                if (n.top < screenHeight * 0.5) s += 2
                if (n.text.any { it.isDigit() }) s += 1 // model numbers
                s
            } ?: return null

        // Prices: also join split nodes ("$", "249", "99") that Amazon's app uses.
        val joined = mutableListOf<Pair<Node, String>>()
        for (i in sorted.indices) {
            val a = sorted[i].text.trim()
            val b = sorted.getOrNull(i + 1)?.text?.trim().orEmpty()
            val c = sorted.getOrNull(i + 2)?.text?.trim().orEmpty()
            joined += sorted[i] to a
            if (a == "$" && b.all { it.isDigit() || it == ',' } && b.isNotEmpty()) {
                joined += sorted[i] to ("$" + b + if (c.length == 2 && c.all { it.isDigit() }) ".$c" else "")
            }
        }
        val priced = joined.mapNotNull { (n, t) -> prices(t).firstOrNull()?.let { Triple(n, t, it) } }
        // Current price: the first price at/after the title (or the first one on screen), ignoring "was"/per-unit lines.
        val current = priced.firstOrNull { (n, t, _) -> n.top >= titleNode.top - 20 && !WAS_WORDS.containsMatchIn(t) && !t.contains("/") && !t.contains("save", true) && !t.contains("off", true) }
            ?: priced.firstOrNull { (_, t, _) -> !WAS_WORDS.containsMatchIn(t) }
        val price = current?.third
        val was = priced.filter { (_, t, p) -> WAS_WORDS.containsMatchIn(t) && price != null && p > price }
            .minByOrNull { kotlin.math.abs(it.first.top - (current?.first?.top ?: 0)) }?.third
        return Seen(titleNode.text.trim().replace(Regex("\\s+"), " "), price, was, null)
    }
}
