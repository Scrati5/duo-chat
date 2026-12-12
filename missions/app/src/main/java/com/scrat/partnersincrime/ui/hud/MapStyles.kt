package com.scrat.partnersincrime.ui.hud

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import com.scrat.partnersincrime.ui.MapStyle
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.XYTileSource

/** CARTO basemaps (OpenStreetMap data) recoloured with a colour matrix for the HUD look. */
object MapStyles {
    private fun carto(name: String, style: String) = XYTileSource(
        name, 1, 20, 256, "@2x.png",
        arrayOf("a", "b", "c", "d").map { "https://$it.basemaps.cartocdn.com/$style/" }.toTypedArray(),
        "© OpenStreetMap contributors © CARTO",
    )

    private val dark = carto("pic-carto-dark", "dark_all")
    private val voyager = carto("pic-carto-voyager", "rastertiles/voyager")
    private val light = carto("pic-carto-light", "light_all")

    fun source(s: MapStyle): ITileSource = when (s) {
        MapStyle.NIGHT -> dark
        MapStyle.DUSK -> voyager
        MapStyle.DAY -> light
    }

    fun filter(s: MapStyle): ColorMatrixColorFilter = when (s) {
        // Lift the near-black CARTO dark style into a moody slate blue.
        MapStyle.NIGHT -> ColorMatrixColorFilter(
            ColorMatrix(floatArrayOf(
                1.05f, 0f, 0f, 0f, 6f,
                0f, 1.12f, 0f, 0f, 14f,
                0f, 0f, 1.35f, 0f, 30f,
                0f, 0f, 0f, 1f, 0f,
            )),
        )
        // Inverted colourful voyager tiles, pushed toward teal/purple.
        MapStyle.DUSK -> ColorMatrixColorFilter(
            ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            )).apply {
                postConcat(ColorMatrix(floatArrayOf(
                    0.75f, 0.1f, 0.1f, 0f, 10f,
                    0.05f, 0.8f, 0.1f, 0f, 12f,
                    0.1f, 0.15f, 0.95f, 0f, 30f,
                    0f, 0f, 0f, 1f, 0f,
                )))
            },
        )
        // Desaturated paper-map grey.
        MapStyle.DAY -> ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.35f) })
    }
}
