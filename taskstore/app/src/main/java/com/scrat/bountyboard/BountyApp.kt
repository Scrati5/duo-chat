package com.scrat.bountyboard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.work.CheckWorker

class BountyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Link.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Tasks and store", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New tasks, approvals, purchases and deliveries"
            },
        )
        CheckWorker.schedule(this)
    }

    companion object { const val CHANNEL = "bounty" }
}
