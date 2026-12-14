package com.scrat.lovequests.data

import org.json.JSONArray
import org.json.JSONObject

object Codec {
    fun encode(s: AppState): String {
        val o = JSONObject()
        val st = s.settings
        o.put("settings", JSONObject().apply {
            put("herName", st.herName); put("questsPerDay", st.questsPerDay)
            put("notificationsOn", st.notificationsOn); put("morningMinutes", st.morningMinutes)
            put("eveningOn", st.eveningOn); put("eveningMinutes", st.eveningMinutes)
            put("cycleOn", st.cycleOn); put("cycleLength", st.cycleLength); put("periodLength", st.periodLength)
            put("disabledCats", JSONArray(st.disabledCats.toList())); put("onboarded", st.onboarded)
            put("myName", st.myName); put("linkCode", st.linkCode); put("viewer", st.viewer); put("partnerAlerts", st.partnerAlerts)
        })
        o.put("installDay", s.installDay)
        o.put("days", JSONArray().apply {
            for (p in s.days.values.sortedBy { it.day }) put(JSONObject().apply {
                put("day", p.day)
                put("items", JSONArray().apply {
                    for (a in p.items) put(JSONObject().apply {
                        put("id", a.questId); put("done", a.done); put("bonus", a.bonus); put("at", a.doneAt)
                    })
                })
            })
        })
        o.put("periodStarts", JSONArray(s.periodStarts))
        o.put("favorites", JSONArray(s.favorites.toList()))
        o.put("custom", JSONArray().apply {
            for (q in s.custom) put(JSONObject().apply {
                put("id", q.id); put("cat", q.category.name); put("effort", q.effort); put("title", q.title); put("tip", q.tip)
            })
        })
        o.put("notes", JSONObject(s.notes as Map<*, *>))
        o.put("notesU", JSONObject(s.notesU as Map<*, *>))
        s.partner?.let { o.put("partner", it.toJson()) }
        return o.toString()
    }

    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
    private fun JSONArray?.longs(): List<Long> = if (this == null) emptyList() else (0 until length()).map { getLong(it) }

    fun decode(text: String): AppState {
        val o = JSONObject(text)
        val d = Settings()
        val so = o.optJSONObject("settings") ?: JSONObject()
        val settings = Settings(
            herName = so.optString("herName", d.herName),
            questsPerDay = so.optInt("questsPerDay", d.questsPerDay),
            notificationsOn = so.optBoolean("notificationsOn", d.notificationsOn),
            morningMinutes = so.optInt("morningMinutes", d.morningMinutes),
            eveningOn = so.optBoolean("eveningOn", d.eveningOn),
            eveningMinutes = so.optInt("eveningMinutes", d.eveningMinutes),
            cycleOn = so.optBoolean("cycleOn", d.cycleOn),
            cycleLength = so.optInt("cycleLength", d.cycleLength),
            periodLength = so.optInt("periodLength", d.periodLength),
            disabledCats = so.optJSONArray("disabledCats").strings().toSet(),
            onboarded = so.optBoolean("onboarded", false),
            myName = so.optString("myName", ""),
            linkCode = so.optString("linkCode", ""),
            viewer = so.optBoolean("viewer", false),
            partnerAlerts = so.optBoolean("partnerAlerts", true),
        )
        val days = HashMap<Long, DayPlan>()
        o.optJSONArray("days")?.let { arr ->
            for (i in 0 until arr.length()) {
                val po = arr.getJSONObject(i)
                val items = po.optJSONArray("items")?.let { ia ->
                    (0 until ia.length()).map { j ->
                        val a = ia.getJSONObject(j)
                        Assigned(a.getString("id"), a.optBoolean("done"), a.optBoolean("bonus"), a.optLong("at"))
                    }
                } ?: emptyList()
                days[po.getLong("day")] = DayPlan(po.getLong("day"), items)
            }
        }
        val custom = o.optJSONArray("custom")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val q = arr.getJSONObject(i)
                val cat = Category.of(q.optString("cat")) ?: return@mapNotNull null
                Quest(q.getString("id"), cat, q.optInt("effort", 1), emptySet(), q.optString("title"), q.optString("tip"), custom = true)
            }
        } ?: emptyList()
        val notes = HashMap<String, String>()
        o.optJSONObject("notes")?.let { n -> for (k in n.keys()) notes[k] = n.optString(k) }
        val notesU = HashMap<String, Long>()
        o.optJSONObject("notesU")?.let { n -> for (k in n.keys()) notesU[k] = n.optLong(k) }
        val partner = o.optJSONObject("partner")?.let { runCatching { PartnerCard.fromJson(it) }.getOrNull() }
        return AppState(
            settings = settings,
            installDay = o.optLong("installDay", 0),
            days = days,
            periodStarts = o.optJSONArray("periodStarts").longs().distinct().sorted(),
            favorites = o.optJSONArray("favorites").strings().toSet(),
            custom = custom,
            notes = notes,
            notesU = notesU,
            partner = partner,
        )
    }
}
