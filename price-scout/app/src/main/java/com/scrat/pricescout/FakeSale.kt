package com.scrat.pricescout

import kotlin.math.abs

/**
 * Fake-sale detection. The rules follow the Competition Act's "ordinary selling price" idea:
 * a "was" price only counts if the item really sold at it for a good share of the recent past
 * (the Bureau's guideline is more than half of the last 6 months, or substantial volume at it).
 *
 * Inputs are whatever we have: our own observations of this listing, numbers read off a
 * Keepa / camelcamelcamel chart, and what other stores charge right now.
 */
object FakeSale {
    private const val DAY = 86_400_000L

    /** Share of [from, to] during which the price was >= [level], from step-wise points (each holds until the next). */
    fun shareAtOrAbove(points: List<PricePoint>, level: Double, from: Long, to: Long): Double? {
        val p = points.sortedBy { it.ts }
        if (p.isEmpty() || p.last().ts < from) return null
        var covered = 0L
        var above = 0L
        for (i in p.indices) {
            val start = maxOf(p[i].ts, from)
            val end = minOf(if (i + 1 < p.size) p[i + 1].ts else to, to)
            if (end <= start) continue
            covered += end - start
            if (p[i].price >= level * 0.98) above += end - start
        }
        if (covered < 21 * DAY) return null // need at least three weeks of evidence
        return above.toDouble() / covered
    }

    /** "Raised just before the sale": inside the last [days], a lower price came before a jump up to ~was. */
    fun hikedBeforeSale(points: List<PricePoint>, price: Double, was: Double, now: Long, days: Int = 45): Boolean {
        val recent = points.filter { it.ts >= now - days * DAY }.sortedBy { it.ts }
        val hikeIdx = recent.indexOfFirst { it.price >= was * 0.97 }
        if (hikeIdx <= 0) {
            // also look just before the window: the price before the hike may predate it
            val before = points.filter { it.ts < now - days * DAY }.maxByOrNull { it.ts }
            if (hikeIdx == 0 && before != null && before.price <= price * 1.05 && before.price < was * 0.9) return true
            return false
        }
        val lowBefore = recent.subList(0, hikeIdx).minOf { it.price }
        return lowBefore <= price * 1.05 && lowBefore < was * 0.9
    }

    fun analyze(
        offer: Offer,
        history: List<PricePoint>,
        chart: HistoryStats?,
        market: List<Offer>,
        now: Long = System.currentTimeMillis(),
    ): Analysis {
        val reasons = mutableListOf<String>()
        var score = 0 // + good, - bad
        var evidence = 0
        val p = offer.price
        val was = offer.wasPrice?.takeIf { it > p * 1.005 }
        val pts = (chart?.points.orEmpty() + history).sortedBy { it.ts }

        // ---- 1. The "was" price claim vs. history
        if (was != null) {
            val pct = ((1 - p / was) * 100).toInt()
            val share = shareAtOrAbove(pts, was, now - 182 * DAY, now)
            if (share != null) {
                evidence++
                val sp = (share * 100).toInt()
                if (share < 0.5) {
                    score -= 3
                    reasons += "The \"was\" price of ${money(was)} was only charged about $sp% of the last 6 months (the guideline is more than half)."
                } else {
                    score += 1
                    reasons += "${money(was)} really was the usual price ($sp% of the last 6 months)."
                }
            }
            if (pts.size >= 2 && hikedBeforeSale(pts, p, was, now)) {
                evidence++
                score -= 3
                reasons += "The price was raised to ${money(was)} shortly before this \"$pct% off\"."
            }
            chart?.typical180?.let { t ->
                evidence++
                if (was > t * 1.12) {
                    score -= 2
                    reasons += "The \"was\" price is ${pctOver(was, t)}% above the typical 6-month price of ${money(t)}."
                }
            }
            if (pct >= 60) reasons += "A $pct% discount is unusually deep. Check it's the same model."
        }

        // ---- 2. The current price vs. its own history
        val low = listOfNotNull(chart?.lowest, pts.minOfOrNull { it.price }).minOrNull()
        val typical = chart?.typical90 ?: chart?.typical180 ?: median(pts.filter { it.ts >= now - 90 * DAY }.map { it.price })
        if (low != null) {
            evidence++
            when {
                p <= low * 1.01 -> { score += 2; reasons += "At or near the lowest price seen (${money(low)})." }
                p <= low * 1.08 -> { score += 1; reasons += "Within ${pctOver(p, low)}% of the lowest price seen (${money(low)})." }
                else -> reasons += "The lowest price seen was ${money(low)}, ${pctOver(p, low)}% below this."
            }
        }
        if (typical != null) {
            evidence++
            if (was != null && p >= typical * 0.98) {
                score -= 2
                reasons += "This \"sale\" price isn't below the typical recent price of ${money(typical)}."
            } else if (p < typical * 0.93) {
                score += 1
                reasons += "${pctOver(typical, p)}% below the typical recent price (${money(typical)})."
            }
        }

        // ---- 3. Against other stores right now
        val others = market.filter { it.key != offer.key && it.match >= Matching.SAME && it.confidence != Confidence.AI }
        val othersAll = market.filter { it.key != offer.key && it.match >= Matching.SAME }
        val cheaper = othersAll.filter { it.price < p * 0.97 }.minByOrNull { it.price }
        var cheaperElsewhere = false
        if (othersAll.isNotEmpty()) {
            evidence++
            if (cheaper != null) {
                cheaperElsewhere = true
                score -= 1
                reasons += "${cheaper.store} has it for ${money(cheaper.price)} (${pctOver(p, cheaper.price)}% less)."
            } else {
                score += 1
                reasons += "Nobody else checked is cheaper right now."
            }
        }
        if (was != null && others.isNotEmpty()) {
            val regulars = others.map { it.wasPrice ?: it.price }
            val maxRegular = regulars.max()
            if (was > maxRegular * 1.15) {
                evidence++
                score -= 2
                reasons += "The \"was\" price is higher than any other store's regular price (max ${money(maxRegular)})."
            }
            val normallyThis = others.filter { it.wasPrice == null && it.price <= p * 1.02 }
            if (normallyThis.isNotEmpty()) {
                score -= 1
                reasons += "${normallyThis.first().store} charges this as its normal price."
            }
        }

        if (offer.confidence == Confidence.FLYER) reasons += "Flyer price: may be limited time, in-store only or need a store card."
        if (offer.confidence == Confidence.AI) reasons += "Found by AI web search: open the link to confirm."

        val verdict = when {
            evidence == 0 -> Verdict.UNKNOWN
            was != null && score <= -3 -> Verdict.FAKE
            was != null && score <= -1 -> Verdict.SUSPICIOUS
            cheaperElsewhere -> Verdict.CHEAPER_ELSEWHERE
            score >= 3 -> Verdict.GREAT
            was != null && score >= 0 -> Verdict.REAL_SALE
            else -> Verdict.FAIR
        }
        return Analysis(verdict, reasons)
    }

    fun median(v: List<Double>): Double? = if (v.isEmpty()) null else v.sorted()[v.size / 2]
    private fun pctOver(a: Double, b: Double) = ((a / b - 1) * 100).let { abs(it).toInt() }
    fun money(v: Double) = "$" + String.format(java.util.Locale.CANADA, "%,.2f", v)
}
