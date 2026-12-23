package com.scrat.plottwist.data

/** A written original: a fixed cast who look at the viewer, episodes that branch, and moments where they wait for an answer. */
data class Original(
    val id: String, val title: String, val genre: Genre, val logline: String, val you: String,
    val cast: Map<Char, Person>, val episodes: Map<Int, Part>, private val calls: Map<Char, String>,
    /** What each character knows and is like. Only the live conversation reads it. */
    val knows: Map<Char, String> = emptyMap(),
) {
    class Part(val n: Int, val title: String, val lines: List<Line>, val question: String, val choices: List<Pair<String, Int>>, val ending: String?)

    /** One line of film. [id] names its clip. The reactions to an answer are lines too, and only one of the three is played. */
    data class Line(val id: String, val who: Char, val mood: String, val text: String, val kind: Kind)
    enum class Kind { TELL, SAY, ASK, WARM, COLD, OTHER }

    /** What the captions call a character: the name that the script uses for them. */
    fun name(c: Char) = calls[c] ?: cast[c]?.name ?: ""

    /** Who a typed deed is aimed at: the one it names, or the last one of that sex to have spoken in [ep], and otherwise [now]. */
    fun target(typed: String, ep: Part, now: Char): Char {
        val t = typed.lowercase(); fun has(w: String) = Regex("(?<![a-z])${Regex.escape(w.lowercase())}(?![a-z])").containsMatchIn(t)
        cast.keys.firstOrNull { c -> has(name(c)) || cast.getValue(c).name.split(' ').any { it.length > 2 && !it.endsWith(".") && has(it) } }?.let { return it }
        val sex = if (has("her") || has("she")) 'f' else if (has("him") || has("his") || has("he")) 'm' else return now
        return if (cast[now]?.gender == sex) now else ep.lines.lastOrNull { cast[it.who]?.gender == sex }?.who ?: cast.entries.firstOrNull { it.value.gender == sex }?.key ?: now
    }

    companion object {
        private val person = Regex("(LOVE|VILLAIN|FRIEND) (.+?)\\|(\\w)\\|(.+)")
        private val say = Regex("(@ )?([A-Z]+) \\((\\w+)\\): (.+)")

        fun parse(id: String, text: String): Original {
            val head = HashMap<String, String>(); val cast = LinkedHashMap<Char, Person>(); val eps = LinkedHashMap<Int, Part>(); val calls = HashMap<Char, String>()
            var n = 0; var title = ""; var lines = ArrayList<Line>(); var q = ""; var choices = ArrayList<Pair<String, Int>>(); var who = 'L'
            fun close(end: String?) { if (n > 0) eps[n] = Part(n, title, lines, q, choices, end); n = 0 }
            fun add(w: Char, mood: String, t: String, k: Kind) { lines += Line("${n}_${lines.size}", w, mood, t, k) }
            for (raw in text.lines()) {
                val l = raw.trimEnd()
                val p = person.matchEntire(l)
                if (p != null) { cast[p.groupValues[1][0]] = Person(p.groupValues[2], p.groupValues[3][0], p.groupValues[4]); continue }
                if (l.startsWith("EPISODE ")) {
                    close(null); lines = ArrayList(); choices = ArrayList(); q = ""
                    n = l.substringAfter(' ').substringBefore(':').toInt(); title = l.substringAfter(": "); continue
                }
                if (n == 0) { if (' ' in l) head[l.substringBefore(' ')] = l.substringAfter(' '); continue }
                val s = say.matchEntire(l)
                when {
                    s != null -> { who = cast.entries.first { s.groupValues[2] in it.value.name.uppercase().split(" ") }.key; calls[who] = s.groupValues[2].lowercase().replaceFirstChar { it.uppercase() }; add(who, s.groupValues[3], s.groupValues[4], if (s.groupValues[1].isEmpty()) Kind.SAY else Kind.ASK) }
                    l.startsWith("* ") -> add('N', "calm", l.drop(2), Kind.TELL)
                    l.startsWith("+ ") -> add(who, "warm", l.drop(2), Kind.WARM)
                    l.startsWith("- ") -> add(who, "cold", l.drop(2), Kind.COLD)
                    l.startsWith("= ") -> add(who, "quiet", l.drop(2), Kind.OTHER)
                    l.startsWith("? ") -> q = l.drop(2)
                    l.startsWith("> ") -> choices.add(l.drop(2).substringBeforeLast(" -> ") to l.substringAfterLast(" -> ").trim().toInt())
                    l.startsWith("END: ") -> close(l.drop(5))
                }
            }
            close(null)
            return Original(id, head.getValue("TITLE"), Genre.of(head["GENRE"] ?: ""), head["LOGLINE"] ?: "", head["YOU"] ?: "you", cast, eps, calls, cast.keys.mapNotNull { k -> head["KNOWS_$k"]?.let { k to it } }.toMap())
        }
    }
}

/** Where the viewer is in an original, and what has been said so far. */
data class Journey(val id: String, val path: List<Int> = listOf(1), val said: List<String> = emptyList(), val trust: Int = 0, val done: Boolean = false, val updated: Long = 0) {
    val now get() = path.last()
    fun say(line: String) = copy(said = (said + line).takeLast(60))
}

/** Reads the feeling in an answer without any AI, so that the story reacts even on a phone that cannot run a model. */
object Tone {
    private val warm = words("yes yeah yep sure ok okay please thank thanks sorry love trust believe help safe promise good kind friend care with together true right agree understand forgive hope brave proud beautiful happy glad stay hold hug listen tell honest of course always real here")
    private val cold = words("no nope never not don't dont won't wont can't cant hate liar lie lying leave go away stop shut stupid idiot wrong bad kill hurt monster crazy fake disagree refuse nothing nobody fool ridiculous boring whatever angry disgusting pathetic guilty blame fault enough")
    private fun words(s: String) = s.split(" ").toSet()

    fun of(text: String): Original.Kind {
        val w = Regex("[a-z']+").findAll(text.lowercase().replace('’', '\'')).map { it.value }.toList()
        var s = 0
        w.forEachIndexed { i, x ->
            val flip = w.subList(maxOf(0, i - 2), i).any { it in setOf("not", "don't", "dont", "never", "no", "isn't", "didn't", "can't", "won't") }
            val negator = x in setOf("not", "don't", "dont", "never", "no", "can't", "cant", "won't", "wont")
            when { x in warm -> s += if (flip) -1 else 1; x in cold -> s += if (flip && !negator) 1 else if (negator && w.size > 2 && i < w.size - 1) 0 else -1 }
        }
        return if (s > 0) Original.Kind.WARM else if (s < 0) Original.Kind.COLD else Original.Kind.OTHER
    }

    private val stop = words("the a an to and of him her it them you your his is be with for in on at that this i me my he she they what who do out up let get go going want will would")
    private fun stems(t: String) = Regex("[a-z]+").findAll(t.lowercase()).map { it.value }.filter { it !in stop && it.length > 2 }.map { it.take(5) }.toSet()

    /** The way forward that is closest to what was typed, or null when it matches none of them clearly. */
    fun closest(typed: String, choices: List<String>): Int? {
        val t = stems(typed); val scores = choices.map { c -> stems(c).let { s -> s.count { it in t }.toFloat() / maxOf(1, minOf(4, s.size)) } }
        val best = scores.indices.maxByOrNull { scores[it] } ?: return null
        return best.takeIf { scores[it] >= .25f && scores.count { x -> x == scores[best] } == 1 }
    }
}
