package com.duochat.app.ui.photo

import android.graphics.ColorMatrix

data class PhotoFilter(val name: String, val matrix: FloatArray)

data class Adjustments(
    val brightness: Float = 0f,   // -100..100 (added to each channel)
    val contrast: Float = 1f,     // 0.5..1.5
    val saturation: Float = 1f,   // 0..2
    val warmth: Float = 0f,       // -1..1
) {
    val isDefault: Boolean get() = this == Adjustments()
}

object Filters {
    private fun identity() = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    private fun saturation(s: Float): FloatArray = ColorMatrix().apply { setSaturation(s) }.array.copyOf()

    private fun contrast(c: Float): FloatArray {
        val t = (1f - c) * 128f
        return floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    private fun concat(first: FloatArray, then: FloatArray): FloatArray =
        ColorMatrix(first).apply { postConcat(ColorMatrix(then)) }.array.copyOf()

    val all: List<PhotoFilter> = listOf(
        PhotoFilter("Original", identity()),
        PhotoFilter("Vivid", saturation(1.6f)),
        PhotoFilter("Mono", saturation(0f)),
        PhotoFilter("Noir", concat(saturation(0f), contrast(1.5f))),
        PhotoFilter(
            "Sepia", floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Vintage", floatArrayOf(
                0.6f, 0.3f, 0.1f, 0f, 20f,
                0.2f, 0.7f, 0.1f, 0f, 10f,
                0.2f, 0.1f, 0.5f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Warm", floatArrayOf(
                1.1f, 0f, 0f, 0f, 12f,
                0f, 1.02f, 0f, 0f, 4f,
                0f, 0f, 0.85f, 0f, -12f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Cool", floatArrayOf(
                0.88f, 0f, 0f, 0f, -10f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1.15f, 0f, 16f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Fade", floatArrayOf(
                0.8f, 0f, 0f, 0f, 40f,
                0f, 0.8f, 0f, 0f, 40f,
                0f, 0f, 0.8f, 0f, 40f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Rose", floatArrayOf(
                1.1f, 0.1f, 0.1f, 0f, 15f,
                0f, 0.9f, 0f, 0f, 0f,
                0.05f, 0.05f, 1f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Emerald", floatArrayOf(
                0.9f, 0f, 0f, 0f, 0f,
                0.1f, 1.1f, 0.1f, 0f, 10f,
                0f, 0f, 0.9f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
        PhotoFilter(
            "Invert", floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            )
        ),
    )

    /** Filter first, then user adjustments. Returns a 4x5 matrix usable by both Compose and android.graphics. */
    fun build(filter: PhotoFilter, adj: Adjustments): FloatArray {
        val m = ColorMatrix(filter.matrix)
        m.postConcat(ColorMatrix(saturation(adj.saturation)))
        m.postConcat(ColorMatrix(contrast(adj.contrast)))
        val b = adj.brightness
        m.postConcat(
            ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, b,
                    0f, 1f, 0f, 0f, b,
                    0f, 0f, 1f, 0f, b,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        )
        val w = adj.warmth * 25f
        m.postConcat(
            ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, w,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, 1f, 0f, -w,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        )
        return m.array.copyOf()
    }
}
