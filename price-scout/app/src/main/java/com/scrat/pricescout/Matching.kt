package com.scrat.pricescout

import kotlin.math.max

/**
 * Decides whether a store listing is the same product the user asked about.
 * The big gotcha in price comparison: searching "airpods pro" returns cases, tips and knock-offs,
 * and those are always "cheaper". So model numbers weigh heavily and accessories are pushed down.
 */
object Matching {
    private val STOP = setOf(
        "the", "a", "an", "and", "or", "with", "for", "of", "in", "new", "by", "to", "on",
        "edition", "version", "pack", "generation", "gen", "-", "&", "canada", "canadian", "english", "french",
    )
    private val ACCESSORY = listOf(
        "case for", "cover for", "compatible with", "screen protector", "replacement", "skin for",
        "charger for", "cable for", "adapter for", "strap for", "band for", "holder for", "mount for",
        "stand for", "ear tips", "eartips", "tempered glass", "protective case", "silicone case",
        "refurbished", "renewed", "used -", "pre-owned", "open box", "decal", "sticker", "parts for",
        "battery for", "remote for", "filter for", "bag for", "sleeve for", "dust cover",
    )

    fun tokens(s: String): List<String> =
        s.lowercase()
            .replace(Regex("[™®©]"), "")
            // "2nd generation", "(2nd gen)", "gen 2", "2. Generation" -> "2"
            .replace(Regex("""\b(\d+)(st|nd|rd|th)\s*(generation|gen)\b"""), " $1 ")
            .replace(Regex("""\b(generation|gen)\.?\s*(\d+)\b"""), " $2 ")
            .replace(Regex("""\b(\d+)(st|nd|rd|th)\b"""), " $1 ")
            .replace(Regex("[^a-z0-9.\\-+ ]"), " ")
            .split(' ', '-', '/')
            .map { it.trim('.', '+') }
            .filter { it.isNotBlank() && it !in STOP }

    /** Tokens that look like a model number / capacity: contain a digit. */
    private fun isCode(t: String) = t.any { it.isDigit() }

    fun score(query: String, title: String): Double {
        val q = tokens(query).distinct()
        if (q.isEmpty()) return 0.0
        val tt = tokens(title)
        val tset = tt.toSet()
        val joined = tt.joinToString("")
        var got = 0.0
        var total = 0.0
        for (t in q) {
            val w = if (isCode(t)) 2.5 else 1.0
            total += w
            val hit = t in tset || (t.length >= 4 && joined.contains(t)) || tset.any { it.length >= 4 && t.length >= 4 && (it.startsWith(t) || t.startsWith(it)) }
            if (hit) got += w
        }
        var s = got / total
        // A model-number token in the query that's missing from the title is a strong "different product" signal.
        val missingCode = q.any { isCode(it) && it.length >= 3 && it !in tset && !joined.contains(it) }
        if (missingCode) s *= 0.55
        val low = title.lowercase()
        if (ACCESSORY.any { low.contains(it) } && ACCESSORY.none { query.lowercase().contains(it) }) s *= 0.35
        else if (forPattern(q, tt)) s *= 0.4
        return s.coerceIn(0.0, 1.0)
    }

    private val FOR_WORDS = setOf("for", "fits", "compatible", "w/", "suits")
    private val ACC_NOUNS = setOf("case", "charger", "cable", "protector", "strap", "band", "cover", "skin", "holder", "mount",
        "stand", "tips", "adapter", "dock", "sleeve", "bag", "battery", "film", "glass", "grip", "hook", "hooks", "covers", "cases")

    /** "Belkin USB-C charger for AirPods Pro 2": the query's words only appear after "for" and the title names an accessory. */
    private fun forPattern(q: List<String>, title: List<String>): Boolean {
        val firstHit = title.indexOfFirst { it in q }
        if (firstHit <= 0) return false
        val before = title.subList(0, firstHit)
        val accessoryNoun = before.any { it in ACC_NOUNS } && q.none { it in ACC_NOUNS }
        return accessoryNoun && (before.lastOrNull() in FOR_WORDS || before.takeLast(3).any { it in FOR_WORDS } || before.size >= 3)
    }

    const val SAME = 0.72
    const val MAYBE = 0.45

    /** Matches spread more than 4x in price: the query is too broad (e.g. just a brand). */
    fun tooBroad(offers: List<Offer>): Boolean {
        val p = offers.filter { it.match >= SAME }.map { it.price }.sorted()
        if (p.size < 4) return false
        val lo = p[p.size / 10]; val hi = p[p.size - 1 - p.size / 10]
        return hi > lo * 4
    }

    fun annotate(query: String, offers: List<Offer>): List<Offer> = offers.map { it.copy(match = score(query, it.title)) }

    /**
     * Price per unit is not attempted (flyers say "2/$5", "/lb"). Prices that are tiny compared with the
     * median of good matches are almost always accessories that slipped through: demote them.
     */
    fun demoteOutliers(offers: List<Offer>): List<Offer> {
        val good = offers.filter { it.match >= SAME }.map { it.price }.sorted()
        if (good.size < 2) return offers
        val median = if (good.size >= 3) good[good.size / 2] else good.last()
        return offers.map { if (it.match >= SAME && it.price < median * 0.35) it.copy(match = max(MAYBE, it.match * 0.6)) else it }
    }
}
