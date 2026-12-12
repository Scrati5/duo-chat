package com.scrat.fitroom.render

enum class Fringe { NONE, SIDE, STRAIGHT, CURTAIN, SPIKY, SWEPT_UP }
enum class Texture { STRAIGHT, WAVY, CURLY, COILY, LOCS }
enum class Extra { NONE, PONYTAIL, BUN_TOP, BUN_LOW, TWO_BRAIDS, SPACE_BUNS, MOHAWK, UNDERCUT }

/**
 * A hair style as a few drawing parameters (all cm). [length] is how far below the chin the back hair falls
 * (negative = above the chin, null = no back hair). [volume] lifts the top, [sides] thickens the sides.
 */
data class HairStyle(
    val id: String,
    val label: String,
    val length: Float?,
    val volume: Float,
    val sides: Float,
    val fringe: Fringe,
    val texture: Texture = Texture.STRAIGHT,
    val extra: Extra = Extra.NONE,
    val faceFrame: Boolean = false,
    val close: Boolean = false, // buzz-cut style: thin and semi-transparent
)

object Styles {
    val hair = listOf(
        HairStyle("bald", "Bald", null, 0f, 0f, Fringe.NONE),
        HairStyle("buzz", "Buzz cut", null, 0.3f, 0.2f, Fringe.NONE, close = true),
        HairStyle("crew", "Crew cut", null, 1.4f, 0.6f, Fringe.NONE),
        HairStyle("side_part", "Side part", null, 2.2f, 0.9f, Fringe.SIDE),
        HairStyle("quiff", "Quiff", null, 4.2f, 0.4f, Fringe.SWEPT_UP, extra = Extra.UNDERCUT),
        HairStyle("spiky", "Spiky", null, 3f, 0.8f, Fringe.SPIKY),
        HairStyle("curly_top", "Curly top", null, 3.2f, 0.6f, Fringe.NONE, Texture.CURLY, Extra.UNDERCUT),
        HairStyle("mohawk", "Mohawk", null, 5f, 0f, Fringe.NONE, extra = Extra.MOHAWK),
        HairStyle("curtains", "Curtains", -3f, 2.2f, 1.2f, Fringe.CURTAIN),
        HairStyle("man_bun", "Man bun", null, 1.8f, 0.8f, Fringe.NONE, extra = Extra.BUN_TOP),
        HairStyle("afro", "Afro", -1f, 7f, 6f, Fringe.NONE, Texture.COILY),
        HairStyle("pixie", "Pixie", -6f, 2f, 1f, Fringe.SIDE),
        HairStyle("bob", "Bob", 0f, 2f, 2f, Fringe.NONE, faceFrame = true),
        HairStyle("bob_bangs", "Bob with bangs", 0f, 2f, 2f, Fringe.STRAIGHT, faceFrame = true),
        HairStyle("lob", "Shoulder length", 9f, 2f, 2.2f, Fringe.SIDE, faceFrame = true),
        HairStyle("long_straight", "Long straight", 30f, 1.8f, 2f, Fringe.CURTAIN, faceFrame = true),
        HairStyle("long_bangs", "Long with bangs", 30f, 1.8f, 2f, Fringe.STRAIGHT, faceFrame = true),
        HairStyle("long_wavy", "Long wavy", 28f, 2.4f, 3f, Fringe.SIDE, Texture.WAVY, faceFrame = true),
        HairStyle("curly_long", "Long curly", 22f, 4.5f, 5f, Fringe.NONE, Texture.CURLY, faceFrame = true),
        HairStyle("locs", "Locs", 26f, 2.5f, 3.5f, Fringe.NONE, Texture.LOCS, faceFrame = true),
        HairStyle("ponytail", "Ponytail", null, 1.8f, 0.7f, Fringe.NONE, extra = Extra.PONYTAIL),
        HairStyle("high_bun", "High bun", null, 1.6f, 0.7f, Fringe.NONE, extra = Extra.BUN_TOP),
        HairStyle("low_bun", "Low bun", null, 1.6f, 0.8f, Fringe.CURTAIN, extra = Extra.BUN_LOW),
        HairStyle("braids", "Two braids", null, 1.5f, 0.7f, Fringe.CURTAIN, extra = Extra.TWO_BRAIDS),
        HairStyle("space_buns", "Space buns", null, 1.6f, 0.7f, Fringe.NONE, extra = Extra.SPACE_BUNS),
    )

    fun hair(id: String) = hair.firstOrNull { it.id == id } ?: hair[3]

    val hairColors = listOf(
        0xFF0E0B0A, 0xFF2B1D16, 0xFF3D2817, 0xFF4A2F22, 0xFF6B4226, 0xFF8A5A33, 0xFFA7754A, 0xFFC9A06A,
        0xFFE3C68E, 0xFFF1DFB3, 0xFF9B3B1F, 0xFFC2562B, 0xFF8E8E8E, 0xFFD9D9D9, 0xFFF4F0EA,
        0xFFE0457B, 0xFF7E4DD8, 0xFF2F6FE0, 0xFF1FA79B, 0xFF4CAF50,
    ).map { it.toInt() }

    val skinTones = listOf(
        0xFFFBE3D3, 0xFFF6D3BD, 0xFFF1C3A3, 0xFFE8B48F, 0xFFE0AC8A, 0xFFD69E78, 0xFFC68E6A, 0xFFB57A55,
        0xFFA0684A, 0xFF8D5A3B, 0xFF784A30, 0xFF633B26, 0xFF4F2E1E, 0xFF3D2318,
    ).map { it.toInt() }

    val eyeColors = listOf(
        0xFF3B2416, 0xFF5B3A23, 0xFF7A5230, 0xFF8E6B3E, 0xFF6B7A3A, 0xFF5A7A3A, 0xFF3F7F5F,
        0xFF4F7FA8, 0xFF7FA6C9, 0xFF8A9AA6, 0xFF6C5B7B,
    ).map { it.toInt() }

    val lipColors = listOf(0xFFE7A49B, 0xFFD98880, 0xFFC0676E, 0xFFB86B6B, 0xFFA86A62, 0xFF8C4A4A, 0xFF9E2A3A, 0xFF6E3B3B).map { it.toInt() }

    val facialHair = listOf("none" to "None", "stubble" to "Stubble", "mustache" to "Mustache", "goatee" to "Goatee", "short_beard" to "Short beard", "full_beard" to "Full beard")
}
