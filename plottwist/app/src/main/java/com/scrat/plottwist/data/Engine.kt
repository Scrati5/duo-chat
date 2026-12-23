package com.scrat.plottwist.data

import java.util.Random

/** Turns the story bank, the show's own plot and the viewer's typed moves into episodes. Works with no network. */
object Engine {
    fun start(show: Show, seed: Int): Play {
        val scripted = Script.parse(show.script, show)
        val ep = scripted.firstOrNull() ?: build(show, seed, 1, Stats(), null)
        return Play(show.id, seed, listOf(Turn(ep)))
    }

    /** Applies what the viewer typed and returns the play with the next episode added. */
    fun advance(show: Show, play: Play, typed: String): Play {
        val move = Intents.read(typed, show)
        val stats = shift(play.stats, move)
        val ep = scriptedNext(show, play.current, typed) ?: build(show, play.seed, play.current.n + 1, stats, move)
        return append(play, typed, stats, ep)
    }

    fun append(play: Play, typed: String, stats: Stats, ep: Episode): Play {
        val old = play.turns.dropLast(1) + play.turns.last().copy(typed = typed)
        return play.copy(turns = old + Turn(ep), stats = stats)
    }

    /** Hand-written shows: follow the author's branches when the typed line matches one, otherwise the next written episode. */
    fun scriptedNext(show: Show, current: Episode, typed: String): Episode? {
        val eps = Script.parse(show.script, show)
        if (eps.isEmpty()) return null
        val i = closest(typed, current.choices, show)
        val jump = if (i != null) current.next.getOrNull(i) else null
        return eps.firstOrNull { it.n == (jump ?: (current.n + 1)) }
    }

    fun closest(typed: String, choices: List<String>, show: Show): Int? {
        if (choices.isEmpty()) return null
        fun words(s: String) = Regex("[a-z']{3,}").findAll(s.lowercase()).map { it.value }.toSet() - setOf("the", "and", "with", "him", "her")
        val t = words(typed)
        val ti = Intents.read(typed, show).intent
        val scored = choices.mapIndexed { i, c ->
            i to (words(c).count { it in t } * 2 + if (ti != Intent.OTHER && Intents.read(c, show).intent == ti) 1 else 0)
        }
        val best = scored.maxBy { it.second }
        return if (best.second > 0) best.first else null
    }

    fun shift(s: Stats, m: Move): Stats {
        val love = m.target == Role.LOVE
        val vil = m.target == Role.VILLAIN
        return when (m.intent) {
            Intent.CONFRONT -> if (love) s.plus(t = -1, h = 1) else s.plus(p = 1, d = 1)
            Intent.LIE -> if (vil) s.plus(p = 2) else s.plus(t = -2, p = 1)
            Intent.RUN -> s.plus(t = -1, p = -1, d = -1)
            Intent.ROMANCE -> if (vil) s.plus(t = -2, d = 1, h = -1) else s.plus(t = 1, h = 3)
            Intent.FORGIVE -> s.plus(t = 2, h = 1, d = -1)
            Intent.REVENGE -> s.plus(t = -1, p = 2, d = 2)
            Intent.INVESTIGATE -> s.plus(p = 1, d = 1)
            Intent.CONFESS -> s.plus(t = 2, h = 1)
            Intent.BARGAIN -> s.plus(p = 2)
            Intent.TRUST -> if (vil) s.plus(t = -1, d = 2) else s.plus(t = 2, h = 1)
            Intent.REFUSE -> if (love) s.plus(t = -2, h = -1) else s.plus(p = 1)
            Intent.FIGHT -> s.plus(p = 1, d = 3)
            Intent.PROTECT -> s.plus(t = 2, h = 1, d = 1)
            Intent.EXPOSE -> s.plus(p = 1, t = 1, d = -1)
            Intent.WAIT -> s.plus(p = 1)
            Intent.JOKE -> s.plus(h = 1, t = 1)
            Intent.OTHER -> s.plus(p = 1)
        }
    }

    fun endingFor(s: Stats, last: Intent): String = when {
        last == Intent.REVENGE && s.trust <= 0 -> "Shadow Ending"
        s.danger >= 5 && s.trust >= 2 -> "Tragic Ending"
        last == Intent.EXPOSE -> "Justice Ending"
        last == Intent.RUN || (last == Intent.REFUSE && s.heat <= 2) -> "Freedom Ending"
        s.trust <= -2 && s.power >= 3 -> "Shadow Ending"
        s.heat >= 3 && s.trust >= 0 -> "Love Ending"
        s.power >= 4 -> "Power Ending"
        s.trust <= -2 -> "Freedom Ending"
        else -> "Justice Ending"
    }

    fun build(show: Show, seed: Int, n: Int, stats: Stats, move: Move?): Episode {
        val rnd = Random(seed * 1000003L + n * 7919L + (move?.raw?.hashCode() ?: 0))
        val last = n >= show.seasonLength
        val ending = if (last) endingFor(stats, move?.intent ?: Intent.OTHER) else null
        val stage = ((n - 1) * 9 / maxOf(1, show.seasonLength - 1)).coerceIn(0, 8)
        val pool = if (ending != null) Beats.finales.getValue(ending) else Beats.stages[stage]
        val block = pool[pick(show, seed, n, pool.size)]

        val shots = ArrayList<Shot>()
        if (move != null) {
            move.spoken?.let { shots += Shot(Visual.HERO, show.hero.name, polish(it), Mood.HIT, "${show.hero.short} speaks with sudden resolve") }
            val r = Beats.reactions.getValue(move.intent)
            shots += parse(r[rnd.nextInt(r.size)], show, stats, move.target).shots
        }
        val main = parse(block, show, stats, null)
        shots += main.shots
        return Episode(n, main.title, shots, main.question, main.choices, ending)
    }

    // Different shows open with different takes, and a replay with a new seed moves to the next take.
    private fun pick(show: Show, seed: Int, n: Int, size: Int) = Math.floorMod(show.id.hashCode() * 31 + seed + n * 7, size)

    private fun polish(s: String): String {
        val t = s.trim().replaceFirstChar { it.uppercase() }
        return if (t.last() in ".!?\"") t else "$t."
    }

    private class Parsed(val title: String, val shots: List<Shot>, val question: String, val choices: List<String>)

    private val lineRe = Regex("^(?:\\(([thpd])([+-])\\)\\s*)?(hn|ln|vn|[ABhlvtcx])\\s*([!~_-])?\\s*(?:\\(([thpd])([+-])\\)\\s*)?([!~_-](?=\\s))?\\s*(.+)$")

    private fun parse(block: String, show: Show, stats: Stats, target: Role?): Parsed {
        var title = ""; var q = ""
        val choices = ArrayList<String>(); val shots = ArrayList<Shot>()
        val other = if (target == Role.VILLAIN) Role.VILLAIN else Role.LOVE
        for (raw in block.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            when {
                raw.startsWith("# ") -> title = raw.drop(2)
                raw.startsWith("Q ") -> q = fill(raw.drop(2), show)
                raw.startsWith("> ") -> choices += fill(raw.drop(2), show)
                else -> {
                    val m = lineRe.find(raw) ?: error("bad beat line: $raw")
                    val g = m.groupValues
                    val (sn, sv) = if (g[1].isNotEmpty()) g[1] to g[2] else g[5] to g[6]
                    if (sn.isNotEmpty()) {
                        val v = when (sn) { "t" -> stats.trust; "h" -> stats.heat; "p" -> stats.power; else -> stats.danger }
                        if (if (sv == "+") v <= 0 else v > 0) continue
                    }
                    val mood = when (g[4].ifEmpty { g[7] }) { "!" -> Mood.HIT; "~" -> Mood.SOFT; "_" -> Mood.SAD; "-" -> Mood.CALM; else -> Mood.TENSE }
                    shots += shot(if (g[3] == "x") (if (other == Role.LOVE) "l" else "v") else g[3], fill(g[8], show), mood, show)
                }
            }
        }
        return Parsed(title, shots, q, choices)
    }

    private fun shot(code: String, text: String, mood: Mood, s: Show): Shot = when (code) {
        "A" -> Shot(Visual.PLACE_A, null, text, mood, "wide establishing shot of ${s.placeA}")
        "B" -> Shot(Visual.PLACE_B, null, text, mood, "wide establishing shot of ${s.placeB}")
        "h" -> Shot(Visual.HERO, s.hero.name, text, mood, "close-up, ${s.hero.short} speaks")
        "l" -> Shot(Visual.LOVE, s.love.name, text, mood, "close-up, ${s.love.short} speaks")
        "v" -> Shot(Visual.VILLAIN, s.villain.name, text, mood, "close-up, ${s.villain.short} speaks")
        "hn" -> Shot(Visual.HERO, null, text, mood, text)
        "ln" -> Shot(Visual.LOVE, null, text, mood, text)
        "vn" -> Shot(Visual.VILLAIN, null, text, mood, text)
        "t" -> Shot(Visual.TWO, null, text, mood, text)
        else -> Shot(Visual.CLUE, null, text, mood, "insert shot of ${s.clue}")
    }

    /** "a brass key" on first sight, "the brass key" from then on. */
    private fun the(noun: String) = when {
        noun.startsWith("a ") -> "the " + noun.drop(2)
        noun.startsWith("an ") -> "the " + noun.drop(3)
        noun[0].isUpperCase() || Regex("^(the|her|his|room|lot|courtroom|someone|every|unsigned) ").containsMatchIn(noun) || noun.contains("'s ") && !noun.startsWith("ship") -> noun
        else -> "the $noun"
    }

    private val token = Regex("\\{(\\w+)\\}")

    fun fill(t: String, s: Show): String {
        val out = token.replace(t) {
            when (it.groupValues[1]) {
                "H" -> s.hero.short; "L" -> s.love.short; "V" -> s.villain.short
                "Ht" -> s.hero.they; "Ho" -> s.hero.them; "Hp" -> s.hero.their
                "Lt" -> s.love.they; "Lo" -> s.love.them; "Lp" -> s.love.their
                "Vt" -> s.villain.they; "Vo" -> s.villain.them; "Vp" -> s.villain.their
                "A" -> the(s.placeA); "B" -> the(s.placeB); "secret" -> s.secret; "scheme" -> s.scheme
                "myscheme" -> s.scheme.replace(Regex("\\b(his|her) own\\b"), "my own"); "theclue" -> the(s.clue)
                "clue" -> s.clue; "twist" -> s.twist; "logline" -> s.logline
                else -> error("unknown token ${it.value}")
            }
        }
        // Tokens can land at the start of a sentence: capitalise there, and tidy doubled full stops.
        return Regex("(^|[.!?:]\\s+)([a-zà-ÿ])").replace(out) { m ->
            if (m.groupValues[1].startsWith(":")) m.value else m.groupValues[1] + m.groupValues[2].uppercase()
        }.replace(Regex("([.!?])\\.(?=\\s|$)"), "$1")
    }
}
