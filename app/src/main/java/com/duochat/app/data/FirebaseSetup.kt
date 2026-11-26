package com.duochat.app.data

import android.content.Context
import android.util.Base64
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.json.JSONObject

data class FirebaseConfig(val apiKey: String, val appId: String, val projectId: String) {
    fun toOptions(): FirebaseOptions = FirebaseOptions.Builder()
        .setApiKey(apiKey)
        .setApplicationId(appId)
        .setProjectId(projectId)
        .build()

    /** Short code the first person can send to the second so both apps talk to the same backend. */
    fun toShareCode(): String {
        val json = JSONObject().put("k", apiKey).put("a", appId).put("p", projectId).toString()
        return PREFIX + Base64.encodeToString(json.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
    }

    companion object {
        const val PREFIX = "duo1:"
    }
}

/**
 * Firebase can come from a google-services.json baked in at build time, or from a setup code /
 * pasted google-services.json entered on first launch (stored locally).
 */
object FirebaseSetup {
    private const val PREFS = "firebase_setup"

    fun isReady(ctx: Context): Boolean = FirebaseApp.getApps(ctx).isNotEmpty()

    fun initIfPossible(ctx: Context): Boolean {
        if (isReady(ctx)) return true
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val apiKey = p.getString("apiKey", null) ?: return false
        val appId = p.getString("appId", null) ?: return false
        val projectId = p.getString("projectId", null) ?: return false
        return try {
            FirebaseApp.initializeApp(ctx, FirebaseConfig(apiKey, appId, projectId).toOptions())
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Parses and applies a config. Returns an error message, or null on success. */
    fun apply(ctx: Context, input: String): String? {
        val cfg = parse(input.trim()) ?: return "That doesn't look like a Duo setup code or a google-services.json file."
        return try {
            if (!isReady(ctx)) FirebaseApp.initializeApp(ctx.applicationContext, cfg.toOptions())
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("apiKey", cfg.apiKey)
                .putString("appId", cfg.appId)
                .putString("projectId", cfg.projectId)
                .apply()
            null
        } catch (e: Exception) {
            e.message ?: "Couldn't start Firebase with that config."
        }
    }

    fun currentShareCode(ctx: Context): String? {
        if (!isReady(ctx)) return null
        val o = FirebaseApp.getInstance().options
        val projectId = o.projectId ?: return null
        return FirebaseConfig(o.apiKey, o.applicationId, projectId).toShareCode()
    }

    fun parse(input: String): FirebaseConfig? = try {
        if (input.startsWith(FirebaseConfig.PREFIX)) {
            val raw = String(Base64.decode(input.removePrefix(FirebaseConfig.PREFIX), Base64.NO_WRAP or Base64.URL_SAFE))
            val j = JSONObject(raw)
            FirebaseConfig(j.getString("k"), j.getString("a"), j.getString("p"))
        } else {
            // google-services.json
            val j = JSONObject(input)
            val projectId = j.getJSONObject("project_info").getString("project_id")
            val clients = j.getJSONArray("client")
            var chosen: JSONObject = clients.getJSONObject(0)
            for (i in 0 until clients.length()) {
                val c = clients.getJSONObject(i)
                val pkg = c.getJSONObject("client_info").optJSONObject("android_client_info")?.optString("package_name")
                if (pkg == "com.duochat.app") chosen = c
            }
            val appId = chosen.getJSONObject("client_info").getString("mobilesdk_app_id")
            val apiKey = chosen.getJSONArray("api_key").getJSONObject(0).getString("current_key")
            FirebaseConfig(apiKey, appId, projectId)
        }
    } catch (e: Exception) {
        null
    }
}
