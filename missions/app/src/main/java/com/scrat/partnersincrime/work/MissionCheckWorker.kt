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
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.scrat.partnersincrime.MainActivity
import com.scrat.partnersincrime.PicApp
import com.scrat.partnersincrime.R
import com.scrat.partnersincrime.data.FirebaseSetup
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.data.toMission
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * No push server (that needs the paid Firebase plan), so this checks every ~15 minutes while the app is closed
 * and posts a local notification for new missions, completions and cash-ins.
 */
class MissionCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!FirebaseSetup.initIfPossible(ctx)) return Result.success()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()
        val prefs = ctx.getSharedPreferences("worker", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val since = prefs.getLong("lastCheck", now - TimeUnit.MINUTES.toMillis(20))
        if (MainActivity.inForeground) { prefs.edit().putLong("lastCheck", now).apply(); return Result.success() }
        return try {
            val db = FirebaseFirestore.getInstance()
            val couple = db.collection("couples").whereArrayContains("participants", uid).limit(1).get().await()
                .documents.firstOrNull() ?: return Result.success()
            val col = couple.reference.collection("missions")
            val ts = Timestamp(Date(since))
            val created = col.whereGreaterThan("createdAt", ts).get().await().documents.mapNotNull { it.toMission() }
            val done = col.whereGreaterThan("completedAt", ts).get().await().documents.mapNotNull { it.toMission() }
            val cashed = col.whereGreaterThan("cashInAt", ts).get().await().documents.mapNotNull { it.toMission() }
            created.filter { it.assigneeUid == uid && it.isActive }.forEach {
                notify(ctx, it.id.hashCode(), "New mission: ${it.title}", "Reward: ${it.rewardText}")
            }
            done.filter { it.creatorUid == uid && it.status == MissionStatus.DONE }.forEach {
                notify(ctx, it.id.hashCode() + 1, "Mission complete: ${it.title}", "You owe: ${it.rewardText}")
            }
            cashed.filter { it.creatorUid == uid && it.status == MissionStatus.DONE }.forEach {
                notify(ctx, it.id.hashCode() + 2, "Reward cashed in", "Time to pay up: ${it.rewardText}")
            }
            prefs.edit().putLong("lastCheck", now).apply()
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
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("mission-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun notify(ctx: Context, id: Int, title: String, text: String) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                android.os.Build.VERSION.SDK_INT >= 33
            ) return
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(ctx, PicApp.CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_mission)
                .setContentTitle(title).setContentText(text)
                .setColor(0xFFFFC93C.toInt())
                .setAutoCancel(true).setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
        }
    }
}
