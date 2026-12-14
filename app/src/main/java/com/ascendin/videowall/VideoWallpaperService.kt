package com.ascendin.videowall

import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    inner class VideoEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val prefs = Prefs.get(this@VideoWallpaperService)
        private var player: MediaPlayer? = null
        private var prepared = false
        private var surfaceReady = false

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            releasePlayer()
            super.onDestroy()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            surfaceReady = true
            startPlayer(holder)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false
            releasePlayer()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            val p = player ?: return
            if (!prepared) return
            try {
                if (visible) {
                    if (!p.isPlaying) p.start()
                } else if (p.isPlaying) {
                    p.pause()
                }
            } catch (_: IllegalStateException) {
            }
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            when (key) {
                Prefs.KEY_VERSION, Prefs.KEY_FILL -> if (surfaceReady) {
                    releasePlayer()
                    startPlayer(surfaceHolder)
                }
                Prefs.KEY_SOUND -> applyVolume()
            }
        }

        private fun startPlayer(holder: SurfaceHolder) {
            val file = Prefs.videoFile(this@VideoWallpaperService)
            if (!file.exists() || file.length() == 0L) return

            val mp = MediaPlayer()
            player = mp
            prepared = false
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                mp.setDataSource(file.path)
                mp.setSurface(holder.surface)
                mp.isLooping = true
                applyVolume()
                mp.setOnPreparedListener { ready ->
                    if (player !== ready) return@setOnPreparedListener
                    prepared = true
                    try {
                        ready.setVideoScalingMode(
                            if (prefs.getBoolean(Prefs.KEY_FILL, true))
                                MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                            else
                                MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT
                        )
                    } catch (_: Exception) {
                    }
                    if (isVisible) ready.start()
                }
                mp.setOnErrorListener { failed, _, _ ->
                    if (player === failed) releasePlayer()
                    true
                }
                mp.prepareAsync()
            } catch (_: Exception) {
                releasePlayer()
            }
        }

        private fun applyVolume() {
            val v = if (prefs.getBoolean(Prefs.KEY_SOUND, false)) 1f else 0f
            try {
                player?.setVolume(v, v)
            } catch (_: IllegalStateException) {
            }
        }

        private fun releasePlayer() {
            val p = player ?: return
            player = null
            prepared = false
            try {
                p.setOnPreparedListener(null)
                p.setOnErrorListener(null)
                p.release()
            } catch (_: Exception) {
            }
        }
    }
}
