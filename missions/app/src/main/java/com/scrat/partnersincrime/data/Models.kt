package com.scrat.partnersincrime.data

import org.json.JSONObject

enum class RewardCategory(val key: String, val label: String, val emoji: String, val color: Long, val presets: List<String>) {
    AFFECTION(
        "affection", "Affection", "❤️", 0xFFFF4F8B,
        listOf("Long hug", "10 kisses", "Cuddle session", "Back massage (15 min)", "Foot rub", "Love note", "Slow dance", "Compliment shower"),
    ),
    TIME(
        "time", "Time together", "⏳", 0xFF4AA8FF,
        listOf("Date night, your pick", "Movie night, your pick", "Sunset walk", "Breakfast in bed", "Phone-free evening", "Game night", "Picnic", "Day trip"),
    ),
    CHORES(
        "chores", "Chores", "🧹", 0xFF57D163,
        listOf("I do the dishes", "I cook dinner", "I do the laundry", "I clean the bathroom", "Trash duty for a week", "I make the bed for a week", "I run your errand", "Car wash"),
    ),
    TREAT(
        "treat", "Treats", "🍩", 0xFFFFC93C,
        listOf("Your favourite snack", "Coffee run", "Dessert of your choice", "Takeout, your pick", "Flowers", "Surprise gift"),
    ),
    CUSTOM("custom", "Custom", "⭐", 0xFFB388FF, emptyList());

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: CUSTOM
        /** Big-reward presets for when the love meter fills. */
        val JACKPOT_PRESETS = listOf(
            "Weekend getaway", "Spa day at home", "Fancy dinner out", "A whole day of yes", "Concert or show tickets",
            "Full-body massage (1 hour)", "Shopping trip, my treat", "No chores for a week",
        )
    }
}

enum class Role(val key: String, val title: String) {
    DOER("doer", "I do the missions"), GIVER("giver", "I give the missions");
    val other get() = if (this == DOER) GIVER else DOER
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } }
}

object MissionStatus {
    const val ACTIVE = "active"
    const val DONE = "done"           // completed, reward owed by the giver
    const val REDEEMED = "redeemed"   // reward delivered
    const val CANCELLED = "cancelled"
    fun rank(s: String) = when (s) { ACTIVE -> 0; DONE -> 1; REDEEMED -> 2; CANCELLED -> 3; else -> 0 }
}

const val LOVE_METER_MAX = 150

data class Mission(
    val id: String,
    val title: String,
    val briefing: String,
    val creatorUid: String,
    val assigneeUid: String,
    val rewardCategory: RewardCategory,
    val rewardText: String,
    val love: Int,
    val lat: Double?,
    val lng: Double?,
    val radiusM: Int,
    val mustBeThere: Boolean,
    val deadlineMs: Long?,
    val status: String,
    val createdMs: Long,
    val completedMs: Long?,
    val cashInMs: Long?,
    val redeemedMs: Long?,
    val updatedMs: Long = createdMs,
) {
    val hasLocation get() = lat != null && lng != null
    val points get() = love
    val isActive get() = status == MissionStatus.ACTIVE
    val rewardOwed get() = status == MissionStatus.DONE && rewardText.isNotBlank()
    val countsLove get() = status == MissionStatus.DONE || status == MissionStatus.REDEEMED

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("ti", title); put("br", briefing); put("cr", creatorUid); put("as", assigneeUid)
        put("rc", rewardCategory.key); put("rt", rewardText); put("lv", love)
        lat?.let { put("la", it) }; lng?.let { put("ln", it) }
        put("ra", radiusM); put("mb", mustBeThere); deadlineMs?.let { put("dl", it) }
        put("st", status); put("c", createdMs); completedMs?.let { put("cm", it) }; cashInMs?.let { put("ci", it) }
        redeemedMs?.let { put("rd", it) }; put("u", updatedMs)
    }

    companion object {
        fun fromJson(j: JSONObject) = Mission(
            j.getString("id"), j.optString("ti"), j.optString("br"), j.optString("cr", "giver"), j.optString("as", "doer"),
            RewardCategory.of(j.optString("rc")), j.optString("rt"), j.optInt("lv", 10),
            if (j.has("la")) j.getDouble("la") else null, if (j.has("ln")) j.getDouble("ln") else null,
            j.optInt("ra", 75), j.optBoolean("mb", false), if (j.has("dl")) j.getLong("dl") else null,
            j.optString("st", MissionStatus.ACTIVE), j.optLong("c"), if (j.has("cm")) j.getLong("cm") else null,
            if (j.has("ci")) j.getLong("ci") else null, if (j.has("rd")) j.getLong("rd") else null, j.optLong("u"),
        )

        /** Status only moves forward; within a status the newest edit wins. Timestamps merge as max. */
        fun merge(a: Mission?, b: Mission): Mission {
            if (a == null) return b
            val (win, lose) = when {
                MissionStatus.rank(b.status) != MissionStatus.rank(a.status) ->
                    if (MissionStatus.rank(b.status) > MissionStatus.rank(a.status)) b to a else a to b
                b.updatedMs >= a.updatedMs -> b to a
                else -> a to b
            }
            return win.copy(
                completedMs = win.completedMs ?: lose.completedMs,
                cashInMs = win.cashInMs ?: lose.cashInMs,
                redeemedMs = win.redeemedMs ?: lose.redeemedMs,
                updatedMs = maxOf(a.updatedMs, b.updatedMs),
            )
        }
    }
}

data class NewMission(
    val title: String,
    val briefing: String,
    val rewardCategory: RewardCategory,
    val rewardText: String,
    val love: Int,
    val lat: Double?,
    val lng: Double?,
    val radiusM: Int,
    val mustBeThere: Boolean,
    val deadlineMs: Long?,
)

/** One filled love meter: n is 0 for the first fill, 1 for the second... */
data class Jackpot(val n: Int, val reward: String, val claimedMs: Long?, val deliveredMs: Long?) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("n", n); put("rw", reward); claimedMs?.let { put("cl", it) }; deliveredMs?.let { put("dv", it) }
    }
    companion object {
        fun fromJson(j: JSONObject) = Jackpot(j.getInt("n"), j.optString("rw"), if (j.has("cl")) j.getLong("cl") else null, if (j.has("dv")) j.getLong("dv") else null)
        fun merge(a: Jackpot?, b: Jackpot): Jackpot = if (a == null) b else Jackpot(
            b.n, if (b.deliveredMs != null && a.deliveredMs == null) b.reward else a.reward.ifBlank { b.reward },
            a.claimedMs ?: b.claimedMs, a.deliveredMs ?: b.deliveredMs,
        )
    }
}

/** Settings either phone can change; newest wins. */
data class Shared(
    val jackpotReward: String = "",
    val jackpotUpdated: Long = 0,
    val doerName: String = "",
    val giverName: String = "",
    val namesUpdatedDoer: Long = 0,
    val namesUpdatedGiver: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("jr", jackpotReward); put("ju", jackpotUpdated); put("dn", doerName); put("gn", giverName)
        put("du", namesUpdatedDoer); put("gu", namesUpdatedGiver)
    }
    fun merge(o: Shared) = Shared(
        if (o.jackpotUpdated > jackpotUpdated) o.jackpotReward else jackpotReward, maxOf(jackpotUpdated, o.jackpotUpdated),
        if (o.namesUpdatedDoer > namesUpdatedDoer) o.doerName else doerName,
        if (o.namesUpdatedGiver > namesUpdatedGiver) o.giverName else giverName,
        maxOf(namesUpdatedDoer, o.namesUpdatedDoer), maxOf(namesUpdatedGiver, o.namesUpdatedGiver),
    )
    companion object {
        fun fromJson(j: JSONObject) = Shared(j.optString("jr"), j.optLong("ju"), j.optString("dn"), j.optString("gn"), j.optLong("du"), j.optLong("gu"))
    }
}

/** Everything both phones agree on. Merging is order-independent, so messages can arrive in any order or twice. */
data class CrewData(
    val missions: Map<String, Mission> = emptyMap(),
    val jackpots: Map<Int, Jackpot> = emptyMap(),
    val shared: Shared = Shared(),
) {
    fun merge(o: CrewData): CrewData {
        val m = missions.toMutableMap(); o.missions.values.forEach { m[it.id] = Mission.merge(m[it.id], it) }
        val j = jackpots.toMutableMap(); o.jackpots.values.forEach { j[it.n] = Jackpot.merge(j[it.n], it) }
        return CrewData(m, j, shared.merge(o.shared))
    }

    val totalLove get() = missions.values.filter { it.countsLove }.sumOf { it.love }
    val delivered get() = jackpots.values.count { it.deliveredMs != null }
    /** Number of filled meters whose big reward hasn't been delivered yet. */
    val pendingJackpots get() = (totalLove / LOVE_METER_MAX - delivered).coerceAtLeast(0)
    val meter get() = if (pendingJackpots > 0) LOVE_METER_MAX else (totalLove - delivered * LOVE_METER_MAX).coerceIn(0, LOVE_METER_MAX)
    val currentJackpot get() = jackpots[delivered]

    fun toJson(): JSONObject = JSONObject().apply {
        put("m", org.json.JSONArray().apply { missions.values.forEach { put(it.toJson()) } })
        put("j", org.json.JSONArray().apply { jackpots.values.forEach { put(it.toJson()) } })
        put("s", shared.toJson())
    }

    companion object {
        fun fromJson(j: JSONObject): CrewData {
            val ms = j.optJSONArray("m"); val js = j.optJSONArray("j")
            return CrewData(
                (0 until (ms?.length() ?: 0)).map { Mission.fromJson(ms!!.getJSONObject(it)) }.associateBy { it.id },
                (0 until (js?.length() ?: 0)).map { Jackpot.fromJson(js!!.getJSONObject(it)) }.associateBy { it.n },
                j.optJSONObject("s")?.let { Shared.fromJson(it) } ?: Shared(),
            )
        }
    }
}

data class Profile(val uid: String, val name: String)

data class Couple(val id: String, val me: Profile, val partner: Profile, val role: Role)

data class Presence(val uid: String, val lat: Double, val lng: Double, val heading: Float, val updatedMs: Long)
