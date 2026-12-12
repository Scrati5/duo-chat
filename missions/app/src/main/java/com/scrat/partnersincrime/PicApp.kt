package com.scrat.partnersincrime

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.scrat.partnersincrime.data.FirebaseSetup
import com.scrat.partnersincrime.work.MissionCheckWorker
import org.osmdroid.config.Configuration

class PicApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().apply {
            userAgentValue = "PartnersInCrime/${BuildConfig.VERSION_NAME} (Android)"
            osmdroidBasePath = filesDir
            osmdroidTileCache = java.io.File(cacheDir, "tiles")
            tileFileSystemCacheMaxBytes = 200L * 1024 * 1024
        }
        FirebaseSetup.initIfPossible(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Missions", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New missions and completed missions"
            },
        )
        MissionCheckWorker.schedule(this)
    }

    companion object { const val CHANNEL = "missions" }
}
