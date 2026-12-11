package com.scrat.keyboard

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Word list + suggestion / autocorrect engine. Pure Kotlin so it runs in unit tests.
 * Words are matched on a "key": lowercase with apostrophes removed, so "dont" finds "don't".
 */
class Dictionary {
    class Entry(val word: String, val key: String, val score: Float, val user: Boolean) {
        val mask = maskOf(key)
    }

    class Result(
        /** Up to 3 words for the strip, best first. */
        val candidates: List<String>,
        /** Word that space/punctuation would replace the typed word with, or null. */
        val autoCorrect: String?,
        /** True when the typed word is itself a known word. */
        val typedValid: Boolean,
    )

    private val byKey = HashMap<String, MutableList<Entry>>()
    private var sortedKeys: Array<String> = emptyArray()
    private val byLen = Array(40) { ArrayList<Entry>() }
    @Volatile var ready = false; private set

    fun load(lines: Sequence<String>, learned: Collection<String> = emptyList()) {
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            add(line.substring(0, tab), line.substring(tab + 1).toFloatOrNull() ?: 1f, false)
        }
        for (w in learned) add(w, 5.5f, true)
        rebuildIndex()
        ready = true
    }

    fun learn(word: String) {
        val k = keyOf(word)
        if (k.isEmpty() || byKey[k]?.any { it.word.equals(word, true) } == true) return
        add(word, 5.5f, true)
        rebuildIndex()
    }

    private fun add(word: String, score: Float, user: Boolean) {
        val k = keyOf(word)
        if (k.isEmpty() || k.length >= byLen.size) return
        val e = Entry(word, k, score, user)
        byKey.getOrPut(k) { ArrayList(1) }.add(e)
        byLen[k.length].add(e)
    }

    private fun rebuildIndex() {
        sortedKeys = byKey.keys.toTypedArray().also { it.sort() }
    }

    fun isValid(word: String): Boolean {
        val n = normalize(word)
        return byKey[keyOf(n)]?.any { it.word.equals(n, ignoreCase = true) } == true
    }

    fun suggest(typedRaw: String, allowCorrection: Boolean = true): Result {
        val typed = normalize(typedRaw)
        val key = keyOf(typed)
        if (!ready || key.isEmpty() || key.length >= byLen.size) return Result(emptyList(), null, false)
        val scores = LinkedHashMap<String, Float>()
        fun offer(w: String, s: Float) { if ((scores[w] ?: Float.NEGATIVE_INFINITY) < s) scores[w] = s }

        // 1. Same key (exact word, or apostrophe/case variants like dont -> don't, i -> I).
        val same = byKey[key].orEmpty()
        val exact = same.firstOrNull { it.word == typed }
            ?: same.firstOrNull { it.word.equals(typed, true) && !hasUpperAfterFirst(it.word) && it.word[0].isLowerCase() }
        var auto: String? = null
        val fix = same.filter { it.word != typed }.maxByOrNull { it.score }
        if (exact == null && fix != null) {
            // Apostrophe or capitalisation fix, e.g. "dont" -> "don't", "im" -> "I'm", "i" -> "I".
            auto = fix.word
        }
        for (e in same) offer(e.word, e.score + 4f)

        // 2. Completions (words that start with what was typed).
        val start = lowerBound(key)
        var i = start
        var scanned = 0
        while (i < sortedKeys.size && sortedKeys[i].startsWith(key) && scanned < 6000) {
            val k = sortedKeys[i]
            if (k != key) for (e in byKey[k]!!) offer(e.word, e.score - 0.6f - 0.08f * (k.length - key.length))
            i++; scanned++
        }

        // 3. Typo corrections.
        var bestFix: Entry? = null
        var bestFixScore = Float.NEGATIVE_INFINITY
        var bestFixCost = 0f
        val keyMask = maskOf(key)
        val k0 = key[0]
        val k1 = if (key.length > 1) key[1] else ' '
        if (key.length >= 2) {
            val maxCost = when { key.length <= 2 -> 0.7f; key.length <= 4 -> 1.0f; key.length <= 7 -> 2.0f; else -> 2.5f }
            for (len in max(1, key.length - 2)..min(byLen.size - 1, key.length + 2)) {
                for (e in byLen[len]) {
                    if (e.key == key) continue
                    // Typos rarely hit the first letter: require it to match, be a neighbour, or be swapped.
                    val f = e.key[0]
                    if (f != k0 && !near(f, k0) && !(e.key.length > 1 && e.key[1] == k0 && f == k1)) continue
                    // Each edit changes at most 2 letters of the letter-set mask, and costs at least 0.5.
                    val diff = Integer.bitCount(e.mask xor keyMask)
                    if ((diff + 1) / 2 * 0.5f > maxCost) continue
                    val c = distance(key, e.key, maxCost)
                    if (c > maxCost) continue
                    val s = e.score - 2.2f * c
                    offer(e.word, s)
                    if (s > bestFixScore) { bestFixScore = s; bestFix = e; bestFixCost = c }
                }
            }
        }
        if (allowCorrection && auto == null && bestFix != null) {
            if (exact == null && key.length >= 3 && bestFixScore > 0.5f) auto = bestFix.word
            // Rare "words" that are mostly typos in the corpus (helo, teh...) still get fixed.
            else if (exact != null && key.length >= 4 && !exact.user && exact.score < 3.3f && bestFixCost <= 1.0f &&
                bestFix.score - exact.score >= 2.3f) auto = bestFix.word
        }
        val typedValid = exact != null && auto == null
        val ranked = scores.entries.sortedByDescending { it.value }.map { matchCase(typedRaw, it.key) }.distinct()
        val autoCased = auto?.let { matchCase(typedRaw, it) }
        return Result(ranked.take(3), if (allowCorrection) autoCased else null, typedValid)
    }

    private fun lowerBound(k: String): Int {
        var lo = 0; var hi = sortedKeys.size
        while (lo < hi) { val m = (lo + hi) ushr 1; if (sortedKeys[m] < k) lo = m + 1 else hi = m }
        return lo
    }

    companion object {
        fun maskOf(k: String): Int {
            var m = 0
            for (ch in k) if (ch in 'a'..'z') m = m or (1 shl (ch - 'a'))
            return m
        }

        fun normalize(w: String) = w.replace('’', '\'').replace('‘', '\'')
        fun keyOf(w: String): String {
            val sb = StringBuilder(w.length)
            for (ch in w) if (ch != '\'' && ch != '’' && ch != '‘') sb.append(ch.lowercaseChar())
            return sb.toString()
        }

        private fun hasUpperAfterFirst(w: String) = w.drop(1).any { it.isUpperCase() }

        /** Applies the user's capitalisation (Hello / HELLO) to a dictionary word. */
        fun matchCase(typed: String, word: String): String {
            val letters = typed.filter { it.isLetter() }
            return when {
                letters.length > 1 && letters.all { it.isUpperCase() } -> word.uppercase()
                typed.isNotEmpty() && typed[0].isUpperCase() -> word.replaceFirstChar { it.uppercaseChar() }
                else -> word
            }
        }

        private val buf = ThreadLocal.withInitial { Array(42) { FloatArray(42) } }
        private val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val POS = HashMap<Char, Pair<Float, Float>>().apply {
            ROWS.forEachIndexed { r, s -> s.forEachIndexed { c, ch -> put(ch, (c + r * 0.5f) to r.toFloat()) } }
        }

        fun near(a: Char, b: Char): Boolean {
            val p = POS[a] ?: return false
            val q = POS[b] ?: return false
            return abs(p.first - q.first) <= 1.01f && abs(p.second - q.second) <= 1.01f
        }

        /** Weighted Damerau (OSA) distance tuned for touch typing. Returns > max early when hopeless. */
        fun distance(a: String, b: String, max: Float): Float {
            val n = a.length; val m = b.length
            if (abs(n - m) > max) return max + 1f
            if (n >= 42 || m >= 42) return max + 1f
            val d = buf.get()!!
            for (i in 0..n) d[i][0] = i.toFloat()
            for (j in 0..m) d[0][j] = j.toFloat()
            for (i in 1..n) {
                var rowMin = Float.MAX_VALUE
                for (j in 1..m) {
                    val ca = a[i - 1]; val cb = b[j - 1]
                    val sub = if (ca == cb) 0f else if (near(ca, cb)) 0.6f else 1f
                    // Doubled / missed doubled letters are cheap ("helo" -> "hello").
                    val del = if (i >= 2 && a[i - 2] == ca) 0.5f else 1f
                    val ins = if (j >= 2 && b[j - 2] == cb) 0.5f else 1f
                    var v = min(min(d[i - 1][j] + del, d[i][j - 1] + ins), d[i - 1][j - 1] + sub)
                    if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb && ca != cb) v = min(v, d[i - 2][j - 2] + 0.6f)
                    // First letter wrong is less likely than the rest.
                    if (i == 1 && j == 1 && ca != cb) v += 0.3f
                    d[i][j] = v
                    if (v < rowMin) rowMin = v
                }
                if (rowMin > max) return max + 1f
            }
            return d[n][m]
        }
    }
}
