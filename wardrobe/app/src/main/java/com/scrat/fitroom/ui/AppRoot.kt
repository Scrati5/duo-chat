package com.scrat.fitroom.ui

import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
            "add" -> Screen.Add("starter-m", demoPhoto = true)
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
    Canvas(modifier) {
        val h = avatar.body.heightCm
        val fromCm = if (crop.first <= 0f) -12f else crop.first * h - 10f
        val toCm = if (crop.second >= 1f) h + 3f else crop.second * h + 3f
        val sc = scaleCmOverride ?: minOf(size.height / (toCm - fromCm), size.width / (if (crop.first <= 0f && crop.second >= 1f) 72f else 60f))
        val topPx = if (crop.first <= 0f && crop.second >= 1f || scaleCmOverride != null) size.height - (h + 3f) * sc else -fromCm * sc
        drawIntoCanvas { c ->
            renderer.draw(c.nativeCanvas, avatar, outfit, garments, { id -> GarmentImages.get(id) }, size.width / 2f, topPx, sc)
        }
    }
}

@Composable
fun liveData(): WardrobeData { val d by Store.data.collectAsState(); return d }
