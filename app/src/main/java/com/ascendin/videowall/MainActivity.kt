package com.ascendin.videowall

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File
import java.io.IOException

class MainActivity : Activity() {
    private lateinit var preview: VideoView
    private lateinit var emptyText: TextView
    private lateinit var status: TextView
    private lateinit var pickBtn: Button
    private lateinit var applyBtn: Button
    private lateinit var fillSwitch: Switch
    private lateinit var soundSwitch: Switch
    private var copying = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        preview = findViewById(R.id.preview)
        emptyText = findViewById(R.id.empty)
        status = findViewById(R.id.status)
        pickBtn = findViewById(R.id.pick)
        applyBtn = findViewById(R.id.apply)
        fillSwitch = findViewById(R.id.fill)
        soundSwitch = findViewById(R.id.sound)

        val prefs = Prefs.get(this)
        fillSwitch.isChecked = prefs.getBoolean(Prefs.KEY_FILL, true)
        soundSwitch.isChecked = prefs.getBoolean(Prefs.KEY_SOUND, false)
        fillSwitch.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean(Prefs.KEY_FILL, on).apply()
        }
        soundSwitch.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean(Prefs.KEY_SOUND, on).apply()
        }

        pickBtn.setOnClickListener { pickVideo() }
        applyBtn.setOnClickListener { applyWallpaper() }

        preview.setOnPreparedListener { mp ->
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            preview.start()
        }
        preview.setOnErrorListener { _, _, _ ->
            status.text = "This video won't play on your phone. Try another one (MP4 works best)."
            true
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        super.onPause()
        preview.stopPlayback()
    }

    private fun hasVideo(): Boolean {
        val f = Prefs.videoFile(this)
        return f.exists() && f.length() > 0
    }

    private fun isActive(): Boolean =
        WallpaperManager.getInstance(this).wallpaperInfo?.packageName == packageName

    private fun refresh() {
        val has = hasVideo()
        emptyText.visibility = if (has) View.GONE else View.VISIBLE
        preview.visibility = if (has) View.VISIBLE else View.GONE
        pickBtn.isEnabled = !copying
        applyBtn.isEnabled = has && !copying
        pickBtn.text = if (has) "Choose a different video" else "Choose video"
        if (copying) return
        if (has) preview.setVideoPath(Prefs.videoFile(this).path)
        status.text = when {
            !has -> "Pick a video to use as your wallpaper."
            isActive() -> "Your video wallpaper is on. Choosing a new video swaps it straight away."
            else -> "Video ready. Tap Set as wallpaper."
        }
    }

    private fun pickVideo() {
        val intent = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).setType("video/*")
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*")
        }
        try {
            startActivityForResult(intent, REQ_PICK)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("video/*"), REQ_PICK)
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(this, "No app found to pick a video", Toast.LENGTH_LONG).show()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        importVideo(uri)
    }

    private fun querySize(uri: Uri): Long = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
    } catch (e: Exception) {
        -1L
    }

    private fun importVideo(uri: Uri) {
        copying = true
        preview.stopPlayback()
        pickBtn.isEnabled = false
        applyBtn.isEnabled = false
        status.text = "Copying video…"
        val total = querySize(uri)
        val appContext = applicationContext

        Thread {
            val tmp = File(appContext.filesDir, "import.tmp")
            val error: String? = try {
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: throw IOException("couldn't open the file")
                input.use { inp ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(1 shl 16)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    runOnUiThread { status.text = "Copying video… $pct%" }
                                }
                            }
                        }
                    }
                }
                if (!tmp.renameTo(Prefs.videoFile(appContext))) throw IOException("couldn't save the file")
                null
            } catch (e: Exception) {
                tmp.delete()
                e.message ?: e.toString()
            }

            runOnUiThread {
                copying = false
                if (error == null) {
                    Prefs.get(appContext).edit()
                        .putLong(Prefs.KEY_VERSION, System.currentTimeMillis())
                        .apply()
                    refresh()
                } else {
                    refresh()
                    status.text = "Couldn't load that video: $error"
                }
            }
        }.start()
    }

    private fun applyWallpaper() {
        if (!hasVideo()) return
        val component = ComponentName(this, VideoWallpaperService::class.java)
        try {
            startActivity(
                Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            )
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                Toast.makeText(this, "Pick \"Video Wallpaper\" from the list", Toast.LENGTH_LONG).show()
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(this, "Your phone has no live wallpaper picker", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val REQ_PICK = 42
    }
}
