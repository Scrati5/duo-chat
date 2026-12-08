package com.scrat.pricescout

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Re-checks watched items twice a day: builds their price history and pings on real drops. */
class WatchWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val engine = Engine(applicationContext)
        val watches = engine.db.watches()
        for (w in watches) {
            val q = Query(w.q, upc = w.upc, asin = w.asin)
            // The AI sweep is skipped in the background to save the free search allowance.
            val results = engine.search(q).filter { it.source != "gemini" }
            val offers = engine.merge(q, results)
            engine.record(q, offers)
            val best = offers.filter { it.match >= Matching.SAME && it.confidence != Confidence.AI }.minByOrNull { it.price }
            if (best != null) {
                val prev = w.best
                val hitTarget = w.target != null && best.price <= w.target && (prev == null || prev > w.target)
                val dropped = prev != null && best.price < prev * 0.97
                if (hitTarget || dropped) notify(w, best, prev)
            }
            engine.db.updateWatch(w.id, best)
        }
        return Result.success()
    }

    private fun notify(w: HistoryDb.Watch, best: Offer, prev: Double?) {
        val ctx = applicationContext
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(ctx, w.id.toInt(),
            Intent(ctx, MainActivity::class.java).putExtra("query", w.q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = "${best.store}: ${FakeSale.money(best.price)}" + (prev?.let { " (was ${FakeSale.money(it)} when last checked)" } ?: "")
        NotificationManagerCompat.from(ctx).notify(w.id.toInt(), NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Price drop: ${w.q}")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }

    companion object {
        const val CHANNEL = "drops"
        fun ensureChannel(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Price drops", NotificationManager.IMPORTANCE_DEFAULT))
        }
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("watch", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<WatchWorker>(12, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build())
        }
    }
}
