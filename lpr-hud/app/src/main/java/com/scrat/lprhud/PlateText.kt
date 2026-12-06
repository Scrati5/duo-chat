package com.scrat.lprhud

object PlateText {
    private val BAD_WORDS = setOf("HYBRID", "SPORT", "LIMITED", "AWD", "4WD", "V6", "V8", "TURBO", "WWWCOM")

    /** Plate-ish: 4-8 alphanumerics, at least one digit, not a badge word. */
    fun normalize(raw: String): String? {
        val s = raw.uppercase().replace(Regex("[^A-Z0-9]"), "")
        if (s.length < 4 || s.length > 8) return null
        if (s.none { it.isDigit() }) return null
        if (s.all { it.isDigit() } && s.length < 5) return null
        if (s in BAD_WORDS) return null
        // years like 2021 alone are dealer badges / model years, not plates
        if (s.length == 4 && s.all { it.isDigit() }) return null
        return s
    }
}
