package com.ascendin.videowall

import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Plays the video into a SurfaceTexture and draws it on the wallpaper with OpenGL,
 * so the crop / fit is done by us and keeps the video's real aspect ratio.
 * Everything (EGL, GL, MediaPlayer) runs on one dedicated thread.
 */
class GlVideoRenderer(
    private val videoFile: () -> File,
    private val fillScreen: () -> Boolean,
    private val soundOn: () -> Boolean,
) {
    private val thread = HandlerThread("VideoWallpaperGL").apply { start() }
    private val handler = Handler(thread.looper)

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var program = 0
    private var aPos = 0
    private var aTex = 0
    private var uSt = 0
    private var uScale = 0
    private var uTex = 0
    private var texId = 0

    private var surfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var visible = false
    private var hasFrame = false

    private var width = 0
    private var height = 0
    private var videoW = 0
    private var videoH = 0
    private val stMatrix = FloatArray(16)

    private val posBuf = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texBuf = floatBuffer(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))

    // ---- called from the wallpaper engine (main thread) ----

    fun surfaceCreated(surface: Surface) {
        handler.post {
            try {
                initGl(surface)
                startPlayer()
            } catch (e: Exception) {
                Log.e(TAG, "GL setup failed", e)
            }
        }
    }

    fun surfaceChanged(w: Int, h: Int) {
        handler.post {
            width = w
            height = h
            draw()
        }
    }

    fun surfaceDestroyed() {
        val done = CountDownLatch(1)
        handler.post {
            releasePlayer()
            releaseGl()
            done.countDown()
        }
        done.await(3, TimeUnit.SECONDS)
    }

    fun visibilityChanged(v: Boolean) {
        handler.post {
            visible = v
            updatePlayback()
        }
    }

    fun videoChanged() {
        handler.post {
            releasePlayer()
            hasFrame = false
            draw()
            startPlayer()
        }
    }

    fun scaleChanged() {
        handler.post { draw() }
    }

    fun soundChanged() {
        handler.post { applyVolume() }
    }

    fun quit() {
        handler.post {
            releasePlayer()
            releaseGl()
        }
        thread.quitSafely()
    }

    // ---- render thread ----

    private fun initGl(surface: Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "eglInitialize failed" }

        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "no EGL config"
        }
        val config = configs[0]

        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        eglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, config, surface, intArrayOf(EGL14.EGL_NONE), 0
        )
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }

        program = buildProgram()
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aTex = GLES20.glGetAttribLocation(program, "aTex")
        uSt = GLES20.glGetUniformLocation(program, "uSt")
        uScale = GLES20.glGetUniformLocation(program, "uScale")
        uTex = GLES20.glGetUniformLocation(program, "uTex")

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        texId = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(texId)
        st.setOnFrameAvailableListener({ onFrameAvailable() }, handler)
        surfaceTexture = st
        videoSurface = Surface(st)
        draw()
    }

    private fun onFrameAvailable() {
        val st = surfaceTexture ?: return
        if (eglSurface == EGL14.EGL_NO_SURFACE) return
        try {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
            hasFrame = true
            draw()
        } catch (e: Exception) {
            Log.e(TAG, "frame update failed", e)
        }
    }

    private fun draw() {
        if (eglSurface == EGL14.EGL_NO_SURFACE || width == 0 || height == 0) return
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (hasFrame && videoW > 0 && videoH > 0) {
            val videoAspect = videoW.toFloat() / videoH
            val screenAspect = width.toFloat() / height
            var sx = 1f
            var sy = 1f
            if (fillScreen()) {
                // Cover the screen, crop the overflow.
                if (videoAspect > screenAspect) sx = videoAspect / screenAspect else sy = screenAspect / videoAspect
            } else {
                // Whole video visible, black bars.
                if (videoAspect > screenAspect) sy = screenAspect / videoAspect else sx = videoAspect / screenAspect
            }

            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
            GLES20.glUniform1i(uTex, 0)
            GLES20.glUniformMatrix4fv(uSt, 1, false, stMatrix, 0)
            GLES20.glUniform2f(uScale, sx, sy)
            GLES20.glEnableVertexAttribArray(aPos)
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, posBuf)
            GLES20.glEnableVertexAttribArray(aTex)
            GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texBuf)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun startPlayer() {
        val surface = videoSurface ?: return
        val file = videoFile()
        if (!file.exists() || file.length() == 0L) return
        readVideoSize(file)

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
            mp.setSurface(surface)
            mp.isLooping = true
            applyVolume()
            mp.setOnVideoSizeChangedListener { _, w, h ->
                if ((videoW == 0 || videoH == 0) && w > 0 && h > 0) {
                    videoW = w
                    videoH = h
                    draw()
                }
            }
            mp.setOnPreparedListener { ready ->
                if (player !== ready) return@setOnPreparedListener
                prepared = true
                if (visible) ready.start() else ready.seekTo(0)
            }
            mp.setOnErrorListener { failed, what, extra ->
                Log.e(TAG, "player error $what/$extra")
                if (player === failed) releasePlayer()
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "player setup failed", e)
            releasePlayer()
        }
    }

    private fun readVideoSize(file: File) {
        videoW = 0
        videoH = 0
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) {
                videoW = h
                videoH = w
            } else {
                videoW = w
                videoH = h
            }
        } catch (e: Exception) {
            Log.e(TAG, "couldn't read video size", e)
        } finally {
            try {
                r.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun updatePlayback() {
        val p = player ?: return
        if (!prepared) return
        try {
            if (visible && !p.isPlaying) p.start()
            if (!visible && p.isPlaying) p.pause()
        } catch (_: IllegalStateException) {
        }
    }

    private fun applyVolume() {
        val v = if (soundOn()) 1f else 0f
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
            p.setOnVideoSizeChangedListener(null)
            p.release()
        } catch (_: Exception) {
        }
    }

    private fun releaseGl() {
        videoSurface?.release()
        videoSurface = null
        surfaceTexture?.release()
        surfaceTexture = null
        hasFrame = false
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (texId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
                texId = 0
            }
            if (program != 0) {
                GLES20.glDeleteProgram(program)
                program = 0
            }
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglReleaseThread()
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
    }

    private fun buildProgram(): Int {
        val vs = compile(GLES20.GL_VERTEX_SHADER, VERTEX)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (ok[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            throw RuntimeException("link failed: $log")
        }
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw RuntimeException("shader failed: $log")
        }
        return s
    }

    private fun floatBuffer(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(a)
            position(0)
        }

    companion object {
        private const val TAG = "VideoWallpaper"

        private const val VERTEX = """
            attribute vec2 aPos;
            attribute vec2 aTex;
            uniform mat4 uSt;
            uniform vec2 uScale;
            varying vec2 vTex;
            void main() {
                gl_Position = vec4(aPos * uScale, 0.0, 1.0);
                vTex = (uSt * vec4(aTex, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTex;
            uniform samplerExternalOES uTex;
            void main() {
                gl_FragColor = texture2D(uTex, vTex);
            }
        """
    }
}
