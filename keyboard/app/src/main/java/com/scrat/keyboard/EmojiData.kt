package com.scrat.keyboard

import android.content.Context
import android.graphics.Paint

class EmojiItem(val emoji: String, val tones: Boolean, val name: String, val words: List<String>)
class EmojiCategory(val id: String, val title: String, val icon: String, val items: List<EmojiItem>)

/** Loads assets/emoji.tsv once, dropping emoji this phone's font can't draw. */
object EmojiData {
    @Volatile var categories: List<EmojiCategory> = emptyList(); private set
    private val byEmoji = HashMap<String, EmojiItem>()

    private val META = linkedMapOf(
        "smileys" to ("Smileys & people" to "😀"), "animals" to ("Animals & nature" to "🐻"),
        "food" to ("Food & drink" to "🍔"), "activities" to ("Activities" to "⚽"),
        "travel" to ("Travel & places" to "🚗"), "objects" to ("Objects" to "💡"),
        "symbols" to ("Symbols" to "❤"), "flags" to ("Flags" to "🏁"),
    )

    val TONES = listOf("", "🏻", "🏼", "🏽", "🏾", "🏿")

    @Synchronized
    fun load(ctx: Context) {
        if (categories.isNotEmpty()) return
        val paint = Paint()
        val grouped = LinkedHashMap<String, MutableList<EmojiItem>>()
        ctx.assets.open("emoji.tsv").bufferedReader().useLines { lines ->
            for (line in lines) {
                val p = line.split('\t')
                if (p.size < 4) continue
                if (!paint.hasGlyph(p[1])) continue
                val phrases = p[3].split(';')
                val words = phrases.flatMap { it.split(' ') }.filter { it.isNotEmpty() }.distinct()
                val item = EmojiItem(p[1], p[2] == "1", phrases.first(), words)
                grouped.getOrPut(p[0]) { ArrayList() }.add(item)
                byEmoji[p[1]] = item
            }
        }
        categories = META.mapNotNull { (id, m) -> grouped[id]?.let { EmojiCategory(id, m.first, m.second, it) } }
    }

    fun item(e: String) = byEmoji[e]

    fun search(q: String, limit: Int = 80): List<String> {
        val tokens = q.lowercase().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<Int, String>>()
        var order = 0
        for (c in categories) for (it in c.items) {
            order++
            if (!tokens.all { t -> it.words.any { w -> w.startsWith(t) } }) continue
            val bonus = when {
                it.name == q.lowercase().trim() -> 0
                it.name.startsWith(tokens[0]) -> 1
                it.name.split(' ').any { w -> w.startsWith(tokens[0]) } -> 2
                else -> 3
            }
            scored += (bonus * 10000 + order) to it.emoji
        }
        return scored.sortedBy { it.first }.take(limit).map { it.second }
    }

    /** Puts a skin-tone modifier after the first person in [base]. */
    fun withTone(base: String, tone: String): String {
        if (tone.isEmpty()) return base
        val first = base.codePointAt(0)
        val firstLen = Character.charCount(first)
        var rest = base.substring(firstLen)
        if (rest.startsWith("️")) rest = rest.substring(1)
        return String(Character.toChars(first)) + tone + rest
    }
}
