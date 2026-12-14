package com.ascendin.pricepeek

/**
 * Finds the product title among the text an app exposes to Accessibility.
 *
 * The old version picked "the most prominent line", which on Amazon is often a badge like
 * "600+ bought in past month" (and once you scroll, the title isn't even on screen).
 * This one tries, in order:
 *   1. a node whose view id says it IS the title (Amazon's productTitle / title, Temu goods name…)
 *   2. the line right after "Brand: X" / "Visit the X Store" (Amazon) — works even when scrolled off screen,
 *      because the page's off-screen text is still in the Accessibility tree
 *   3. a scored guess, with badges, ratings, prices, delivery text etc. thrown out first.
 * 1 and 2 are "strong" picks; the service remembers the last strong pick per app so a later tap on a
 * scrolled page still knows the product.
 *
 * Pure Kotlin, no Android, so it is unit tested (TitlePickerTest).
 */
object TitlePicker {
    data class Node(
        val text: String,
        val viewId: String = "",
        val top: Int = 0,
        val left: Int = 0,
        val height: Int = 40,
    )

    data class Pick(val title: String, val brand: String, val strong: Boolean, val why: String, val price: Double? = null)

    val TITLE_IDS = setOf(
        "producttitle", "title", "title_feature_div", "product_title", "product-title", "item_title", "itemtitle",
        "goods_name", "goodsname", "goods_title", "goodstitle", "product_name", "productname",
    )

    private val JUNK = listOf(
        Regex("""(?i)\b(bought|sold|purchased)\s+in\s+(the\s+)?past\s+(month|week|day|\d+\s+\w+)"""),
        Regex("""(?i)^\s*[\d,.]+\s*[km]?\s*\+?\s*(bought|sold|orders?|reviews?|ratings?|left)\b"""),
        Regex("""(?i)\b(best\s?seller|amazon'?s choice|overall pick|top rated|highly rated|sponsored|limited time deal|lightning deal|deal of the day|climate pledge|safer chemicals|small business|frequently returned|in stock|out of stock|only \d+ left|free (delivery|shipping|returns?)|fastest delivery|deliver(y|ing)? to|visit the|add to (cart|list|basket)|buy now|sold by|ships from|shipped by|see more|see all|show more|about this item|product details|product description|customer reviews?|write a review|from the brand|similar items|related (items|products)|compare with|sign in|subscribe ?& ?save|clip coupon|coupon|almost sold out|local warehouse|lowest price|price history|ask a question|search or ask|your connection|not secure|switch or close tabs|open tabs|new tab|connection is secure|inclusive of|tax included|returns? policy|secure transaction|join prime|try prime|with prime)\b"""),
        Regex("""(?i)\b\d(\.\d)?\s*out of\s*5\b|\b\d(\.\d)?\s*stars?\b|[★☆]"""),
        Regex("""^\s*\(?[\d,.]+\)?\s*$"""), // "(8,172)", "4.2"
        Regex("""(?i)^\s*#\d+\b"""), // "#1 Best Seller"
        Regex("""(?i)^\s*in\s+\S"""), // "in Electric Bed Blankets"
        Regex("""(?i)^\s*(brand|by|color|colour|size|style|pattern|material|model|item model number|quantity|qty|capacity|wattage)\s*[:：]"""),
        Regex("""(?i)^\s*(-|−)?\s*\d{1,3}\s*%"""), // "-25%"
        Regex("""(?i)^\s*(save|was|list price|typical price|regular price|now)\b"""),
        Regex("""(?i)\b(https?://|www\.|\.com\b|\.ca\b)"""),
    )

    private val PRICE = Regex("""(?:CDN\$|CA\$|C\$|US\$|\$)\s?(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)(?![\d,])""")

    fun priceIn(s: String): Double? {
        val raw = PRICE.find(s)?.groupValues?.get(1) ?: return null
        // "$ 74 99" read as one string comes out "$7499": stores write thousands with a comma, so that's cents.
        val v = if (raw.length >= 4 && raw.all { it.isDigit() }) raw.toDouble() / 100 else raw.replace(",", "").toDoubleOrNull()
        return v?.takeIf { it in 0.2..100_000.0 }
    }

    fun isJunk(s: String): Boolean {
        val t = s.trim()
        return JUNK.any { it.containsMatchIn(t) } || PRICE.containsMatchIn(t)
    }

    /** Shape of a product name: several words, mostly letters, not a sentence/question. */
    fun looksLikeTitle(s: String): Boolean {
        val t = s.trim()
        if (t.length !in 12..400) return false
        val words = t.split(Regex("\\s+")).size
        if (words !in 3..70) return false
        if (t.endsWith("?")) return false
        val letters = t.count { it.isLetter() }
        return letters >= t.length * 0.45
    }

    private fun idOf(n: Node): String = n.viewId.substringAfterLast(":id/").substringAfterLast('/').lowercase()

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()

    fun pick(raw: List<Node>, screenHeight: Int = 2340): Pick? {
        val nodes = raw.filter { it.text.isNotBlank() }
            .map { it.copy(text = clean(it.text)) }
            .distinctBy { Triple(it.text, it.top, it.left) }
            .sortedWith(compareBy({ it.top }, { it.left }))
        if (nodes.isEmpty()) return null

        var brand = ""
        var brandIdx = -1
        for ((i, n) in nodes.withIndex()) {
            Regex("""(?i)^brand\s*[:：]\s*(.{1,40})$""").find(n.text)?.let { brand = it.groupValues[1].trim(); brandIdx = i }
                ?: Regex("""(?i)^visit the (.{1,40}?) store$""").find(n.text)?.let { if (brand.isBlank()) { brand = it.groupValues[1].trim(); brandIdx = i } }
            if (brandIdx >= 0) break
        }

        fun ok(n: Node) = looksLikeTitle(n.text) && !isJunk(n.text)

        // 1. view id says "title"
        val byId = nodes.filter { idOf(it) in TITLE_IDS && ok(it) }.maxByOrNull { it.text.length }
        if (byId != null) return done(byId, nodes, brand, true, "id:${idOf(byId)}")

        // 2. the first title-shaped line after the Brand line
        if (brandIdx >= 0) {
            nodes.drop(brandIdx + 1).take(8).firstOrNull { ok(it) }?.let { return done(it, nodes, brand, true, "after-brand") }
        }

        // 3. scored guess
        val best = nodes.filter { ok(it) && it.top < screenHeight }
            .maxByOrNull { n ->
                val words = n.text.split(' ').size
                var s = minOf(words, 20).toDouble()
                if (n.height > 55) s += 4 // larger font
                if (n.top in 0..(screenHeight / 2)) s += 2
                if (n.text.any { it.isDigit() }) s += 1 // sizes / model numbers
                if (firstCapsWord(n.text) != null) s += 2 // "GOTCOZY Heated Blanket…"
                if (n.text.length > 220) s -= 6 // a description paragraph, not a name
                s
            } ?: return null
        return done(best, nodes, brand, false, "scored")
    }

    private fun done(n: Node, all: List<Node>, brandIn: String, strong: Boolean, why: String): Pick {
        val brand = brandIn.ifBlank { firstCapsWord(n.text).orEmpty() }
        return Pick(n.text, brand, strong, why, priceAfter(n, all))
    }

    /** Brand written in caps as the first word: "GOTCOZY Heated Blanket". */
    fun firstCapsWord(t: String): String? {
        val w = t.trim().split(' ').firstOrNull() ?: return null
        val letters = w.filter { it.isLetter() }
        return w.takeIf { letters.length >= 3 && letters.all { it.isUpperCase() } && w.length <= 20 }
    }

    /** First price shown below the title (Amazon splits "$", "74", "99" into separate nodes). */
    private fun priceAfter(title: Node, all: List<Node>): Double? {
        val after = all.filter { it.top >= title.top }.take(25)
        for (i in after.indices) {
            val t = after[i].text
            if (Regex("""(?i)\b(was|list|typical|save|/\s*(count|unit|oz|lb|kg|ml|g)\b)""").containsMatchIn(t)) continue
            priceIn(t)?.let { return it }
            if (t == "$" || t == "CA$" || t == "C$") {
                val whole = after.getOrNull(i + 1)?.text?.replace(",", "")?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() } ?: continue
                val cents = after.getOrNull(i + 2)?.text?.takeIf { it.length == 2 && it.all(Char::isDigit) } ?: "00"
                return "$whole.$cents".toDoubleOrNull()
            }
        }
        return null
    }
}
