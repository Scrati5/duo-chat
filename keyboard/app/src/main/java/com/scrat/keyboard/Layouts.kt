package com.scrat.keyboard

enum class KeyType { CHAR, SHIFT, DELETE, ENTER, SPACE, TO_SYMBOLS, TO_SYMBOLS2, TO_ALPHA, EMOJI }

class Key(
    val label: String,
    val type: KeyType = KeyType.CHAR,
    val width: Float = 1f,
    /** Long-press alternatives. */
    val alts: List<String> = emptyList(),
    /** Small corner label; also the first long-press choice. */
    val hint: String? = null,
    /** Text committed; defaults to the label. */
    val text: String = label,
) {
    val isMod get() = type != KeyType.CHAR && type != KeyType.SPACE
    val isLetter get() = type == KeyType.CHAR && label.length == 1 && label[0].isLetter()
    val popupChoices: List<String> get() = (listOfNotNull(hint) + alts).distinct()
}

class Row(val keys: List<Key>, val padLeft: Float = 0f, val padRight: Float = 0f) {
    val units get() = padLeft + padRight + keys.sumOf { it.width.toDouble() }.toFloat()
}

class Layout(val name: String, val rows: List<Row>, val shiftable: Boolean)

enum class FieldKind { TEXT, EMAIL, URL, PASSWORD, NUMBER, PHONE }

object Layouts {
    private val ACCENTS = mapOf(
        "a" to "à á â ä æ ã å ā", "c" to "ç ć č", "e" to "è é ê ë ē ę ė", "i" to "ì í î ï ī į",
        "n" to "ñ ń", "o" to "ò ó ô ö õ ø œ ō", "s" to "ß ś š", "u" to "ù ú û ü ū", "y" to "ÿ ý",
        "z" to "ž ź ż", "l" to "ł", "g" to "ğ", "d" to "ð",
    ).mapValues { it.value.split(' ') }

    private val SYMBOL_HINTS = mapOf(
        "a" to "@", "s" to "#", "d" to "$", "f" to "%", "g" to "&", "h" to "-", "j" to "+", "k" to "(",
        "l" to ")", "z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";", "n" to "!", "m" to "?",
    )

    private val SYM_ALTS = mapOf(
        "1" to "¹ ½ ⅓ ¼ ⅛", "2" to "² ⅔", "3" to "³ ¾ ⅜", "4" to "⁴", "5" to "⅝", "7" to "⅞", "0" to "ⁿ ∅ °",
        "$" to "¢ £ € ¥ ₹ ₩", "-" to "– — _ ·", "'" to "‘ ’ ‚ ‹ ›", "\"" to "“ ” „ « »", "?" to "¿",
        "!" to "¡", "%" to "‰ ℅", "*" to "† ‡ ★", "(" to "[ { <", ")" to "] } >", "+" to "±",
        "=" to "≠ ≈ ∞", "&" to "§", "/" to "\\ |", "#" to "№", "." to "…",
    ).mapValues { it.value.split(' ') }

    private val PERIOD_ALTS = listOf("?", "!", ",", "'", "\"", ":", ";", "-", "/", "@", "…")

    fun alpha(kind: FieldKind, numberRow: Boolean, symbolHints: Boolean): Layout {
        val showNums = numberRow || kind == FieldKind.PASSWORD
        fun letter(c: String, hint: String?): Key = Key(c, hint = hint, alts = ACCENTS[c].orEmpty())
        val rows = mutableListOf<Row>()
        if (showNums) rows += Row("1234567890".map { Key(it.toString(), alts = SYM_ALTS[it.toString()].orEmpty()) })
        rows += Row("qwertyuiop".mapIndexed { i, c ->
            letter(c.toString(), if (showNums) null else ((i + 1) % 10).toString())
        })
        rows += Row("asdfghjkl".map { letter(it.toString(), if (symbolHints) SYMBOL_HINTS[it.toString()] else null) },
            padLeft = 0.5f, padRight = 0.5f)
        rows += Row(
            listOf(Key("shift", KeyType.SHIFT, 1.5f)) +
                "zxcvbnm".map { letter(it.toString(), if (symbolHints) SYMBOL_HINTS[it.toString()] else null) } +
                Key("del", KeyType.DELETE, 1.5f)
        )
        rows += bottomRow(kind, "?123", KeyType.TO_SYMBOLS)
        return Layout("alpha", rows, shiftable = true)
    }

    private fun bottomRow(kind: FieldKind, modeLabel: String, modeType: KeyType): Row {
        val second = when (kind) {
            FieldKind.EMAIL -> Key("@", alts = listOf(".", "_", "-", "+"))
            FieldKind.URL -> Key("/", alts = listOf(":", "_", "-", "?", "=", "&", "#"))
            else -> Key(",", alts = listOf(";", ":", "'", "\"", "!", "?"))
        }
        val period = if (kind == FieldKind.URL || kind == FieldKind.EMAIL)
            Key(".", alts = listOf(".com", ".ca", ".net", ".org", ".io", "-", "_"))
        else Key(".", alts = PERIOD_ALTS)
        return Row(
            listOf(
                Key(modeLabel, modeType, 1.5f), second, Key("emoji", KeyType.EMOJI),
                Key("space", KeyType.SPACE, 4f, text = " "), period, Key("enter", KeyType.ENTER, 1.5f),
            )
        )
    }

    private fun syms(s: String) = s.split(' ').map { Key(it, alts = SYM_ALTS[it].orEmpty()) }

    fun symbols(kind: FieldKind): Layout = Layout(
        "sym",
        listOf(
            Row(syms("1 2 3 4 5 6 7 8 9 0")),
            Row(syms("@ # $ _ & - + ( ) /")),
            Row(listOf(Key("=\\<", KeyType.TO_SYMBOLS2, 1.5f)) + syms("* \" ' : ; ! ?") +
                Key("del", KeyType.DELETE, 1.5f)),
            bottomRow(kind, "ABC", KeyType.TO_ALPHA),
        ),
        shiftable = false,
    )

    fun symbols2(kind: FieldKind): Layout = Layout(
        "sym2",
        listOf(
            Row(syms("~ ` | • √ π ÷ × ¶ ∆")),
            Row(syms("£ € ¥ ^ ° = { } \\ %")),
            Row(listOf(Key("?123", KeyType.TO_SYMBOLS, 1.5f)) +
                listOf(Key("©", alts = listOf("®", "™")), Key("®"), Key("™"), Key("✓", alts = listOf("✔", "✗", "✘")),
                    Key("["), Key("]"), Key("<", alts = listOf("≤", "«", "‹"))) +
                Key("del", KeyType.DELETE, 1.5f)),
            bottomRow(kind, "ABC", KeyType.TO_ALPHA),
        ),
        shiftable = false,
    )

    fun numpad(kind: FieldKind): Layout {
        val w = 2.5f
        val phone = kind == FieldKind.PHONE
        return Layout(
            "num",
            listOf(
                Row(listOf(Key("1", width = w), Key("2", width = w), Key("3", width = w),
                    if (phone) Key("+", width = w, alts = listOf("(", ")", "/")) else Key("-", width = w, alts = listOf("+", "/", "%")))),
                Row(listOf(Key("4", width = w), Key("5", width = w), Key("6", width = w),
                    if (phone) Key("space", KeyType.SPACE, w, text = " ") else Key(",", width = w))),
                Row(listOf(Key("7", width = w), Key("8", width = w), Key("9", width = w), Key("del", KeyType.DELETE, w))),
                Row(listOf(
                    if (phone) Key("*", width = w, alts = listOf("#", ",", ";")) else Key("?123", KeyType.TO_SYMBOLS, w),
                    Key("0", width = w, alts = if (phone) listOf("+") else emptyList()),
                    if (phone) Key("#", width = w) else Key(".", width = w),
                    Key("enter", KeyType.ENTER, w),
                )),
            ),
            shiftable = false,
        )
    }
}
