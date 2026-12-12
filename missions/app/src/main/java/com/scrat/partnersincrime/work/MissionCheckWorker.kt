package com.scrat.partnersincrime.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.scrat.partnersincrime.MainActivity
import com.scrat.partnersincrime.PicApp
import com.scrat.partnersincrime.R
import com.scrat.partnersincrime.data.Crew
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.data.Role
import java.util.concurrent.TimeUnit

/**
 * Every ~15 minutes while the app is closed: catch up with the relay, keep our copy fresh there,
 * and notify about anything new from the partner.
 */
class MissionCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Crew.init(ctx)
        if (Crew.isDemo || Crew.code.value == null || MainActivity.inForeground) return Result.success()
        val role = Crew.role.value ?: return Result.success()
        val before = Crew.data.value
        return try {
            Crew.pollOnce()
            val after = Crew.data.value
            val doer = role == Role.DOER
            for (m in after.missions.values) {
                val o = before.missions[m.id]
                when {
                    o == null && m.isActive && doer -> notify(ctx, m.id.hashCode(), "New mission: ${m.title}", "+${m.love} love" + if (m.rewardText.isNotBlank()) " • ${m.rewardText}" else "")
                    o != null && o.isActive && m.status == MissionStatus.DONE && !doer -> notify(ctx, m.id.hashCode() + 1, "Mission complete: ${m.title}", "+${m.love} love on the meter")
                    o != null && o.cashInMs == null && m.cashInMs != null && !doer -> notify(ctx, m.id.hashCode() + 2, "Reward cashed in", "Time to pay up: ${m.rewardText}")
                    o != null && o.status == MissionStatus.DONE && m.status == MissionStatus.REDEEMED && doer -> notify(ctx, m.id.hashCode() + 3, "Reward delivered", m.rewardText)
                }
            }
            if (after.pendingJackpots > before.pendingJackpots) notify(ctx, 77, "Love meter full!", "Big reward: ${after.shared.jackpotReward}")
            if (after.delivered > before.delivered && doer) notify(ctx, 78, "Big reward delivered", after.shared.jackpotReward)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<MissionCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("mission-check", ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun notify(ctx: Context, id: Int, title: String, text: String) {
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(ctx, PicApp.CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_mission)
                .setContentTitle(title).setContentText(text)
                .setColor(0xFFFF4F8B.toInt())
                .setAutoCancel(true).setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
        }
    }
}
