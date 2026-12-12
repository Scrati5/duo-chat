package com.scrat.lovequests.data

enum class Category(val label: String, val emoji: String, val color: Long, val blurb: String) {
    WORDS("Words of Affirmation", "💬", 0xFFE8506E, "Say the things you think about her out loud."),
    TIME("Quality Time", "⏳", 0xFF8E6CEF, "Undivided attention, no phone, just you two."),
    TOUCH("Physical Touch", "🤲", 0xFFFF8A65, "Hugs, hands, closeness that doesn't need a reason."),
    SERVICE("Acts of Service", "🛠️", 0xFF26A69A, "Lighten her load without being asked."),
    GIFTS("Gifts & Surprises", "🎁", 0xFFEC407A, "Little things that say \"I thought of you\"."),
    LISTEN("Listening", "👂", 0xFF5C6BC0, "Hear her, remember it, follow up."),
    TONE("Patience & Tone", "🕊️", 0xFF42A5F5, "How you say it matters as much as what you say."),
    REASSURE("Reassurance & Trust", "🔒", 0xFF7E57C2, "Consistency and clarity so she never has to guess."),
    DETAILS("Little Details", "🔎", 0xFFFFA726, "Know her coffee order, her sizes, her stories."),
    ROMANCE("Dates & Romance", "🌹", 0xFFD81B60, "Plan it, dress up, keep the spark alive."),
    SUPPORT("Her Goals", "🚀", 0xFF29B6F6, "Be her biggest fan."),
    REPAIR("Conflict & Repair", "🩹", 0xFF8D6E63, "Fight fair and make up well."),
    SELF("Your Best Self", "💪", 0xFF66BB6A, "A better you is a better partner."),
    FUN("Play & Laughter", "😂", 0xFFFFCA28, "Keep it light, silly and fun."),
    PUBLIC("Proud of Her", "📣", 0xFFAB47BC, "Show the world she's yours."),
    CYCLE("Cycle Care", "🌙", 0xFFC2185B, "Show up for her in every phase of her cycle.");

    companion object {
        fun of(code: String): Category? = entries.firstOrNull { it.name == code.trim().uppercase() }
    }
}

data class Quest(
    val id: String,
    val category: Category,
    val effort: Int,
    val phases: Set<Phase>,
    val title: String,
    val tip: String,
    val custom: Boolean = false,
)

object QuestLibrary {
    fun idFor(title: String): String {
        // FNV-1a 32 bit, stable across runs and platforms.
        var h = 0x811c9dc5.toInt()
        for (c in title.trim().lowercase()) { h = h xor c.code; h *= 0x01000193 }
        return "q" + Integer.toHexString(h)
    }

    fun parse(text: String): List<Quest> {
        val out = ArrayList<Quest>()
        val seen = HashSet<String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val p = line.split("|")
            if (p.size < 5) continue
            val cat = Category.of(p[0]) ?: continue
            val phases = if (p[2].trim() == "-") emptySet() else p[2].split(",").mapNotNull { Phase.ofCode(it) }.toSet()
            val id = idFor(p[3])
            if (!seen.add(id)) continue
            out += Quest(id, cat, p[1].trim().toIntOrNull()?.coerceIn(1, 3) ?: 1, phases, p[3].trim(), p[4].trim())
        }
        return out
    }
}
