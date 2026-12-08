package com.scrat.pricescout

/** One price for one listing at one store. */
data class Offer(
    val store: String,
    val title: String,
    val price: Double,
    /** The store's own "was" / "regular" price when it shows one. */
    val wasPrice: Double? = null,
    val url: String = "",
    val imageUrl: String = "",
    /** Which adapter produced it: bestbuy, amazon, walmart, flipp, gemini, link. */
    val source: String,
    /** Store-side id when we have one (ASIN, SKU, flyer item id). Used to key price history. */
    val listingId: String = "",
    /** Free text such as "Flyer until Dec 12", "per lb", "AI web search". */
    val note: String = "",
    /** Flyer/AI offers are weaker evidence than a live store listing. */
    val confidence: Confidence = Confidence.LIVE,
    /** 0..1 how well the title matches what the user is looking for. Filled by Matching. */
    val match: Double = 1.0,
) {
    val key: String get() = (store + "|" + listingId.ifBlank { url.ifBlank { title } }).lowercase()
    val discountPct: Int? get() = wasPrice?.takeIf { it > price }?.let { ((1 - price / it) * 100).toInt() }
}

enum class Confidence { LIVE, FLYER, AI }

data class PricePoint(val ts: Long, val price: Double, val was: Double? = null)

/** What the user is looking for. */
data class Query(
    val text: String,
    val upc: String = "",
    val asin: String = "",
    /** The listing the user shared, if they came in through "Share". */
    val shared: Offer? = null,
)

data class SourceResult(val source: String, val offers: List<Offer>, val error: String? = null, val ms: Long = 0)

enum class Verdict(val label: String) {
    GREAT("Great price"),
    REAL_SALE("Real sale"),
    FAIR("Normal price"),
    SUSPICIOUS("Suspicious sale"),
    FAKE("Fake sale"),
    CHEAPER_ELSEWHERE("Cheaper elsewhere"),
    UNKNOWN("Not enough data"),
}

data class Analysis(val verdict: Verdict, val reasons: List<String>)

/** Numbers read from a Keepa / camelcamelcamel chart (by Gemini) or computed from our own history. */
data class HistoryStats(
    val lowest: Double?,
    val highest: Double?,
    val typical90: Double?,
    val typical180: Double?,
    /** Rough monthly or weekly points, oldest first. */
    val points: List<PricePoint> = emptyList(),
    val from: String = "",
)
