package com.scrat.plottwist.data

/** A character. [look] is the visual description used for casting and for AI video prompts. */
data class Person(val name: String, val gender: Char, val look: String = "", val face: FaceRef? = null) {
    val short: String get() = Names.short(name)
    val they: String get() = if (gender == 'm') "he" else "she"
    val them: String get() = if (gender == 'm') "him" else "her"
    val their: String get() = if (gender == 'm') "his" else "her"
}

/** Points at one of the generated actors: a catalog show and the role they play in it. */
data class FaceRef(val pack: Int, val role: Role)

enum class Role(val file: String) { HERO("hero"), LOVE("love"), VILLAIN("villain") }

enum class Genre(val code: String, val label: String) {
    BIL("BIL", "Billionaire Romance"), REV("REV", "Revenge"), WOLF("WOLF", "Werewolf & Alpha"),
    VAMP("VAMP", "Vampires & Magic"), MOB("MOB", "Mafia"), WED("WED", "Contract Marriage"),
    SEC("SEC", "Second Chance"), HID("HID", "Hidden Identity"), THR("THR", "Thriller"),
    ROY("ROY", "Royals & History"), SCI("SCI", "Sci-Fi & Time"), UND("UND", "Underdogs");

    companion object {
        fun of(code: String) = entries.firstOrNull { it.code == code } ?: BIL
    }
}

data class Show(
    val id: String,
    val pack: Int,
    val genre: Genre,
    val title: String,
    val logline: String,
    val hero: Person,
    val love: Person,
    val villain: Person,
    val placeA: String,
    val placeB: String,
    val secret: String,
    val scheme: String,
    val clue: String,
    val twist: String,
    val custom: Boolean = false,
    val script: String = "",
    val tone: String = "",
    val seasonLength: Int = 10,
) {
    fun person(r: Role) = when (r) { Role.HERO -> hero; Role.LOVE -> love; Role.VILLAIN -> villain }
    fun face(r: Role) = person(r).face ?: FaceRef(pack, r)

    /** The two-shot only exists when both leads come from the same generated cast. */
    val hasTwoShot get() = face(Role.HERO) == FaceRef(pack, Role.HERO) && face(Role.LOVE) == FaceRef(pack, Role.LOVE)
}

/** What the camera is looking at. */
enum class Visual { HERO, LOVE, VILLAIN, TWO, PLACE_A, PLACE_B, CLUE }

enum class Mood { CALM, TENSE, HIT, SOFT, SAD }

data class Shot(
    val visual: Visual,
    val speaker: String?, // null = narrator
    val line: String,
    val mood: Mood = Mood.TENSE,
    val action: String = "", // what happens on screen, used to film the shot live
)

data class Episode(
    val n: Int,
    val title: String,
    val shots: List<Shot>,
    val question: String,
    val choices: List<String>,
    val ending: String? = null,
    val byAi: Boolean = false,
    val next: List<Int?> = emptyList(), // scripted jumps, parallel to choices
)

data class Stats(val trust: Int = 0, val heat: Int = 0, val power: Int = 0, val danger: Int = 0) {
    fun plus(t: Int = 0, h: Int = 0, p: Int = 0, d: Int = 0) =
        Stats((trust + t).coerceIn(-6, 6), (heat + h).coerceIn(-6, 6), (power + p).coerceIn(-6, 6), (danger + d).coerceIn(-6, 6))
}

data class Turn(val episode: Episode, val typed: String? = null)

/** One play-through of a show. */
data class Play(
    val showId: String,
    val seed: Int,
    val turns: List<Turn>,
    val stats: Stats = Stats(),
    val updated: Long = 0,
) {
    val current get() = turns.last().episode
    val finished get() = current.ending != null
}

object Names {
    private val titles = setOf(
        "alpha", "beta", "luna", "doctor", "dr.", "detective", "inspector", "captain", "coach", "marshal", "ranger", "sheriff",
        "judge", "father", "sir", "madame", "mayor", "lord", "lady", "count", "duke", "king", "queen", "prince", "princess", "emperor",
        "sultan", "jarl", "don", "capo", "agent", "officer", "professor", "councilor", "councillor", "councilman", "hunter", "director",
        "housekeeper", "medium", "warlock", "magistrate", "reverend", "sailor", "baron", "baroness", "archangel", "prosecutor", "restorer",
        "apothecary", "hotelier", "taster", "undertaker", "landlord", "auditor", "producer", "executive", "curator", "consigliere", "broker",
        "commissioner", "aunt", "uncle", "cousin", "general", "partner", "clerk", "keeper", "founder", "nurse", "fiancé", "owner", "realtor",
        "administrator", "ambassador", "manager", "client", "restaurateur", "first", "toymaker", "developer", "lieutenant", "chief",
        "chancellor", "streamer", "sergeant", "regent", "principal", "colonel", "caterer", "tycoon", "admiral", "chef", "editor", "warden",
        "trustee", "trainee", "gardener", "journalist", "mogul", "spymaster", "passenger", "driver", "bailiff", "foreman", "locksmith",
        "neighbour", "gamemaster", "host", "controller", "videographer", "skipper", "technician", "mother", "guard", "collector",
        "dispatcher", "tech", "dowager", "viscount", "steward", "minister", "laird", "comte", "marquise", "commodore", "archduke",
        "cardinal", "bishop", "treasurer", "grand", "vizier", "timekeeper", "coder", "engineer", "commander", "dealer", "senator",
        "counsel", "player", "moderator", "astronaut", "architect", "critic", "prisoner", "barista", "diver", "enforcer", "trainer",
        "promoter", "vet", "breeder", "rival", "banker", "busker", "reporter", "photographer", "designer", "bookmaker", "champion", "aide",
        "ex-mayor", "caller", "investor", "stepsister", "chaplain", "high", "witch", "consort", "supervisor", "regional",
        "son-in-law", "groom's", "husband's", "boss", "section", "label", "head", "board", "member", "team", "pageant", "station", "transport",
        "of", "staff", "big", "old", "monsieur", "snake", "night", "de", "spring", "doctor",
    )
    private val keepWithLast = setOf("mr.", "mrs.", "miss", "ms.")

    fun short(full: String): String {
        val w = full.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (w.isEmpty()) return "Someone"
        if (w[0].equals("the", true)) return if (w.size > 2 && w[2].equals("of", true)) "the ${w[1]}" else "the ${w.drop(1).joinToString(" ")}"
        if (w[0].equals("other", true)) return full.trim()
        if (w[0].lowercase() == "listener") return full.trim()
        if (w[0].lowercase() == "housekeeper" && w.size > 2) return w.drop(1).joinToString(" ")
        if (w[0].lowercase() in keepWithLast) return if (w.size > 2) "${w[0]} ${w.last()}" else full.trim()
        if (w[0].equals("guest", true) && w.size > 2) return w.drop(1).joinToString(" ")
        var i = if (w.size > 2 && w[0].equals("dean", true)) 1 else 0
        while (i < w.size - 1 && w[i].lowercase() in titles) i++
        return w[i]
    }
}
