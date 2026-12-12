package com.scrat.lovequests.data

enum class Phase(val code: String, val label: String, val emoji: String, val color: Long) {
    MENSTRUAL("M", "Period", "🩸", 0xFFE53950),
    FOLLICULAR("F", "Follicular", "🌱", 0xFF43A047),
    OVULATION("O", "Ovulation", "☀️", 0xFFFFA000),
    LUTEAL("L", "Luteal", "🍂", 0xFF8E24AA);

    companion object {
        fun ofCode(c: String): Phase? = entries.firstOrNull { it.code == c.trim().uppercase() }
    }
}

data class CycleInfo(
    val cycleDay: Int,          // 1-based
    val cycleLength: Int,
    val periodLength: Int,
    val phase: Phase,
    val lastStart: Long,        // epoch day
    val nextStart: Long,        // predicted epoch day
    val daysUntilNext: Int,
    val overdue: Boolean,       // past the predicted start with no new log
    val pms: Boolean,           // last ~5 days before predicted period
    val ovulationDay: Int,
)

object CycleCalc {
    /** Average of recent cycle lengths that look plausible, else the fallback. */
    fun averageLength(starts: List<Long>, fallback: Int): Int {
        val s = starts.distinct().sorted()
        val diffs = s.zipWithNext { a, b -> (b - a).toInt() }.filter { it in 18..60 }.takeLast(6)
        if (diffs.isEmpty()) return fallback.coerceIn(18, 60)
        return Math.round(diffs.average()).toInt().coerceIn(18, 60)
    }

    fun phaseForDay(cycleDay: Int, cycleLength: Int, periodLength: Int): Phase {
        val ov = (cycleLength - 14).coerceAtLeast(periodLength + 2)
        return when {
            cycleDay <= periodLength -> Phase.MENSTRUAL
            cycleDay < ov - 1 -> Phase.FOLLICULAR
            cycleDay <= ov + 1 -> Phase.OVULATION
            else -> Phase.LUTEAL
        }
    }

    fun info(starts: List<Long>, today: Long, fallbackLength: Int, periodLength: Int): CycleInfo? {
        val past = starts.filter { it <= today }.sorted()
        val last = past.lastOrNull() ?: return null
        val len = averageLength(starts, fallbackLength)
        val pLen = periodLength.coerceIn(2, 10)
        val since = (today - last).toInt()
        val overdue = since >= len
        // When overdue we keep counting past the predicted length rather than wrapping,
        // so the app shows "late" instead of pretending a new cycle started.
        val cycleDay = since + 1
        val effectiveDay = if (overdue) ((since % len) + 1) else cycleDay
        val phase = if (overdue) Phase.LUTEAL else phaseForDay(effectiveDay, len, pLen)
        val next = if (overdue) today else last + len
        val until = (next - today).toInt()
        return CycleInfo(
            cycleDay = cycleDay, cycleLength = len, periodLength = pLen, phase = phase,
            lastStart = last, nextStart = next, daysUntilNext = until, overdue = overdue,
            pms = !overdue && phase == Phase.LUTEAL && until in 1..5,
            ovulationDay = (len - 14).coerceAtLeast(pLen + 2),
        )
    }

    /** Predicted phase for any day (used by the calendar strip). */
    fun phaseOn(starts: List<Long>, day: Long, fallbackLength: Int, periodLength: Int): Phase? {
        val sorted = starts.sorted()
        val last = sorted.lastOrNull { it <= day } ?: return null
        val len = averageLength(starts, fallbackLength)
        val since = (day - last).toInt()
        val cd = (since % len) + 1
        return phaseForDay(cd, len, periodLength.coerceIn(2, 10))
    }
}
