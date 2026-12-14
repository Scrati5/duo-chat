package com.scrat.lovequests

import com.scrat.lovequests.data.*
import java.time.LocalDate

/** Offline fake data for screenshots / CI (am start --ez demo true --es screen today|cycle|library|her|settings|onboarding --es health low|mid|high). */
object Demo {
    fun seed(health: String, viewer: Boolean = false) {
        val t = Repo.today()
        val lib = Repo.builtIn
        val ratio = when (health) { "low" -> 0.0; "mid" -> 0.5; else -> 1.0 }
        var s = AppState(
            settings = Settings(herName = "Emma", onboarded = true, questsPerDay = 3),
            installDay = t - 30,
            periodStarts = listOf(t - 40, t - 12),
            notes = mapOf("coffee" to "Iced oat latte, 1 pump vanilla", "flower" to "Peonies", "birthday" to LocalDate.now().plusDays(23).minusYears(24).toString(),
                "snack" to "Sour gummies + salt & vinegar chips", "lovelang" to "Quality time, then words"),
            favorites = setOf(lib[3].id, lib[30].id),
        )
        val days = HashMap<Long, DayPlan>()
        for (k in 1..20) {
            val d = t - k
            val items = Planner.plan(lib, s, d, null, false)
            val n = (items.size * ratio).toInt()
            days[d] = DayPlan(d, items.mapIndexed { i, a -> a.copy(done = i < n) })
        }
        s = s.copy(days = days)
        val today = Planner.plan(lib, s, t, s.cycle(t)?.phase, false)
        val doneToday = when (health) { "low" -> 0; "mid" -> 1; else -> 2 }
        s = s.copy(days = days + (t to DayPlan(t, today.mapIndexed { i, a -> a.copy(done = i < doneToday) })))
        s = s.copy(settings = s.settings.copy(myName = "Alex", linkCode = "4421"))
        val card = PartnerCard.build(s, Repo.byId(), t, System.currentTimeMillis() - 4 * 60_000).copy(name = "Alex")
        s = if (viewer) s.copy(settings = s.settings.copy(viewer = true, myName = "Emma"), partner = card)
        else s.copy(partner = card.copy(name = "Emma", viewer = true))
        Repo.replaceForDemo(s)
    }
}
