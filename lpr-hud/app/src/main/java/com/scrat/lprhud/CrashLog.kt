package com.scrat.lprhud

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves why the app last died so it can be shown (and sent to us) on the next launch. */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            try {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                file(app).writeText(
                    "JAVA CRASH ${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())} v${BuildConfigCompat.version(app)} " +
                        "thread=${th.name}\n$sw".take(6000)
                )
            } catch (_: Throwable) {}
            prev?.uncaughtException(th, e)
        }
    }

    /** Returns a description of the last abnormal exit (Java or native), once, then forgets it. */
    fun takeLast(ctx: Context): String? {
        val f = file(ctx)
        var java: String? = null
        if (f.exists()) { java = f.readText(); f.delete() }
        var native: String? = null
        if (Build.VERSION.SDK_INT >= 30) {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val prefs = ctx.getSharedPreferences("lprhud", Context.MODE_PRIVATE)
            val seen = prefs.getLong("exit_seen", 0L)
            val last = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull()
            if (last != null && last.timestamp > seen) {
                prefs.edit().putLong("exit_seen", last.timestamp).apply()
                if (last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || last.reason == ApplicationExitInfo.REASON_ANR ||
                    (last.reason == ApplicationExitInfo.REASON_CRASH && java == null)
                ) {
                    val kind = when (last.reason) {
                        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE CRASH"
                        ApplicationExitInfo.REASON_ANR -> "FROZE (ANR)"
                        else -> "CRASH"
                    }
                    var trace = ""
                    if (Build.VERSION.SDK_INT >= 31 && last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
                        trace = try {
                            last.traceInputStream?.use { s ->
                                // tombstone proto: pull the readable strings out (lib names, function names)
                                String(s.readBytes(), Charsets.ISO_8859_1)
                                    .split(Regex("[^\\x20-\\x7e]+")).filter { it.length > 6 }
                                    .filter { it.contains(".so") || it.contains("signal") || it.contains("SIG") || it.contains("mediapipe") || it.contains("Abort") }
                                    .distinct().take(25).joinToString("\n")
                            } ?: ""
                        } catch (_: Throwable) { "" }
                    }
                    native = "$kind ${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(last.timestamp))}: ${last.description ?: ""}\n$trace"
                }
            }
        }
        return java ?: native
    }
}

object BuildConfigCompat {
    fun version(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (_: Throwable) { "?" }
}
