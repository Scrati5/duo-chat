package com.scrat.lovequests.data

data class Settings(
    val herName: String = "",
    val questsPerDay: Int = 3,
    val notificationsOn: Boolean = true,
    val morningMinutes: Int = 8 * 60,
    val eveningOn: Boolean = true,
    val eveningMinutes: Int = 20 * 60,
    val cycleOn: Boolean = true,
    val cycleLength: Int = 28,
    val periodLength: Int = 5,
    val disabledCats: Set<String> = emptySet(),
    val onboarded: Boolean = false,
    val myName: String = "",
    val linkCode: String = "",
    /** This phone only watches the partner's progress (no quests of its own). */
    val viewer: Boolean = false,
    val partnerAlerts: Boolean = true,
)

data class Assigned(
    val questId: String,
    val done: Boolean = false,
    val bonus: Boolean = false,
    val doneAt: Long = 0,
)

data class DayPlan(val day: Long, val items: List<Assigned>) {
    val core get() = items.filter { !it.bonus }
    val doneCount get() = items.count { it.done }
    val coreDone get() = core.count { it.done }
    val complete get() = core.isNotEmpty() && core.all { it.done }
}

data class AppState(
    val settings: Settings = Settings(),
    val installDay: Long = 0,
    val days: Map<Long, DayPlan> = emptyMap(),
    val periodStarts: List<Long> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val custom: List<Quest> = emptyList(),
    val notes: Map<String, String> = emptyMap(),
    /** Last edit time per note key, so linked phones can merge notes (newest wins). */
    val notesU: Map<String, Long> = emptyMap(),
    val partner: PartnerCard? = null,
) {
    val linked get() = settings.linkCode.isNotBlank()

    fun cycle(today: Long): CycleInfo? =
        if (!settings.cycleOn) null
        else CycleCalc.info(periodStarts, today, settings.cycleLength, settings.periodLength)
}

object Stats {
    fun totalDone(s: AppState) = s.days.values.sumOf { it.doneCount }

    /** Days in a row (ending today or yesterday) where every daily quest was done. */
    fun streak(s: AppState, today: Long): Int {
        var d = if (s.days[today]?.complete == true) today else today - 1
        var n = 0
        while (s.days[d]?.complete == true) { n++; d-- }
        return n
    }

    fun bestStreak(s: AppState): Int {
        var best = 0; var cur = 0; var prev = Long.MIN_VALUE
        for (d in s.days.keys.sorted()) {
            val ok = s.days[d]?.complete == true
            cur = if (ok) (if (prev == d - 1) cur + 1 else 1) else 0
            if (ok) prev = d
            best = maxOf(best, cur)
        }
        return best
    }

    fun byCategory(s: AppState, lib: Map<String, Quest>): Map<Category, Int> {
        val m = HashMap<Category, Int>()
        for (p in s.days.values) for (a in p.items) if (a.done) {
            val q = lib[a.questId] ?: continue
            m[q.category] = (m[q.category] ?: 0) + 1
        }
        return m
    }
}
