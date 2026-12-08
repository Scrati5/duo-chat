package com.scrat.pricescout

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context

/** Shows why the last run died (Java or native), so a crash on the phone can be reported with a screenshot. */
object CrashLog {
    fun install(ctx: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        val f = java.io.File(ctx.filesDir, "crash.txt")
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { f.writeText("Last crash: ${e.javaClass.simpleName}: ${e.message}\n" + e.stackTrace.take(6).joinToString("\n")) } catch (_: Exception) {}
            prev?.uncaughtException(t, e)
        }
    }

    fun lastCrash(ctx: Context): String? {
        val f = java.io.File(ctx.filesDir, "crash.txt")
        if (f.exists()) { val s = f.readText(); f.delete(); return s.lineSequence().first() }
        val am = ctx.getSystemService(ActivityManager::class.java)
        val last = am.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
        val p = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE)
        if (p.getLong("seen", 0) == last.timestamp) return null
        p.edit().putLong("seen", last.timestamp).apply()
        return if (last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || last.reason == ApplicationExitInfo.REASON_ANR) "Last run ended: ${last.description ?: last.reason}" else null
    }
}
