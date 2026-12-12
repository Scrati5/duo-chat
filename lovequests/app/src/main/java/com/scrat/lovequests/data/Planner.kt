package com.scrat.lovequests.data

import kotlin.random.Random

object Planner {
    private fun recentIds(s: AppState, day: Long, window: Int): Set<String> =
        s.days.filterKeys { it in (day - window) until day }.values.flatMap { p -> p.items.map { it.questId } }.toSet()

    fun pool(all: List<Quest>, s: AppState, phase: Phase?): List<Quest> = all.filter { q ->
        q.category.name !in s.settings.disabledCats &&
            (q.category != Category.CYCLE || (phase != null && (q.phases.isEmpty() || phase in q.phases)))
    }

    private fun weight(q: Quest, s: AppState, weekend: Boolean): Double {
        var w = 1.0
        if (q.id in s.favorites) w *= 3.0
        if (q.custom) w *= 2.0
        when (q.effort) {
            1 -> w *= 1.3
            3 -> w *= if (weekend) 1.4 else 0.35
        }
        return w
    }

    private fun pickWeighted(list: List<Quest>, rnd: Random, w: (Quest) -> Double): Quest? {
        if (list.isEmpty()) return null
        val ws = list.map { w(it) }
        var r = rnd.nextDouble() * ws.sum()
        for (i in list.indices) { r -= ws[i]; if (r <= 0) return list[i] }
        return list.last()
    }

    /** Picks today's quests: one phase-aware cycle quest when tracking, the rest spread across categories. */
    fun plan(all: List<Quest>, s: AppState, day: Long, phase: Phase?, weekend: Boolean, salt: Int = 0): List<Assigned> {
        val count = s.settings.questsPerDay.coerceIn(1, 8)
        val rnd = Random(day * 7919 + salt)
        val base = pool(all, s, phase)
        val recent = recentIds(s, day, 21)
        var avail = base.filter { it.id !in recent }
        if (avail.size < count * 3) avail = base
        val picked = ArrayList<Quest>()
        val usedCats = HashSet<Category>()
        if (phase != null) {
            pickWeighted(avail.filter { it.category == Category.CYCLE }, rnd) { weight(it, s, weekend) }?.let {
                picked += it; usedCats += it.category
            }
        }
        while (picked.size < count) {
            val left = avail.filter { it !in picked && it.category != Category.CYCLE }
            if (left.isEmpty()) break
            val q = pickWeighted(left, rnd) { weight(it, s, weekend) * (if (it.category in usedCats) 0.05 else 1.0) } ?: break
            picked += q; usedCats += q.category
        }
        return picked.map { Assigned(it.id) }
    }

    /** One more quest not already on today's list (swap or bonus). */
    fun another(all: List<Quest>, s: AppState, day: Long, phase: Phase?, exclude: Set<String>, salt: Int, sameCategory: Category? = null): Quest? {
        val rnd = Random(day * 104729 + salt * 31 + exclude.size)
        val base = pool(all, s, phase).filter { it.id !in exclude }
        val recent = recentIds(s, day, 21)
        var avail = base.filter { it.id !in recent }
        if (avail.isEmpty()) avail = base
        if (sameCategory != null) avail.filter { it.category == sameCategory }.takeIf { it.isNotEmpty() }?.let { avail = it }
        return pickWeighted(avail, rnd) { weight(it, s, false) }
    }
}
