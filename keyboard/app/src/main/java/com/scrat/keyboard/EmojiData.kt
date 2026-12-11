package com.scrat.keyboard

import android.content.Context
import android.graphics.Paint

class EmojiItem(val emoji: String, val tones: Boolean, val name: String, val words: List<String>)
class EmojiCategory(val id: String, val title: String, val icon: String, val path: String?, val items: List<EmojiItem>)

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

    /** Line-art tab icons where the emoji silhouette would just be a blob. */
    private val PATHS = mapOf(
        "smileys" to Icons.EMOJI,
        "animals" to "M4.5,9.5m-2.5,0a2.5,2.5 0,1 1,5 0a2.5,2.5 0,1 1,-5 0M9,5.5m-2.5,0a2.5,2.5 0,1 1,5 0a2.5,2.5 0,1 1,-5 0M15,5.5m-2.5,0a2.5,2.5 0,1 1,5 0a2.5,2.5 0,1 1,-5 0M19.5,9.5m-2.5,0a2.5,2.5 0,1 1,5 0a2.5,2.5 0,1 1,-5 0M17.34,14.86c-0.87,-1.02 -1.6,-1.89 -2.48,-2.91 -0.46,-0.54 -1.05,-1.08 -1.75,-1.32 -0.11,-0.04 -0.22,-0.07 -0.33,-0.09 -0.25,-0.04 -0.52,-0.04 -0.78,-0.04s-0.53,0 -0.79,0.05c-0.11,0.02 -0.22,0.05 -0.33,0.09 -0.7,0.24 -1.28,0.78 -1.75,1.32 -0.87,1.02 -1.6,1.89 -2.48,2.91 -1.31,1.31 -2.92,2.76 -2.62,4.79 0.29,1.02 1.02,2.03 2.33,2.32 0.73,0.15 3.06,-0.44 5.54,-0.44h0.18c2.48,0 4.81,0.58 5.54,0.44 1.31,-0.29 2.04,-1.31 2.33,-2.32 0.31,-2.04 -1.3,-3.49 -2.61,-4.8z",
        "food" to "M11,9H9V2H7v7H5V2H3v7c0,2.12 1.66,3.84 3.75,3.97V22h2.5v-9.03C11.34,12.84 13,11.12 13,9V2h-2v7zM16,6v8h2.5v8H21V2c-2.76,0 -5,2.24 -5,4z",
        "activities" to "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z",
        "travel" to "M18.92,6.01C18.72,5.42 18.16,5 17.5,5h-11c-0.66,0 -1.21,0.42 -1.42,1.01L3,12v8c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-1h12v1c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-8l-2.08,-5.99zM6.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,13 6.5,13s1.5,0.67 1.5,1.5S7.33,16 6.5,16zM17.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5zM5,11l1.5,-4.5h11L19,11H5z",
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
        categories = META.mapNotNull { (id, m) -> grouped[id]?.let { EmojiCategory(id, m.first, m.second, PATHS[id], it) } }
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
