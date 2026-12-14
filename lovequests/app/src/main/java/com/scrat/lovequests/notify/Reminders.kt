package com.scrat.lovequests.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.scrat.lovequests.MainActivity
import com.scrat.lovequests.R
import com.scrat.lovequests.Repo
import com.scrat.lovequests.data.Flower
import com.scrat.lovequests.data.PhaseTips
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

object Reminders {
    const val CH_DAILY = "daily_quests"
    const val CH_CYCLE = "cycle"
    const val CH_DATES = "dates"
    const val CH_PARTNER = "partner"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_DAILY, "Daily quests", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Your new quests each morning and an evening nudge"
        })
        nm.createNotificationChannel(NotificationChannel(CH_CYCLE, "Cycle heads-ups", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Reminders before her predicted period and phase changes"
        })
        nm.createNotificationChannel(NotificationChannel(CH_DATES, "Important dates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Birthday and anniversary reminders"
        })
        nm.createNotificationChannel(NotificationChannel(CH_PARTNER, "Partner progress", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "When your linked partner completes quests"
        })
    }

    private fun delayUntil(minutes: Int): Long {
        val now = LocalDateTime.now()
        var at = LocalDate.now().atTime(LocalTime.of(minutes / 60, minutes % 60))
        if (!at.isAfter(now.plusSeconds(30))) at = at.plusDays(1)
        return ChronoUnit.MILLIS.between(now, at)
    }

    /** (Re)schedules the morning and evening workers based on settings. */
    fun schedule(ctx: Context, fromKind: String? = null) {
        val s = Repo.state.value.settings
        val wm = WorkManager.getInstance(ctx)
        if (!s.notificationsOn) {
            wm.cancelUniqueWork("morning"); wm.cancelUniqueWork("evening"); return
        }
        fun enqueue(name: String, minutes: Int) {
            val req = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delayUntil(minutes), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("kind" to name))
                .build()
            // A worker re-queues itself by appending (replacing would cancel the running job);
            // it leaves the other reminder alone.
            val policy = when (fromKind) {
                null -> ExistingWorkPolicy.REPLACE
                name -> ExistingWorkPolicy.APPEND_OR_REPLACE
                else -> ExistingWorkPolicy.KEEP
            }
            wm.enqueueUniqueWork(name, policy, req)
        }
        enqueue("morning", s.morningMinutes)
        if (s.eveningOn) enqueue("evening", s.eveningMinutes) else wm.cancelUniqueWork("evening")
        Log.i("LQTEST", "scheduled morning=${s.morningMinutes} evening=${if (s.eveningOn) s.eveningMinutes else -1}")
    }

    fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun post(ctx: Context, id: Int, channel: String, title: String, text: String, tab: String = "today") {
        if (!canPost(ctx)) return
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("tab", tab)
        }
        val pi = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_flower)
            .setColor(0xFFE8506E.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
    }

    fun morning(ctx: Context) {
        val plan = Repo.ensureToday()
        val lib = Repo.byId()
        val st = Repo.state.value
        val her = st.settings.herName.ifBlank { "her" }
        val lines = plan.items.mapNotNull { lib[it.questId] }.joinToString("\n") { "${it.category.emoji} ${it.title}" }
        post(ctx, 1, CH_DAILY, "Today's quests for $her 🌸", lines.ifBlank { "Open the app to see today's quests." })

        val t = Repo.today()
        st.cycle(t)?.let { c ->
            when {
                c.overdue -> {}
                c.daysUntilNext == 2 -> post(ctx, 2, CH_CYCLE, "Her period may start in ~2 days 🌙",
                    "Good time to stock her favorite snacks and period products, and bring extra patience and reassurance.", "cycle")
                c.daysUntilNext == 0 -> post(ctx, 2, CH_CYCLE, "Her period is predicted to start today 🩸",
                    "Heating pad, tea, comfort food, and take some chores off her plate. Log it in the app when it starts.", "cycle")
                c.cycleDay == c.periodLength + 1 -> post(ctx, 2, CH_CYCLE, "New phase: ${PhaseTips.of(c.phase).title} 🌱",
                    PhaseTips.of(c.phase).summary, "cycle")
                c.cycleDay == c.ovulationDay - 1 -> post(ctx, 2, CH_CYCLE, "New phase: Ovulation ☀️",
                    PhaseTips.of(c.phase).summary, "cycle")
                c.cycleDay == c.ovulationDay + 2 -> post(ctx, 2, CH_CYCLE, "New phase: Luteal 🍂",
                    PhaseTips.of(c.phase).summary, "cycle")
            }
        }
        dateReminders(ctx, st.notes["birthday"], "her birthday", 10)
        dateReminders(ctx, st.notes["anniversary"], "your anniversary", 11)
    }

    private fun dateReminders(ctx: Context, iso: String?, label: String, id: Int) {
        val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return
        val today = LocalDate.now()
        var next = d.withYear(today.year)
        if (next.isBefore(today)) next = next.plusYears(1)
        when (ChronoUnit.DAYS.between(today, next)) {
            0L -> post(ctx, id, CH_DATES, "Today is $label! 🎉", "Make it special. Say it first thing in the morning.", "her")
            1L -> post(ctx, id, CH_DATES, "Tomorrow is $label", "Card, gift and plans ready? Last chance to sort it out.", "her")
            7L -> post(ctx, id, CH_DATES, "$label is in one week".replaceFirstChar { it.uppercase() }, "Time to plan something and order a gift.", "her")
        }
    }

    fun evening(ctx: Context) {
        val st = Repo.state.value
        val p = st.days[Repo.today()] ?: return
        val left = p.core.count { !it.done }
        if (left == 0) return
        val h = Flower.health(st, Repo.today())
        val msg = if (h < 0.4f) "Your flower is wilting 🥀 $left quest${if (left > 1) "s" else ""} left today. Even one helps."
        else "Your flower is thirsty 💧 $left quest${if (left > 1) "s" else ""} left today."
        post(ctx, 3, CH_DAILY, "Still time today", msg)
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Repo.init(applicationContext)
        Reminders.channels(applicationContext)
        val s = Repo.state.value.settings
        if (s.notificationsOn && s.onboarded && !s.viewer) {
            when (inputData.getString("kind")) {
                "morning" -> Reminders.morning(applicationContext)
                "evening" -> Reminders.evening(applicationContext)
            }
        }
        Reminders.schedule(applicationContext, inputData.getString("kind"))
        return Result.success()
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Repo.init(applicationContext)
        Reminders.channels(applicationContext)
        if (Repo.state.value.settings.onboarded && !Repo.state.value.settings.viewer) Repo.ensureToday()
        com.scrat.lovequests.Sync.pollOnce()
        return Result.success()
    }
}
