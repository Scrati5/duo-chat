package com.ascendin.videowall

import android.content.Context
import android.content.SharedPreferences
import java.io.File

object Prefs {
    private const val NAME = "videowall"
    const val KEY_VERSION = "version"
    const val KEY_FILL = "fill"
    const val KEY_SOUND = "sound"

    fun get(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun videoFile(context: Context): File = File(context.filesDir, "wallpaper_video")
}
