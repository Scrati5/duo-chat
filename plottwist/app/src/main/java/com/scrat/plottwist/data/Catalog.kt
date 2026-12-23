package com.scrat.plottwist.data

/** Reads assets/shows.txt: one show per line, pipe separated. */
object Catalog {
    fun parse(text: String): List<Show> = text.lineSequence().filter { it.isNotBlank() }.map(::line).toList()

    private fun line(s: String): Show {
        val f = s.split("|")
        require(f.size == 17) { "bad show line (${f.size} fields): $s" }
        val pack = f[0].toInt()
        fun person(raw: String, look: String) = Person(raw.dropLast(2), raw.last(), look)
        return Show(
            id = "s$pack", pack = pack, genre = Genre.of(f[1]), title = f[2], logline = f[3],
            hero = person(f[4], f[5]), love = person(f[6], f[7]), villain = person(f[8], f[9]),
            placeA = f[10], placeB = f[11], secret = f[12], scheme = f[13], clue = f[14], twist = f[15], tone = f[16],
        )
    }
}
