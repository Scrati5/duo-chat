package com.ascendin.videowall

import android.content.SharedPreferences
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    inner class VideoEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val prefs = Prefs.get(this@VideoWallpaperService)
        private val renderer = GlVideoRenderer(
            videoFile = { Prefs.videoFile(this@VideoWallpaperService) },
            fillScreen = { prefs.getBoolean(Prefs.KEY_FILL, true) },
            soundOn = { prefs.getBoolean(Prefs.KEY_SOUND, false) },
        )

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            renderer.quit()
            super.onDestroy()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            renderer.surfaceCreated(holder.surface)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            renderer.surfaceChanged(width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            renderer.surfaceDestroyed()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            renderer.visibilityChanged(visible)
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            when (key) {
                Prefs.KEY_VERSION -> renderer.videoChanged()
                Prefs.KEY_FILL -> renderer.scaleChanged()
                Prefs.KEY_SOUND -> renderer.soundChanged()
            }
        }
    }
}
