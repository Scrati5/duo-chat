package com.scrat.fitroom.data

import org.json.JSONArray
import org.json.JSONObject

enum class Gender(val key: String, val label: String) {
    FEMALE("f", "Female"), MALE("m", "Male");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: FEMALE }
}

/** All body numbers are centimetres (circumferences unless the name says width/length). */
data class Body(
    val heightCm: Float,
    val shoulderCm: Float,   // shoulder width, bone to bone across the back
    val neckCm: Float,
    val chestCm: Float,      // chest / bust circumference
    val underbustCm: Float,
    val waistCm: Float,
    val hipCm: Float,
    val thighCm: Float,
    val inseamCm: Float,
    val armCm: Float,        // shoulder point to wrist
    val headCm: Float,
    val footCm: Float,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("h", heightCm).put("sh", shoulderCm).put("n", neckCm).put("c", chestCm).put("ub", underbustCm)
        .put("w", waistCm).put("hp", hipCm).put("t", thighCm).put("i", inseamCm).put("a", armCm).put("hd", headCm).put("f", footCm)

    companion object {
        fun fromJson(j: JSONObject, g: Gender): Body {
            val d = default(g)
            fun f(k: String, def: Float) = j.optDouble(k, def.toDouble()).toFloat()
            return Body(
                f("h", d.heightCm), f("sh", d.shoulderCm), f("n", d.neckCm), f("c", d.chestCm), f("ub", d.underbustCm),
                f("w", d.waistCm), f("hp", d.hipCm), f("t", d.thighCm), f("i", d.inseamCm), f("a", d.armCm), f("hd", d.headCm), f("f", d.footCm),
            )
        }

        fun default(g: Gender) = if (g == Gender.FEMALE)
            Body(165f, 38f, 33f, 91f, 76f, 72f, 99f, 56f, 76f, 56f, 55.5f, 24f)
        else
            Body(178f, 46f, 39f, 100f, 92f, 85f, 99f, 56f, 81f, 61f, 57.5f, 27f)
    }
}

/** How the avatar looks. Colours are ARGB ints. */
data class Look(
    val hair: String,
    val hairColor: Int,
    val skin: Int,
    val eyes: Int,
    val brows: Int = 1,       // 0 thin, 1 medium, 2 thick
    val facialHair: String = "none",
    val lips: Int = 0xFFB86B6B.toInt(),
) {
    fun toJson(): JSONObject = JSONObject().put("hs", hair).put("hc", hairColor).put("sk", skin).put("ey", eyes)
        .put("br", brows).put("fh", facialHair).put("lp", lips)

    companion object {
        fun fromJson(j: JSONObject, g: Gender): Look {
            val d = default(g)
            return Look(
                j.optString("hs", d.hair), j.optInt("hc", d.hairColor), j.optInt("sk", d.skin), j.optInt("ey", d.eyes),
                j.optInt("br", d.brows), j.optString("fh", d.facialHair), j.optInt("lp", d.lips),
            )
        }

        fun default(g: Gender) = if (g == Gender.FEMALE)
            Look("long_wavy", 0xFF4A2F22.toInt(), 0xFFE0AC8A.toInt(), 0xFF5A7A3A.toInt(), 1, "none", 0xFFC0676E.toInt())
        else
            Look("side_part", 0xFF2B1D16.toInt(), 0xFFC68E6A.toInt(), 0xFF5B3A23.toInt(), 2, "stubble", 0xFFA86A62.toInt())
    }
}

enum class Slot(val key: String, val label: String) {
    TOP("top", "Top"), OUTER("outer", "Outerwear"), BOTTOM("bottom", "Bottoms"), DRESS("dress", "Dress"),
    SHOES("shoes", "Shoes"), HAT("hat", "Hat");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } }
}

/** What kind of garment; decides where it sits on the body and how it is fitted. */
enum class GarmentType(val key: String, val label: String, val slot: Slot) {
    TSHIRT("tshirt", "T-shirt / top", Slot.TOP),
    SHIRT("shirt", "Shirt / blouse", Slot.TOP),
    SWEATER("sweater", "Sweater / hoodie", Slot.TOP),
    TANK("tank", "Tank / cami", Slot.TOP),
    JACKET("jacket", "Jacket / coat", Slot.OUTER),
    PANTS("pants", "Pants / jeans", Slot.BOTTOM),
    SHORTS("shorts", "Shorts", Slot.BOTTOM),
    SKIRT("skirt", "Skirt", Slot.BOTTOM),
    DRESS("dress", "Dress / jumpsuit", Slot.DRESS),
    SHOES("shoes", "Shoes", Slot.SHOES),
    HAT("hat", "Hat / cap", Slot.HAT);

    val isUpper get() = slot == Slot.TOP || slot == Slot.OUTER || slot == Slot.DRESS
    val isLower get() = slot == Slot.BOTTOM

    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: TSHIRT }
}

/**
 * A photographed garment. Real-world size comes either from the size label (via a standard chart)
 * or from flat measurements the user typed; the photo's proportions supply everything else.
 */
data class Garment(
    val id: String,
    val avatarId: String,
    val name: String,
    val type: GarmentType,
    val size: String,              // label as typed: "M", "32x30", "8", "10.5"...
    val flatChestCm: Float? = null, // pit to pit, laid flat
    val flatWaistCm: Float? = null, // waistband edge to edge, laid flat
    val lengthCm: Float? = null,    // optional: top of collar/waistband to hem
    val stretch: Int = 1,           // 0 none (denim, woven), 1 some, 2 very stretchy (knit, spandex)
    val image: String,              // image id (sha prefix)
    val imgW: Int,
    val imgH: Int,
    val createdMs: Long,
    val updatedMs: Long,
    val deleted: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("av", avatarId).put("n", name).put("ty", type.key).put("sz", size)
        .apply { flatChestCm?.let { put("fc", it) }; flatWaistCm?.let { put("fw", it) }; lengthCm?.let { put("ln", it) } }
        .put("st", stretch).put("img", image).put("iw", imgW).put("ih", imgH).put("c", createdMs).put("u", updatedMs).put("x", deleted)

    companion object {
        fun fromJson(j: JSONObject) = Garment(
            j.getString("id"), j.getString("av"), j.optString("n"), GarmentType.of(j.optString("ty")), j.optString("sz"),
            j.optDoubleOrNull("fc"), j.optDoubleOrNull("fw"), j.optDoubleOrNull("ln"), j.optInt("st", 1),
            j.getString("img"), j.optInt("iw"), j.optInt("ih"), j.optLong("c"), j.optLong("u"), j.optBoolean("x"),
        )
    }
}

data class Avatar(
    val id: String,
    val name: String,
    val gender: Gender,
    val body: Body,
    val look: Look,
    val updatedMs: Long,
    val deleted: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("g", gender.key).put("b", body.toJson())
        .put("l", look.toJson()).put("u", updatedMs).put("x", deleted)

    companion object {
        fun fromJson(j: JSONObject): Avatar {
            val g = Gender.of(j.optString("g"))
            return Avatar(j.getString("id"), j.optString("n"), g, Body.fromJson(j.optJSONObject("b") ?: JSONObject(), g),
                Look.fromJson(j.optJSONObject("l") ?: JSONObject(), g), j.optLong("u"), j.optBoolean("x"))
        }

        /** Both phones start with these two, with fixed ids, so linking never duplicates them. */
        fun starters() = listOf(
            Avatar("starter-f", "Her", Gender.FEMALE, Body.default(Gender.FEMALE), Look.default(Gender.FEMALE), 0),
            Avatar("starter-m", "Him", Gender.MALE, Body.default(Gender.MALE), Look.default(Gender.MALE), 0),
        )
    }
}

/** What an avatar is wearing right now. */
data class Outfit(
    val avatarId: String,
    val slots: Map<Slot, String>,
    val tucked: Boolean,
    val updatedMs: Long,
) {
    fun toJson(): JSONObject = JSONObject().put("av", avatarId).put("tk", tucked).put("u", updatedMs)
        .put("s", JSONObject().apply { slots.forEach { (k, v) -> put(k.key, v) } })

    companion object {
        fun fromJson(j: JSONObject): Outfit {
            val s = j.optJSONObject("s") ?: JSONObject()
            val m = mutableMapOf<Slot, String>()
            s.keys().forEach { k -> Slot.of(k)?.let { m[it] = s.getString(k) } }
            return Outfit(j.getString("av"), m, j.optBoolean("tk"), j.optLong("u"))
        }
    }
}

/** A saved look. */
data class SavedLook(
    val id: String,
    val avatarId: String,
    val name: String,
    val slots: Map<Slot, String>,
    val tucked: Boolean,
    val updatedMs: Long,
    val deleted: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("av", avatarId).put("n", name).put("tk", tucked).put("u", updatedMs).put("x", deleted)
        .put("s", JSONObject().apply { slots.forEach { (k, v) -> put(k.key, v) } })

    companion object {
        fun fromJson(j: JSONObject): SavedLook {
            val s = j.optJSONObject("s") ?: JSONObject()
            val m = mutableMapOf<Slot, String>()
            s.keys().forEach { k -> Slot.of(k)?.let { m[it] = s.getString(k) } }
            return SavedLook(j.getString("id"), j.getString("av"), j.optString("n"), m, j.optBoolean("tk"), j.optLong("u"), j.optBoolean("x"))
        }
    }
}

/**
 * Everything both phones share. Every message is a partial WardrobeData; merge is last-writer-wins per
 * item (ties broken deterministically) so the order messages arrive in never matters.
 */
data class WardrobeData(
    val avatars: Map<String, Avatar> = emptyMap(),
    val garments: Map<String, Garment> = emptyMap(),
    val outfits: Map<String, Outfit> = emptyMap(),
    val looks: Map<String, SavedLook> = emptyMap(),
) {
    fun merge(o: WardrobeData) = WardrobeData(
        lww(avatars, o.avatars, { it.updatedMs }, { it.toJson().toString() }),
        lww(garments, o.garments, { it.updatedMs }, { it.toJson().toString() }),
        lww(outfits, o.outfits, { it.updatedMs }, { it.toJson().toString() }),
        lww(looks, o.looks, { it.updatedMs }, { it.toJson().toString() }),
    )

    val liveAvatars get() = (Avatar.starters().associateBy { it.id } + avatars).values.filter { !it.deleted }.sortedBy { it.id }
    fun avatar(id: String) = avatars[id] ?: Avatar.starters().firstOrNull { it.id == id }
    fun wardrobe(avatarId: String) = garments.values.filter { it.avatarId == avatarId && !it.deleted }.sortedByDescending { it.createdMs }
    fun outfit(avatarId: String) = outfits[avatarId] ?: Outfit(avatarId, emptyMap(), false, 0)
    fun looksFor(avatarId: String) = looks.values.filter { it.avatarId == avatarId && !it.deleted }.sortedByDescending { it.updatedMs }
    val neededImages get() = garments.values.filter { !it.deleted }.map { it.image }.toSet()
    val isEmpty get() = avatars.isEmpty() && garments.isEmpty() && outfits.isEmpty() && looks.isEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        if (avatars.isNotEmpty()) put("a", JSONArray().apply { avatars.values.forEach { put(it.toJson()) } })
        if (garments.isNotEmpty()) put("g", JSONArray().apply { garments.values.forEach { put(it.toJson()) } })
        if (outfits.isNotEmpty()) put("o", JSONArray().apply { outfits.values.forEach { put(it.toJson()) } })
        if (looks.isNotEmpty()) put("l", JSONArray().apply { looks.values.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(j: JSONObject) = WardrobeData(
            j.optJSONArray("a").objs().map { Avatar.fromJson(it) }.associateBy { it.id },
            j.optJSONArray("g").objs().map { Garment.fromJson(it) }.associateBy { it.id },
            j.optJSONArray("o").objs().map { Outfit.fromJson(it) }.associateBy { it.avatarId },
            j.optJSONArray("l").objs().map { SavedLook.fromJson(it) }.associateBy { it.id },
        )

        private fun <T> lww(a: Map<String, T>, b: Map<String, T>, time: (T) -> Long, tie: (T) -> String): Map<String, T> {
            if (b.isEmpty()) return a
            val out = a.toMutableMap()
            for ((k, v) in b) {
                val cur = out[k]
                out[k] = when {
                    cur == null -> v
                    time(v) > time(cur) -> v
                    time(v) < time(cur) -> cur
                    tie(v) > tie(cur) -> v
                    else -> cur
                }
            }
            return out
        }
    }
}

private fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONObject.optDoubleOrNull(k: String): Float? = if (has(k) && !isNull(k)) optDouble(k).toFloat().takeIf { !it.isNaN() } else null
