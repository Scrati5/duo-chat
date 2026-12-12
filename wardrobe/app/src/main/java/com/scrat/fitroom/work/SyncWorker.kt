package com.scrat.fitroom.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.scrat.fitroom.MainActivity
import com.scrat.fitroom.data.Store
import java.util.concurrent.TimeUnit

/** Every ~15 minutes while the app is closed: catch up with the other phone and answer photo requests. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        if (Store.isDemo || MainActivity.inForeground || !Store.partnerSeen.value) return Result.success()
        return try { Store.pollOnce(); Result.success() } catch (e: Exception) { Result.retry() }
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("fit-sync", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
