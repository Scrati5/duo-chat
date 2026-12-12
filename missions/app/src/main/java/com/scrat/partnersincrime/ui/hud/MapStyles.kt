package com.scrat.partnersincrime.ui.hud

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import com.scrat.partnersincrime.ui.MapStyle
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory

/**
 * OpenStreetMap standard tiles (no API key) recoloured with colour matrices: invert + 180 degree hue
 * rotation gives a dark map that keeps water blue and parks green, then a tint sets the mood.
 */
object MapStyles {
    fun source(@Suppress("UNUSED_PARAMETER") s: MapStyle): ITileSource = TileSourceFactory.MAPNIK

    private fun invert() = ColorMatrix(floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    ))

    private fun hue180() = ColorMatrix(floatArrayOf(
        -0.574f, 1.430f, 0.144f, 0f, 0f,
        0.426f, 0.430f, 0.144f, 0f, 0f,
        0.426f, 1.430f, -0.856f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    ))

    private fun tint(r: Float, g: Float, b: Float, ro: Float, go: Float, bo: Float) = ColorMatrix(floatArrayOf(
        r, 0f, 0f, 0f, ro,
        0f, g, 0f, 0f, go,
        0f, 0f, b, 0f, bo,
        0f, 0f, 0f, 1f, 0f,
    ))

    private fun sat(v: Float) = ColorMatrix().apply { setSaturation(v) }

    fun filter(s: MapStyle): ColorMatrixColorFilter = ColorMatrixColorFilter(
        when (s) {
            // Slate-blue night city.
            MapStyle.NIGHT -> invert().apply {
                postConcat(hue180()); postConcat(sat(0.55f)); postConcat(tint(0.85f, 0.95f, 1.15f, 4f, 8f, 18f))
            }
            // Warmer neon dusk: teal water, purple-ish land.
            MapStyle.DUSK -> invert().apply {
                postConcat(hue180()); postConcat(sat(1.2f)); postConcat(tint(1.05f, 0.85f, 1.15f, 14f, 2f, 22f))
            }
            // Desaturated paper-map grey.
            MapStyle.DAY -> sat(0.25f).apply { postConcat(tint(0.95f, 0.95f, 0.97f, 0f, 0f, 4f)) }
        },
    )
}
