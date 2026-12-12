package com.scrat.lovequests.data

object Flower {
    /**
     * 0 = wilted, 1 = full bloom. Past 7 days weigh most (recent days count more);
     * today can only help, so the flower never droops just because it's morning.
     */
    fun health(s: AppState, today: Long): Float {
        var sum = 0.0; var wsum = 0.0
        for (k in 1..7) {
            val d = today - k
            if (d < s.installDay) continue
            val p = s.days[d]
            val ratio = if (p == null || p.core.isEmpty()) 0.0
            else (p.doneCount.toDouble() / p.core.size).coerceAtMost(1.25)
            val w = (8 - k).toDouble()
            sum += ratio * w; wsum += w
        }
        val base = if (wsum == 0.0) 0.6 else (sum / wsum).coerceIn(0.0, 1.0)
        val tp = s.days[today]
        val t = if (tp == null || tp.core.isEmpty()) 0.0 else (tp.doneCount.toDouble() / tp.core.size).coerceAtMost(1.0)
        return (base + (1 - base) * t * 0.7).toFloat().coerceIn(0f, 1f)
    }

    fun mood(h: Float): Pair<String, String> = when {
        h < 0.2f -> "Wilting" to "She's drooping. A few quests today will bring her back."
        h < 0.4f -> "Thirsty" to "Your flower needs some love. Knock out today's quests."
        h < 0.6f -> "Doing okay" to "Steady. Keep showing up and she'll start to bloom."
        h < 0.8f -> "Happy" to "Looking good! Your effort is showing."
        else -> "Full bloom" to "Thriving. This is what consistency looks like."
    }
}
