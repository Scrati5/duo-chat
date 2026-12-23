package com.scrat.plottwist.ai

import com.scrat.plottwist.data.*
import org.json.JSONObject

/** Prompts for the AI writers' room, and the parsing of what comes back. No network in here. */
object Writer {
    private const val STYLE = """You write addictive vertical micro-dramas: 60 to 90 second episodes, a hook in the first line, short punchy dialogue, a reversal every few lines, big emotion, and a cliffhanger at the end. Every character is an adult. Keep it PG-13: kisses and danger are fine, no explicit sex or gore."""

    fun episodePrompt(show: Show, play: Play, typed: String, stats: Stats): String {
        val n = play.current.n + 1
        val last = n >= show.seasonLength
        val history = play.turns.joinToString("\n") { t ->
            "Episode ${t.episode.n} \"${t.episode.title}\": " + (if (t === play.turns.last()) t.episode.shots.joinToString(" ") { s -> (s.speaker?.let { "$it: " } ?: "") + s.line } else t.episode.shots.takeLast(4).joinToString(" ") { it.line }.take(420)) +
                (t.typed?.let { "\n  VIEWER DECIDED: $it" } ?: "")
        }
        return """$STYLE
This one is interactive: the viewer plays ${show.hero.name} and types what happens next. Their words are law. Show the action or line they typed happening in the first two shots, take it seriously even when it is strange, and let it truly change the plot, who is allied with whom, and what is possible later. Never undo it.

SHOW: ${show.title} (${show.genre.label}). ${show.logline}
HERO: ${show.hero.name}, ${show.hero.look}
LOVE INTEREST: ${show.love.name}, ${show.love.look}
ANTAGONIST: ${show.villain.name}, ${show.villain.look}, who plans to ${show.scheme}
LOCATIONS: ${show.placeA}; ${show.placeB}
KEY OBJECT: ${show.clue}
SECRET (reveal around the middle): ${show.secret}
TWIST (reveal near the end): ${show.twist}
STATE from -6 to 6: trust ${stats.trust}, passion ${stats.heat}, power ${stats.power}, danger ${stats.danger}

STORY SO FAR
$history
  VIEWER DECIDED: $typed

Write episode $n of ${show.seasonLength}. ${if (last) "This is the finale: resolve the story in a way the viewer's choices earned, and set \"ending\" to a short name for this ending." else "End on a cliffhanger that begs for a decision."}
Return only JSON: {"title":string,"shots":[{"visual":"HERO|LOVE|VILLAIN|TWO|PLACE_A|PLACE_B|CLUE","speaker":"hero|love|villain|narrator","line":string,"mood":"CALM|TENSE|HIT|SOFT|SAD","action":string}],"question":string,"choices":[string,string,string]${if (last) ",\"ending\":string" else ""}}
Use 9 to 13 shots. "line" is what is heard, at most 20 words. "action" describes what the camera sees, in one sentence, for a video model. A speaking character is on screen. Choices are short, bold and clearly different."""
    }

    fun parseEpisode(json: String, show: Show, n: Int): Episode {
        val o = JSONObject(clean(json))
        val shots = o.getJSONArray("shots").objects().mapNotNull { s ->
            val line = s.optString("line").trim(); if (line.isEmpty()) return@mapNotNull null
            val role = when (s.optString("speaker").lowercase()) { "hero", show.hero.name.lowercase() -> Role.HERO; "love", show.love.name.lowercase() -> Role.LOVE; "villain", show.villain.name.lowercase() -> Role.VILLAIN; else -> null }
            val visual = role?.let { Visual.valueOf(it.name) } ?: Visual.entries.firstOrNull { it.name == s.optString("visual").uppercase() } ?: Visual.PLACE_A
            Shot(visual, role?.let { show.person(it).name }, line, Mood.entries.firstOrNull { it.name == s.optString("mood").uppercase() } ?: Mood.TENSE, s.optString("action"))
        }
        require(shots.size >= 3) { "the episode came back too short" }
        val ending = if (n >= show.seasonLength) o.optString("ending").ifBlank { "The End" } else null
        val choices = (o.optJSONArray("choices")?.strings() ?: emptyList()).filter { it.isNotBlank() }.take(4)
        return Episode(n, o.optString("title").ifBlank { "Episode $n" }, shots, o.optString("question").ifBlank { "What do you do?" }, choices, ending, byAi = true)
    }

    fun showPrompt(idea: String, genre: Genre): String = """$STYLE
Invent an original show from this idea: "$idea". Genre: ${genre.label}. Do not reuse characters or titles from existing films, series or books, and do not use real people.
Return only JSON: {"title":string,"logline":string of 2 short sentences,"hero":{"name":string,"gender":"f|m","look":string},"love":{...},"villain":{...},"placeA":noun phrase,"placeB":noun phrase,"secret":a full clause without a final full stop,"scheme":what the villain plans, starting with a bare verb,"clue":noun phrase for a mysterious object,"twist":a full clause without a final full stop}
"look" gives adult age, hair, and a fixed outfit in under 20 words."""

    fun scriptPrompt(show: Show, episodes: Int): String = """$STYLE
Write the first $episodes episodes of this show as an interactive script.
${show.title} (${show.genre.label}): ${show.logline}
Hero ${show.hero.name}. Love interest ${show.love.name}. Villain ${show.villain.name}, who plans to ${show.scheme}. Places: ${show.placeA}; ${show.placeB}. Object: ${show.clue}. Secret: ${show.secret}. Twist: ${show.twist}.
Use exactly this plain text format and nothing else:
EPISODE 1: Title
* narration line
${show.hero.short.uppercase()} (angry): dialogue
? question to the viewer
> choice -> episode number
> choice -> episode number
Write 8 to 12 lines per episode. Branches must point at episodes you write. Finales have a line END: name of ending instead of choices."""

    fun parseShow(json: String, base: Show): Show {
        val o = JSONObject(clean(json))
        fun p(k: String, old: Person): Person {
            val j = o.optJSONObject(k) ?: return old
            val g = if (j.optString("gender").startsWith("m")) 'm' else 'f'
            return old.copy(name = j.optString("name").ifBlank { old.name }, gender = g, look = j.optString("look"))
        }
        fun s(k: String, old: String) = o.optString(k).trim().trimEnd('.').ifBlank { old }
        return base.copy(title = s("title", base.title), logline = o.optString("logline").ifBlank { base.logline }, hero = p("hero", base.hero), love = p("love", base.love), villain = p("villain", base.villain),
            placeA = s("placeA", base.placeA), placeB = s("placeB", base.placeB), secret = s("secret", base.secret), scheme = s("scheme", base.scheme).removePrefix("to "), clue = s("clue", base.clue), twist = s("twist", base.twist))
    }

    private fun clean(s: String): String { val a = s.indexOf('{'); val b = s.lastIndexOf('}'); require(a >= 0 && b > a) { "the AI did not return a story" }; return s.substring(a, b + 1) }

    /** One shot, described for the video model. Starts from the character's still so that faces stay the same. */
    fun filmPrompt(show: Show, shot: Shot, seconds: Int): String {
        val who = when (shot.visual) {
            Visual.HERO -> show.hero.look; Visual.LOVE -> show.love.look; Visual.VILLAIN -> show.villain.look
            Visual.TWO -> "${show.hero.look}; and ${show.love.look}"
            else -> ""
        }
        val say = if (shot.speaker != null) "The character looks just off camera and says, with real emotion: \"${shot.line}\" Lips match the words. No other speech." else "Nobody speaks. Only ambient sound."
        val mood = when (shot.mood) { Mood.HIT -> "explosive, shocking"; Mood.SOFT -> "intimate, tender"; Mood.SAD -> "heartbroken"; Mood.CALM -> "cold, controlled"; Mood.TENSE -> "tense" }
        val where = if (shot.visual == Visual.PLACE_B) show.placeB else show.placeA
        return "One continuous $seconds second vertical shot from a glossy live-action short drama. ${if (who.isNotEmpty()) "Character: $who. " else ""}Location: $where. Action: ${shot.action.ifBlank { shot.line }}. $say Mood: $mood. ${show.tone}. Cinematic lighting, shallow depth of field, slow push-in. No subtitles, no captions, no text, no music."
    }

    fun seconds(shot: Shot): Int = (shot.line.split(Regex("\\s+")).size / 2.4 + 1.2).toInt().coerceIn(3, 9)

    /** The moments worth paying for: the viewer's own move first, then the big hits, spread over the episode. */
    fun keyShots(e: Episode, count: Int): List<Int> {
        if (count >= e.shots.size) return e.shots.indices.toList()
        val scored = e.shots.indices.map { i ->
            val s = e.shots[i]
            i to (if (i == 0) 5 else 0) + (if (s.mood == Mood.HIT) 3 else 0) + (if (s.speaker != null) 2 else 0) + (if (i == e.shots.lastIndex) 3 else 0) + (if (s.visual == Visual.TWO) 1 else 0)
        }
        val out = ArrayList<Int>()
        for ((i, _) in scored.sortedByDescending { it.second }) { if (out.size < count && out.none { kotlin.math.abs(it - i) < 2 }) out += i }
        return out.sorted()
    }
}
