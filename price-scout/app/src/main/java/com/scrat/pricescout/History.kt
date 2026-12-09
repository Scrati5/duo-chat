package com.scrat.pricescout

/** Builds the series shown in the 3-month price-history charts. */
object History {
    const val DAY = 86_400_000L

    /**
     * Merges Amazon chart points (Keepa/camel, read by Gemini) and this app's own observations,
     * keeps the last [days], and carries the last earlier price in at the window start so the
     * line starts at the left edge.
     */
    fun series(own: List<PricePoint>, chart: HistoryStats?, days: Int = 90, now: Long = System.currentTimeMillis()): List<PricePoint> {
        val from = now - days * DAY
        val all = (chart?.points.orEmpty() + own).sortedBy { it.ts }
        val inside = all.filter { it.ts in from..now }
        val before = all.lastOrNull { it.ts < from }
        val out = (listOfNotNull(before?.copy(ts = from)) + inside).toMutableList()
        // dedupe same-day same-price points
        return out.filterIndexed { i, p -> i == 0 || !(p.ts - out[i - 1].ts < DAY / 4 && kotlin.math.abs(p.price - out[i - 1].price) < 0.01) }
    }

    data class Summary(val low: Double, val high: Double, val current: Double, val typical: Double)

    /** Time-weighted typical price (what it cost most days), plus low/high/current. */
    fun summary(points: List<PricePoint>, now: Long = System.currentTimeMillis()): Summary? {
        if (points.size < 2) return null
        val weights = HashMap<Double, Long>()
        for (i in points.indices) {
            val end = if (i + 1 < points.size) points[i + 1].ts else now
            weights.merge(points[i].price, (end - points[i].ts).coerceAtLeast(1)) { a, b -> a + b }
        }
        return Summary(points.minOf { it.price }, points.maxOf { it.price }, points.last().price, weights.maxBy { it.value }.key)
    }
}
