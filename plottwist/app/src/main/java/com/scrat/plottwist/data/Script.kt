package com.scrat.plottwist.data

/**
 * The format people write their own episodes in:
 *
 *   EPISODE 1: The Letter
 *   * Rain hits the window of the old hotel.      (narrator)
 *   MAYA (angry): You lied to me.                  (a character speaks)
 *   ? What does Maya do?
 *   > Slap him -> 2
 *   > Walk away -> 3
 *   END: Love Ending                               (optional, makes it a finale)
 */
object Script {
    private val header = Regex("^EPISODE\\s+(\\d+)\\s*[:.-]?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val dialogue = Regex("^([^:(>*?]{1,40}?)\\s*(?:\\(([^)]*)\\))?\\s*:\\s*(.+)$")
    private val jump = Regex("^(.*?)\\s*(?:->|→)\\s*(?:episode\\s*)?(\\d+)\\s*$", RegexOption.IGNORE_CASE)

    class Issue(val line: Int, val message: String)

    fun parse(text: String, show: Show): List<Episode> = read(text, show).first
    fun issues(text: String, show: Show): List<Issue> = read(text, show).second

    private fun read(text: String, show: Show): Pair<List<Episode>, List<Issue>> {
        if (text.isBlank()) return emptyList<Episode>() to emptyList()
        val eps = ArrayList<Episode>(); val issues = ArrayList<Issue>()
        var n = 0; var title = ""; var q = ""; var end: String? = null
        var shots = ArrayList<Shot>(); var choices = ArrayList<String>(); var next = ArrayList<Int?>()
        var place = 0
        fun flush() {
            if (n > 0 && shots.isNotEmpty()) eps += Episode(n, title.ifBlank { "Episode $n" }, shots, q.ifBlank { "What happens next?" }, choices, end, next = next)
            shots = ArrayList(); choices = ArrayList(); next = ArrayList(); q = ""; end = null
        }
        text.lines().forEachIndexed { idx, rawLine ->
            val l = rawLine.trim()
            if (l.isEmpty()) return@forEachIndexed
            val h = header.find(l)
            when {
                h != null -> { flush(); n = h.groupValues[1].toInt(); title = h.groupValues[2].trim(); if (eps.any { it.n == n }) issues += Issue(idx + 1, "Episode $n is written twice") }
                l.startsWith(">") -> {
                    val c = l.drop(1).trim(); val j = jump.find(c)
                    choices += j?.groupValues?.get(1) ?: c
                    next += j?.groupValues?.get(2)?.toInt()
                }
                l.startsWith("?") -> q = l.drop(1).trim()
                l.startsWith("END", false) && (l.length == 3 || l[3] in ": ") -> end = l.drop(3).trim(' ', ':').ifBlank { "The End" }
                else -> {
                    if (n == 0) n = 1
                    val d = if (l.startsWith("*")) null else dialogue.find(l)
                    if (d != null) {
                        val name = d.groupValues[1].trim(); val role = roleOf(name, show)
                        if (role == null) issues += Issue(idx + 1, "$name is not in the cast, so the scene shows a location")
                        shots += Shot(
                            when (role) { Role.HERO -> Visual.HERO; Role.LOVE -> Visual.LOVE; Role.VILLAIN -> Visual.VILLAIN; null -> Visual.PLACE_A },
                            role?.let { show.person(it).name } ?: name, d.groupValues[3], mood(d.groupValues[2]), d.groupValues[2],
                        )
                    } else {
                        val t = l.trimStart('*').trim()
                        val low = t.lowercase()
                        val seen = Role.entries.filter { low.contains(show.person(it).short.lowercase()) }
                        val v = when {
                            Role.HERO in seen && Role.LOVE in seen -> Visual.TWO
                            seen.size == 1 -> when (seen[0]) { Role.HERO -> Visual.HERO; Role.LOVE -> Visual.LOVE; Role.VILLAIN -> Visual.VILLAIN }
                            else -> if (place++ % 2 == 0) Visual.PLACE_A else Visual.PLACE_B
                        }
                        shots += Shot(v, null, t, if (t.endsWith("!")) Mood.HIT else Mood.TENSE, t)
                    }
                }
            }
        }
        flush()
        val known = eps.map { it.n }.toSet()
        eps.forEach { e -> e.next.filterNotNull().filter { it !in known }.forEach { issues += Issue(0, "Episode ${e.n} jumps to episode $it, which is not written yet") } }
        return eps.sortedBy { it.n } to issues
    }

    private fun roleOf(name: String, s: Show): Role? {
        val n = name.lowercase()
        return Role.entries.firstOrNull { val p = s.person(it); p.name.lowercase() == n || p.short.lowercase() == n || p.name.lowercase().split(" ").contains(n) }
    }

    private fun mood(s: String): Mood {
        val l = s.lowercase()
        return when {
            listOf("angr", "shout", "furious", "scream", "yell", "shock").any { it in l } -> Mood.HIT
            listOf("soft", "whisper", "gentl", "lov", "smil", "warm").any { it in l } -> Mood.SOFT
            listOf("sad", "cry", "tear", "broken").any { it in l } -> Mood.SAD
            listOf("calm", "cold", "quiet").any { it in l } -> Mood.CALM
            else -> Mood.TENSE
        }
    }
}
