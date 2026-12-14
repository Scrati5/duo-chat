package com.scrat.lovequests.data

import org.json.JSONArray
import org.json.JSONObject

data class CardQuest(val title: String, val emoji: String, val category: String, val done: Boolean, val bonus: Boolean)
data class CardDay(val day: Long, val done: Int, val total: Int)
data class CardDone(val day: Long, val title: String, val emoji: String)

/** What a linked phone shows about the other phone: its quest progress, flower and streaks. */
data class PartnerCard(
    val name: String,
    val viewer: Boolean,
    val herName: String,
    val day: Long,
    val health: Float,
    val streak: Int,
    val best: Int,
    val total: Int,
    val today: List<CardQuest>,
    val week: List<CardDay>,
    val recent: List<CardDone>,
    val sentAt: Long,
    val receivedAt: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name); put("viewer", viewer); put("her", herName); put("day", day)
        put("health", health.toDouble()); put("streak", streak); put("best", best); put("total", total)
        put("today", JSONArray().apply { today.forEach { put(JSONObject().put("t", it.title).put("e", it.emoji).put("c", it.category).put("d", it.done).put("b", it.bonus)) } })
        put("week", JSONArray().apply { week.forEach { put(JSONArray().put(it.day).put(it.done).put(it.total)) } })
        put("recent", JSONArray().apply { recent.forEach { put(JSONArray().put(it.day).put(it.title).put(it.emoji)) } })
        put("sent", sentAt); put("rcv", receivedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): PartnerCard {
            val t = o.optJSONArray("today") ?: JSONArray()
            val w = o.optJSONArray("week") ?: JSONArray()
            val r = o.optJSONArray("recent") ?: JSONArray()
            return PartnerCard(
                name = o.optString("name"), viewer = o.optBoolean("viewer"), herName = o.optString("her"), day = o.optLong("day"),
                health = o.optDouble("health", 0.6).toFloat(), streak = o.optInt("streak"), best = o.optInt("best"), total = o.optInt("total"),
                today = (0 until t.length()).map { i -> t.getJSONObject(i).let { CardQuest(it.optString("t"), it.optString("e"), it.optString("c"), it.optBoolean("d"), it.optBoolean("b")) } },
                week = (0 until w.length()).map { i -> w.getJSONArray(i).let { CardDay(it.getLong(0), it.getInt(1), it.getInt(2)) } },
                recent = (0 until r.length()).map { i -> r.getJSONArray(i).let { CardDone(it.getLong(0), it.getString(1), it.getString(2)) } },
                sentAt = o.optLong("sent"), receivedAt = o.optLong("rcv"),
            )
        }

        fun build(s: AppState, lib: Map<String, Quest>, today: Long, now: Long): PartnerCard {
            val plan = s.days[today]
            return PartnerCard(
                name = s.settings.myName, viewer = s.settings.viewer, herName = s.settings.herName, day = today,
                health = Flower.health(s, today), streak = Stats.streak(s, today), best = Stats.bestStreak(s), total = Stats.totalDone(s),
                today = plan?.items?.mapNotNull { a -> lib[a.questId]?.let { CardQuest(it.title, it.category.emoji, it.category.label, a.done, a.bonus) } } ?: emptyList(),
                week = (6 downTo 0).map { k -> val d = today - k; val p = s.days[d]; CardDay(d, p?.doneCount ?: 0, p?.core?.size ?: 0) },
                recent = s.days.values.sortedByDescending { it.day }.asSequence()
                    .flatMap { p -> p.items.filter { it.done }.sortedByDescending { it.doneAt }.mapNotNull { a -> lib[a.questId]?.let { CardDone(p.day, it.title, it.category.emoji) } } }
                    .take(12).toList(),
                sentAt = now,
            )
        }
    }
}
