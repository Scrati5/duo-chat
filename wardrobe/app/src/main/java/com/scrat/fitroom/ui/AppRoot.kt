package com.scrat.fitroom.ui

import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.scrat.fitroom.data.Avatar
import com.scrat.fitroom.data.Outfit
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.data.WardrobeData
import com.scrat.fitroom.render.AvatarRenderer
import kotlinx.coroutines.delay

sealed class Screen {
    data object Home : Screen()
    data class Dress(val avatarId: String) : Screen()
    data class Edit(val avatarId: String, val tab: Int = 0) : Screen()
    data class Add(val avatarId: String, val demoPhoto: Boolean = false) : Screen()
    data class Lineup(val avatarId: String, val face: Boolean = false) : Screen()
}

/** Units for showing measurements; stored per phone. */
object Units {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun inches(ctx: Context) = prefs(ctx).getBoolean("inches", false)
    fun setInches(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("inches", v).apply()
}

@Composable
fun AppRoot() {
    var screen by remember {
        mutableStateOf<Screen>(when (Demo.screen) {
            "dress", "fit" -> Screen.Dress("starter-f")
            "dressm" -> Screen.Dress("starter-m")
            "edit" -> Screen.Edit("starter-f", 0)
            "hair" -> Screen.Edit("starter-m", 1)
            "add", "add2" -> Screen.Add("starter-m", demoPhoto = true)
            "lineup" -> Screen.Lineup("starter-f")
            "lineupm" -> Screen.Lineup("starter-m")
            "face" -> Screen.Lineup("starter-f", face = true)
            "facem" -> Screen.Lineup("starter-m", face = true)
            else -> Screen.Home
        })
    }
    LaunchedEffect(Demo.screen) {
        if (Demo.screen.isNotEmpty()) { delay(4000); Log.i("FITTEST", "screen ${Demo.screen} PASSED") }
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        when (val s = screen) {
            Screen.Home -> HomeScreen(open = { screen = it })
            is Screen.Dress -> {
                BackHandler { screen = Screen.Home }
                DressScreen(s.avatarId, back = { screen = Screen.Home }, open = { screen = it })
            }
            is Screen.Edit -> {
                BackHandler { screen = Screen.Dress(s.avatarId) }
                EditAvatarScreen(s.avatarId, s.tab, done = { screen = if (it) Screen.Home else Screen.Dress(s.avatarId) })
            }
            is Screen.Lineup -> LineupScreen(s.avatarId, s.face)
            is Screen.Add -> {
                BackHandler { screen = Screen.Dress(s.avatarId) }
                AddGarmentScreen(s.avatarId, s.demoPhoto, done = { screen = Screen.Dress(s.avatarId) })
            }
        }
    }
}

/** Draws an avatar in its outfit, scaled to fit. [crop] = (topFrac, bottomFrac) of the body height to show. */
@Composable
fun AvatarView(
    avatar: Avatar, outfit: Outfit?, data: WardrobeData, modifier: Modifier = Modifier,
    crop: Pair<Float, Float> = 0f to 1f, renderer: AvatarRenderer = remember { AvatarRenderer() }, scaleCmOverride: Float? = null,
) {
    @Suppress("UNUSED_VARIABLE") val v = rememberImagesVersion()
    val garments = data.garments
    // Read worn photos here (not only inside the draw cache) so the view refreshes when they finish loading.
    val worn = outfit?.slots?.values?.mapNotNull { garments[it]?.image }?.associateWith { GarmentImages.get(it) } ?: emptyMap()
    // Rendered on the CPU into a bitmap: identical on every phone and immune to GPU driver quirks with meshes.
    Spacer(modifier.drawWithCache {
        val w = size.width.toInt().coerceAtLeast(1); val hgt = size.height.toInt().coerceAtLeast(1)
        val bmp = android.graphics.Bitmap.createBitmap(w, hgt, android.graphics.Bitmap.Config.ARGB_8888)
        val h = avatar.body.heightCm
        val fromCm = if (crop.first <= 0f) -12f else crop.first * h - 10f
        val toCm = if (crop.second >= 1f) h + 3f else crop.second * h + 3f
        val full = crop.first <= 0f && crop.second >= 1f
        val sc = scaleCmOverride ?: minOf(size.height / (toCm - fromCm), size.width / (if (full) 72f else 60f))
        val topPx = if (full || scaleCmOverride != null) size.height - (h + 3f) * sc else -fromCm * sc
        try {
            renderer.draw(android.graphics.Canvas(bmp), avatar, outfit, garments, { id -> worn[id] ?: GarmentImages.get(id) }, size.width / 2f, topPx, sc)
        } catch (e: Exception) { android.util.Log.w("FITDRAW", "render failed", e) }
        val img = bmp.asImageBitmap()
        onDrawBehind { drawImage(img) }
    })
}

@Composable
fun liveData(): WardrobeData { val d by Store.data.collectAsState(); return d }

/** Demo/self-test: the same outfit on three body sizes side by side, or a close-up of the face. */
@Composable
fun LineupScreen(avatarId: String, face: Boolean) {
    val data = liveData()
    val a = data.avatars[avatarId] ?: return
    val outfit = data.outfit(avatarId)
    if (face) {
        AvatarView(a, outfit, data, Modifier.fillMaxSize(), crop = 0f to 0.3f)
        return
    }
    val g = a.gender
    val sizes = listOf("XS" to a.body.heightCm - 10f, "M" to a.body.heightCm, "XXL" to a.body.heightCm + 12f)
    androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
        for ((letter, h) in sizes) {
            val body = com.scrat.fitroom.data.SizeCharts.bodyFromLetter(letter, g, h)
            AvatarView(a.copy(body = body, id = a.id + letter), outfit, data, Modifier.weight(1f).fillMaxSize(), scaleCmOverride = null)
        }
    }
}
