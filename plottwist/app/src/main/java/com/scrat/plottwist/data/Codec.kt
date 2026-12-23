package com.scrat.plottwist.data

import org.json.JSONArray
import org.json.JSONObject

data class Settings(
    val key: String = "",
    val aiStory: Boolean = true,
    val aiVoices: Boolean = true,
    val voices: Boolean = true,
    val music: Boolean = true,
    val film: Boolean = true,
    val filmToken: String = "",
    /** When the free filming allowance opens again, 0 while there is some left. */
    val filmAgain: Long = 0,
    /** When the first scene of the current allowance was filmed. */
    val filmFirst: Long = 0,
)

data class AppState(
    val settings: Settings = Settings(),
    val custom: List<Show> = emptyList(),
    val plays: Map<String, Play> = emptyMap(),
    val liked: Set<String> = emptySet(),
    val endings: Map<String, Set<String>> = emptyMap(),
    val journeys: Map<String, Journey> = emptyMap(),
)

object Codec {
    fun show(s: Show): JSONObject = JSONObject().put("id", s.id).put("pack", s.pack).put("genre", s.genre.code).put("title", s.title).put("logline", s.logline)
        .put("hero", person(s.hero)).put("love", person(s.love)).put("villain", person(s.villain)).put("a", s.placeA).put("b", s.placeB)
        .put("secret", s.secret).put("scheme", s.scheme).put("clue", s.clue).put("twist", s.twist).put("script", s.script).put("tone", s.tone).put("len", s.seasonLength)

    fun show(o: JSONObject) = Show(
        o.getString("id"), o.optInt("pack", 1), Genre.of(o.optString("genre")), o.getString("title"), o.optString("logline"),
        person(o.getJSONObject("hero")), person(o.getJSONObject("love")), person(o.getJSONObject("villain")), o.optString("a"), o.optString("b"),
        o.optString("secret"), o.optString("scheme"), o.optString("clue"), o.optString("twist"), true, o.optString("script"), o.optString("tone"), o.optInt("len", 10).coerceIn(3, 30),
    )

    private fun person(p: Person) = JSONObject().put("name", p.name).put("g", p.gender.toString()).put("look", p.look)
        .apply { p.face?.let { put("fp", it.pack); put("fr", it.role.name) } }

    private fun person(o: JSONObject) = Person(o.getString("name"), if (o.optString("g") == "m") 'm' else 'f', o.optString("look"),
        if (o.has("fp")) FaceRef(o.getInt("fp"), Role.valueOf(o.getString("fr"))) else null)

    fun episode(e: Episode): JSONObject = JSONObject().put("n", e.n).put("title", e.title).put("q", e.question).put("choices", JSONArray(e.choices)).put("ai", e.byAi)
        .put("next", JSONArray(e.next.map { it ?: 0 }))
        .put("shots", JSONArray(e.shots.map { s -> JSONObject().put("v", s.visual.name).put("l", s.line).put("m", s.mood.name).put("a", s.action).apply { s.speaker?.let { put("s", it) } } }))
        .apply { e.ending?.let { put("end", it) } }

    fun episode(o: JSONObject) = Episode(
        o.getInt("n"), o.optString("title"),
        o.getJSONArray("shots").objects().map { Shot(Visual.valueOf(it.getString("v")), if (it.has("s")) it.getString("s") else null, it.getString("l"), Mood.valueOf(it.getString("m")), it.optString("a")) },
        o.optString("q"), o.getJSONArray("choices").strings(), if (o.has("end")) o.getString("end") else null, o.optBoolean("ai"),
        o.optJSONArray("next")?.let { a -> (0 until a.length()).map { i -> a.getInt(i).takeIf { it > 0 } } } ?: emptyList(),
    )

    private fun play(p: Play) = JSONObject().put("id", p.showId).put("seed", p.seed).put("u", p.updated)
        .put("st", JSONArray(listOf(p.stats.trust, p.stats.heat, p.stats.power, p.stats.danger)))
        .put("turns", JSONArray(p.turns.map { t -> JSONObject().put("e", episode(t.episode)).apply { t.typed?.let { put("t", it) } } }))

    private fun play(o: JSONObject): Play {
        val s = o.getJSONArray("st")
        return Play(o.getString("id"), o.getInt("seed"), o.getJSONArray("turns").objects().map { Turn(episode(it.getJSONObject("e")), if (it.has("t")) it.getString("t") else null) },
            Stats(s.getInt(0), s.getInt(1), s.getInt(2), s.getInt(3)), o.optLong("u"))
    }

    fun encode(a: AppState): String = JSONObject()
        .put("settings", a.settings.run { JSONObject().put("key", key).put("aiStory", aiStory).put("aiVoices", aiVoices).put("voices", voices).put("music", music).put("film", film).put("filmToken", filmToken).put("filmAgain", filmAgain).put("filmFirst", filmFirst) })
        .put("custom", JSONArray(a.custom.map(::show))).put("plays", JSONArray(a.plays.values.map(::play))).put("liked", JSONArray(a.liked.toList()))
        .put("endings", JSONObject().apply { a.endings.forEach { (k, v) -> put(k, JSONArray(v.toList())) } })
        .put("journeys", JSONArray(a.journeys.values.map { JSONObject().put("id", it.id).put("path", JSONArray(it.path)).put("said", JSONArray(it.said)).put("trust", it.trust).put("done", it.done).put("u", it.updated) })).toString()

    fun decode(t: String): AppState {
        val o = JSONObject(t); val s = o.getJSONObject("settings"); val e = o.getJSONObject("endings")
        return AppState(
            Settings(s.optString("key"), s.optBoolean("aiStory", true), s.optBoolean("aiVoices", true), s.optBoolean("voices", true), s.optBoolean("music", true),
                s.optBoolean("film", true), s.optString("filmToken"), s.optLong("filmAgain"), s.optLong("filmFirst")),
            o.getJSONArray("custom").objects().map(::show), o.getJSONArray("plays").objects().map(::play).associateBy { it.showId }, o.getJSONArray("liked").strings().toSet(),
            e.keys().asSequence().associateWith { e.getJSONArray(it).strings().toSet() },
            (o.optJSONArray("journeys") ?: JSONArray()).objects().map { j -> Journey(j.getString("id"), j.getJSONArray("path").let { a -> List(a.length()) { a.getInt(it) } }.ifEmpty { listOf(1) }, j.getJSONArray("said").strings(), j.optInt("trust"), j.optBoolean("done"), j.optLong("u")) }.associateBy { it.id },
        )
    }
}

internal fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
internal fun JSONArray.strings() = (0 until length()).map { getString(it) }
