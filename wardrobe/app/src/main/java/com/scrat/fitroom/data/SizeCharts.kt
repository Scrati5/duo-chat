package com.scrat.fitroom.data

import kotlin.math.PI

/** Real garment dimensions derived from its size label (average North American charts) or typed measurements. */
data class GarmentDims(
    val chestCirc: Float? = null,   // garment circumference at the chest (2 x pit-to-pit)
    val waistCirc: Float? = null,   // garment circumference at the waistband
    val inseamCm: Float? = null,    // pants: from label like 32x30
    val innerLengthCm: Float? = null, // shoes: inside length
    val headCirc: Float? = null,    // hats
    val fromLabel: Boolean = true,
)

object SizeCharts {
    private val womenBust = mapOf("XXS" to 78f, "XS" to 82f, "S" to 87f, "M" to 92f, "L" to 98f, "XL" to 105f, "XXL" to 113f, "2XL" to 113f, "XXXL" to 121f, "3XL" to 121f, "4XL" to 129f)
    private val menChest = mapOf("XXS" to 82f, "XS" to 86f, "S" to 92f, "M" to 99f, "L" to 107f, "XL" to 115f, "XXL" to 123f, "2XL" to 123f, "XXXL" to 131f, "3XL" to 131f, "4XL" to 139f)
    private val womenWaist = mapOf("XXS" to 58f, "XS" to 62f, "S" to 67f, "M" to 72f, "L" to 78f, "XL" to 85f, "XXL" to 93f, "2XL" to 93f, "XXXL" to 101f, "3XL" to 101f, "4XL" to 109f)
    private val menWaist = mapOf("XXS" to 68f, "XS" to 72f, "S" to 78f, "M" to 85f, "L" to 93f, "XL" to 101f, "XXL" to 110f, "2XL" to 110f, "XXXL" to 119f, "3XL" to 119f, "4XL" to 128f)
    private val hatLetter = mapOf("XS" to 54f, "S" to 55.5f, "M" to 57f, "L" to 59f, "XL" to 61f, "XXL" to 63f, "OS" to 58f, "OSFA" to 58f)

    // US women's numeric sizes: bust, waist (body)
    private val womenNum = mapOf(
        0 to (81f to 61f), 2 to (84f to 64f), 4 to (86.5f to 66.5f), 6 to (89f to 69f), 8 to (91.5f to 71.5f),
        10 to (94f to 74f), 12 to (98f to 78f), 14 to (102f to 82f), 16 to (106f to 86f), 18 to (111f to 91f),
        20 to (116f to 96f), 22 to (121f to 101f), 24 to (126f to 106f),
    )

    /** Design ease (garment minus body) at the chest by type, cm. */
    fun chestEase(t: GarmentType, g: Gender) = when (t) {
        GarmentType.TANK -> 2f
        GarmentType.TSHIRT -> if (g == Gender.FEMALE) 7f else 10f
        GarmentType.SHIRT -> if (g == Gender.FEMALE) 9f else 12f
        GarmentType.SWEATER -> 14f
        GarmentType.JACKET -> 18f
        GarmentType.DRESS -> 6f
        else -> 8f
    }

    fun dims(g: Garment, gender: Gender): GarmentDims {
        val typed = typedDims(g)
        if (typed != null) return typed
        return fromLabel(g.size, g.type, gender)
    }

    private fun typedDims(g: Garment): GarmentDims? = when {
        g.type.isUpper && g.flatChestCm != null -> GarmentDims(chestCirc = g.flatChestCm * 2, waistCirc = g.flatWaistCm?.times(2), fromLabel = false)
        g.type.isLower && g.flatWaistCm != null -> GarmentDims(waistCirc = g.flatWaistCm * 2, inseamCm = g.lengthCm, fromLabel = false)
        else -> null
    }

    fun fromLabel(raw: String, t: GarmentType, gender: Gender): GarmentDims {
        val s = raw.trim().uppercase().replace("EXTRA ", "X").replace(" ", "")
        val nums = Regex("""\d+(\.\d+)?""").findAll(s).map { it.value.toFloat() }.toList()
        val letter = normalizeLetter(s)

        return when (t.slot) {
            Slot.TOP, Slot.OUTER, Slot.DRESS -> {
                val ease = chestEase(t, gender)
                val body = when {
                    letter != null -> (if (gender == Gender.FEMALE) womenBust else menChest)[letter]
                    nums.isNotEmpty() -> {
                        val n = nums[0]
                        when {
                            gender == Gender.FEMALE && n <= 26 -> womenNumeric(n).first
                            n in 13f..20f -> n * 2.6f * 2.54f            // men's collar size (inches)
                            n in 30f..60f -> n * 2.54f                   // chest in inches (36, 40, 42R...)
                            n in 76f..150f -> n                          // chest in cm
                            n in 40f..64f -> (n - 34f) * 4f + 82f       // EU women 34-44...
                            else -> null
                        }
                    }
                    else -> null
                } ?: (if (gender == Gender.FEMALE) 92f else 99f)
                val waistBody = if (gender == Gender.FEMALE) body - 20f else body - 14f
                GarmentDims(chestCirc = body + ease, waistCirc = waistBody + ease + 4f)
            }
            Slot.BOTTOM -> {
                var waist: Float? = null
                var inseam: Float? = null
                if (letter != null) waist = (if (gender == Gender.FEMALE) womenWaist else menWaist)[letter]
                else if (nums.isNotEmpty()) {
                    val n = nums[0]
                    waist = when {
                        n in 22f..56f && (nums.size > 1 || gender == Gender.MALE || n > 26f) -> n * 2.54f // 32x30 style
                        gender == Gender.FEMALE && n <= 26f -> womenNumeric(n).second
                        n in 56f..150f -> n
                        else -> null
                    }
                    if (nums.size > 1 && nums[1] in 24f..40f) inseam = nums[1] * 2.54f
                }
                val w = (waist ?: if (gender == Gender.FEMALE) 72f else 85f) + 2f // garments run a touch bigger than the label
                GarmentDims(waistCirc = w, inseamCm = inseam)
            }
            Slot.SHOES -> {
                val n = nums.firstOrNull() ?: if (gender == Gender.FEMALE) 8f else 10f
                val foot = when {
                    s.contains("EU") || n >= 33f -> n / 1.5f - 1.5f
                    s.contains("UK") -> 2.54f * (n + 23f) / 3f - if (gender == Gender.FEMALE) 0f else 0f
                    s.contains("W") || gender == Gender.FEMALE -> 2.54f * (n - 1.5f + 22f) / 3f
                    else -> 2.54f * (n + 22f) / 3f
                }
                GarmentDims(innerLengthCm = foot + 1.0f)
            }
            Slot.HAT -> {
                val head = when {
                    letter != null -> hatLetter[letter]
                    s.contains("/") -> fittedHat(s)
                    nums.isNotEmpty() && nums[0] in 6f..8f -> (nums[0] * PI.toFloat() * 2.54f)
                    nums.isNotEmpty() && nums[0] in 48f..66f -> nums[0]
                    s.contains("OS") || s.contains("ONE") -> 58f
                    else -> null
                } ?: 58f
                GarmentDims(headCirc = head)
            }
        }
    }

    /** "7 1/4" -> circumference in cm. */
    private fun fittedHat(s: String): Float? {
        val m = Regex("""(\d)(\d)/(\d)""").find(s) ?: return null
        val inch = m.groupValues[1].toFloat() + m.groupValues[2].toFloat() / m.groupValues[3].toFloat()
        return inch * PI.toFloat() * 2.54f
    }

    private fun womenNumeric(n: Float): Pair<Float, Float> {
        val even = (n.toInt() / 2) * 2
        return womenNum[even.coerceIn(0, 24)] ?: (92f to 72f)
    }

    private fun normalizeLetter(s: String): String? {
        val t = s.replace("SMALL", "S").replace("MEDIUM", "M").replace("LARGE", "L").replace("ONESIZE", "OS")
        val m = Regex("""^(XXS|XS|S|M|L|XL|XXL|XXXL|[2-4]XL|OSFA|OS)$""").find(t) ?: return null
        return m.value
    }

    fun footFromShoeSizeUS(size: Float, g: Gender) = if (g == Gender.FEMALE) 2.54f * (size - 1.5f + 22f) / 3f else 2.54f * (size + 22f) / 3f
    fun shoeSizeUSFromFoot(cm: Float, g: Gender) = if (g == Gender.FEMALE) cm * 3f / 2.54f - 22f + 1.5f else cm * 3f / 2.54f - 22f

    /** Quick body presets for the editor. */
    fun bodyFromLetter(letter: String, g: Gender, heightCm: Float): Body {
        val d = Body.default(g)
        val chest = (if (g == Gender.FEMALE) womenBust else menChest)[letter] ?: d.chestCm
        val waist = (if (g == Gender.FEMALE) womenWaist else menWaist)[letter] ?: d.waistCm
        val hip = if (g == Gender.FEMALE) waist + 27f else waist + 13f
        val k = heightCm / d.heightCm
        val scale = chest / d.chestCm
        return d.copy(
            heightCm = heightCm, chestCm = chest, waistCm = waist, hipCm = hip,
            underbustCm = if (g == Gender.FEMALE) chest - 15f else chest - 8f,
            shoulderCm = d.shoulderCm * (0.75f + 0.25f * scale) * (0.85f + 0.15f * k),
            neckCm = d.neckCm * (0.7f + 0.3f * scale), thighCm = hip * 0.57f,
            inseamCm = d.inseamCm * k, armCm = d.armCm * k, footCm = d.footCm * (0.6f + 0.4f * k),
        )
    }
}
