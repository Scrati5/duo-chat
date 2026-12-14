package com.ascendin.pricepeek

/**
 * Turns a long store title into short search words, and scores how close a result's title is.
 *
 * Amazon titles are keyword soup ("GOTCOZY Heated Blanket-Soft Plush Electric Blanket 50"X60" (Pink)
 * Ribbed Faux Fur…"). Searching all of that on Temu finds nothing, and Temu sellers never use the
 * Amazon brand, so: drop the brand, the colour in brackets and everything after the first comma,
 * fold sizes like 50"X60" into 50x60, de-duplicate, keep the first 8 words.
 */
object Matching {
    private val STOP = setOf(
        "the", "a", "an", "and", "or", "with", "for", "of", "in", "by", "to", "on", "at", "from", "is", "your", "you",
        "new", "pack", "pcs", "pc", "piece", "pieces", "set", "edition", "version", "gift", "gifts", "christmas",
        "men", "women", "kids", "mom", "dad", "adults", "best", "premium", "upgraded", "2024", "2025", "2026",
    )
    private val ACCESSORY = listOf(
        "case for", "cover for", "compatible with", "screen protector", "replacement", "skin for", "charger for",
        "cable for", "adapter for", "strap for", "band for", "holder for", "mount for", "stand for", "parts for",
        "battery for", "remote for", "filter for", "bag for", "sleeve for", "controller for", "sticker", "decal",
    )

    /** "50\"X60\"", "50 x 60 in", "50×60" -> "50x60" */
    private fun foldSizes(s: String) =
        s.replace(Regex("""(\d+(?:\.\d+)?)\s*(?:["”″']|''|in(?:ch(?:es)?)?\.?)?\s*[xX×*]\s*(\d+(?:\.\d+)?)\s*(?:["”″']|''|in(?:ch(?:es)?)?\b\.?)?"""), " $1x$2 ")

    fun tokens(s: String): List<String> =
        foldSizes(s.lowercase())
            .replace(Regex("[™®©]"), "")
            .replace(Regex("""[^a-z0-9.+ ]"""), " ")
            .split(' ')
            .map { it.trim('.', '+') }
            .map { stem(it) }
            .filter { it.length >= 2 && it !in STOP }

    /** blankets -> blanket, batteries -> battery (crude, but both sides get the same treatment) */
    private fun stem(w: String): String = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && w.none { it.isDigit() } -> w.dropLast(1)
        else -> w
    }

    /** Search words for the OTHER store. [sameStore] keeps the brand (searching Amazon from Amazon). */
    fun searchQuery(title: String, brand: String, sameStore: Boolean = false): String {
        var t = title
        // colour / variant in brackets
        t = t.replace(Regex("""\([^)]{0,40}\)|\[[^\]]{0,40}]"""), " ")
        // keep only the name part before the first list separator, if that part is long enough
        val cut = Regex("""\s*(,|\||\s-\s|\s–\s|\s—\s|;|:)\s*""").find(t)?.range?.first
        if (cut != null && t.substring(0, cut).trim().split(Regex("\\s+")).size >= 3) t = t.substring(0, cut)
        if (brand.isNotBlank() && !sameStore) t = t.replace(Regex("(?i)\\b" + Regex.escape(brand) + "\\b"), " ")
        t = foldSizes(t).replace(Regex("""[^\p{L}\p{N}.+x ]"""), " ")
        val seen = HashSet<String>()
        val words = t.split(Regex("\\s+")).filter { it.isNotBlank() }.filter { seen.add(stem(it.lowercase())) }
        val core = words.take(8).joinToString(" ")
        return if (sameStore && brand.isNotBlank() && !core.contains(brand, true)) "$brand $core".trim() else core
    }

    private fun isCode(t: String) = t.any { it.isDigit() }

    /** 0..1: share of the search words found in the result title, model numbers weigh more. */
    fun score(query: String, title: String): Double {
        val q = tokens(query).distinct()
        if (q.isEmpty() || title.isBlank()) return 0.0
        val tt = tokens(title)
        val tset = tt.toSet()
        val joined = tt.joinToString("")
        var got = 0.0
        var total = 0.0
        for (w in q) {
            val weight = if (isCode(w)) 1.5 else 1.0
            total += weight
            val hit = w in tset ||
                (w.length >= 5 && joined.contains(w)) ||
                tset.any { it.length >= 4 && w.length >= 4 && (it.startsWith(w) || w.startsWith(it)) }
            if (hit) got += weight
        }
        var s = got / total
        val low = title.lowercase()
        if (ACCESSORY.any { low.contains(it) } && ACCESSORY.none { query.lowercase().contains(it) }) s *= 0.4
        return s.coerceIn(0.0, 1.0)
    }

    /** At or above: counts as a "close match" for the headline. */
    const val CLOSE = 0.6

    /** Below: hidden behind "show weak matches". */
    const val SHOW = 0.35
}
