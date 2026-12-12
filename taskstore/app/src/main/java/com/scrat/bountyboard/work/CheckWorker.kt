package com.scrat.bountyboard.work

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
import com.scrat.bountyboard.BountyApp
import com.scrat.bountyboard.MainActivity
import com.scrat.bountyboard.R
import com.scrat.bountyboard.data.Board
import com.scrat.bountyboard.data.BuyStatus
import com.scrat.bountyboard.data.ClaimStatus
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.Role
import java.util.concurrent.TimeUnit

/** Every ~15 minutes while the app is closed: catch up with the relay and notify about the partner's changes. */
class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Link.init(ctx)
        if (Link.isDemo || Link.code.value == null || MainActivity.inForeground) return Result.success()
        val role = Link.role.value ?: return Result.success()
        val before = Link.board.value
        val missingBefore = Link.missingPhotos().toSet()
        return try {
            Link.pollOnce()
            val arrived = missingBefore - Link.missingPhotos().toSet()
            if (role == Role.EARNER && Link.board.value.gifts.any { it.photoId in arrived && it.openedMs == null }) notify(ctx, 90, "Your secret gift is ready 🎁", "Tap to unwrap it")
            changes(before, Link.board.value, role).forEachIndexed { i, (title, text) -> notify(ctx, 100 + i + (System.currentTimeMillis() % 10_000).toInt() * 10, title, text) }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        /** What the partner did between two Boards, as notification (title, text) pairs. */
        fun changes(a: Board, b: Board, role: Role): List<Pair<String, String>> {
            val cur = b.shared.currencyEmoji
            val out = mutableListOf<Pair<String, String>>()
            if (role == Role.EARNER) {
                b.liveTasks.filter { it.id !in a.tasks }.forEach { out += "New task: ${it.emoji} ${it.title}" to "Worth $cur ${it.reward}" }
                b.liveItems.filter { it.id !in a.items }.forEach {
                    out += (if (it.secret) "New secret reward in the store 🎁" else "New in the store: ${it.emoji} ${it.name}") to "$cur ${it.price}"
                }
                b.claims.values.filter { a.claims[it.id]?.status == ClaimStatus.PENDING }.forEach {
                    if (it.status == ClaimStatus.APPROVED) out += "Approved: ${it.title}" to "+$cur ${it.reward} in your wallet"
                    if (it.status == ClaimStatus.REJECTED) out += "Sent back: ${it.title}" to it.note.ifBlank { "Not quite done yet" }
                }
                b.purchases.values.filter { a.purchases[it.id]?.status == BuyStatus.PENDING }.forEach {
                    if (it.status == BuyStatus.DELIVERED) out += "Delivered: ${it.emoji} ${it.name}" to "Enjoy!"
                    if (it.status == BuyStatus.REFUNDED) out += "Refunded: ${it.name}" to "+$cur ${it.price} back. ${it.note}".trim()
                }
                b.adjusts.values.filter { it.id !in a.adjusts && !it.deleted }.forEach {
                    out += (if (it.amount >= 0) "Bonus! +$cur ${it.amount}" else "Deduction: $cur ${it.amount}") to it.note
                }
            } else {
                b.claims.values.filter { it.id !in a.claims }.forEach {
                    out += (if (it.status == ClaimStatus.PENDING) "Task done, approve it? ${it.emoji} ${it.title}" else "Task done: ${it.emoji} ${it.title}") to "$cur ${it.reward}"
                }
                b.purchases.values.filter { it.id !in a.purchases && it.secret }.forEach {
                    out += "Secret reward bought 🎁 ${it.name}" to "${b.nameOf(Role.EARNER)} spent $cur ${it.price}"
                }
                b.purchases.values.filter { a.purchases[it.id]?.openedMs == null && a.purchases[it.id]?.secret == true && it.openedMs != null }.forEach {
                    out += "Gift opened: ${it.name}" to "${b.nameOf(Role.EARNER)} unwrapped your secret reward"
                }
                b.purchases.values.filter { it.id !in a.purchases && it.status == BuyStatus.PENDING }.forEach {
                    out += "Purchase to deliver: ${it.emoji} ${it.name}" to "${b.nameOf(Role.EARNER)} spent $cur ${it.price}"
                }
                b.purchases.values.filter { a.purchases[it.id]?.status == BuyStatus.PENDING && it.status == BuyStatus.REFUNDED }.forEach {
                    out += "Purchase cancelled: ${it.name}" to "$cur ${it.price} went back to the wallet"
                }
            }
            return out.take(6)
        }

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("bounty-check", ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun notify(ctx: Context, id: Int, title: String, text: String) {
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(ctx, BountyApp.CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_coin)
                .setContentTitle(title).setContentText(text)
                .setColor(0xFFFFC93C.toInt())
                .setAutoCancel(true).setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
        }
    }
}
