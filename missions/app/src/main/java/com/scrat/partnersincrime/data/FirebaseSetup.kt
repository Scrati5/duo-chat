package com.scrat.partnersincrime.data

import android.content.Context
import android.util.Base64
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.scrat.partnersincrime.BuildConfig
import org.json.JSONObject

data class FirebaseConfig(val apiKey: String, val appId: String, val projectId: String, val webClientId: String = "") {
    fun toOptions(): FirebaseOptions = FirebaseOptions.Builder()
        .setApiKey(apiKey).setApplicationId(appId).setProjectId(projectId).build()

    fun toShareCode(): String {
        val json = JSONObject().put("k", apiKey).put("a", appId).put("p", projectId).put("w", webClientId).toString()
        return PREFIX + Base64.encodeToString(json.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
    }

    companion object { const val PREFIX = "pic1:" }
}

/**
 * Firebase config comes from (1) a google-services.json baked in at build time, or (2) a setup code /
 * google-services.json pasted on first launch. Duo's "duo1:" codes work too, so both apps can share one project.
 */
object FirebaseSetup {
    private const val PREFS = "firebase_setup"

    fun isReady(ctx: Context): Boolean = FirebaseApp.getApps(ctx).isNotEmpty()

    fun initIfPossible(ctx: Context): Boolean {
        if (isReady(ctx)) return true
        val cfg = if (BuildConfig.FB_API_KEY.isNotEmpty()) {
            FirebaseConfig(BuildConfig.FB_API_KEY, BuildConfig.FB_APP_ID, BuildConfig.FB_PROJECT_ID, BuildConfig.FB_WEB_CLIENT_ID)
        } else {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            FirebaseConfig(
                p.getString("apiKey", null) ?: return false,
                p.getString("appId", null) ?: return false,
                p.getString("projectId", null) ?: return false,
            )
        }
        return try {
            FirebaseApp.initializeApp(ctx.applicationContext, cfg.toOptions()); true
        } catch (e: Exception) { false }
    }

    fun apply(ctx: Context, input: String): String? {
        val cfg = parse(input.trim()) ?: return "That isn't a setup code (pic1:/duo1:) or a google-services.json."
        return try {
            if (!isReady(ctx)) FirebaseApp.initializeApp(ctx.applicationContext, cfg.toOptions())
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("apiKey", cfg.apiKey).putString("appId", cfg.appId).putString("projectId", cfg.projectId)
                .putString("webClientId", cfg.webClientId)
                .apply()
            null
        } catch (e: Exception) { e.message ?: "Couldn't start Firebase with that config." }
    }

    fun currentShareCode(ctx: Context): String? {
        if (!isReady(ctx)) return null
        val o = FirebaseApp.getInstance().options
        return FirebaseConfig(o.apiKey, o.applicationId, o.projectId ?: return null, webClientId(ctx)).toShareCode()
    }

    /** OAuth web client id for Google Sign-In: baked in, or from the pasted code/json. Empty if unknown. */
    fun webClientId(ctx: Context): String = BuildConfig.FB_WEB_CLIENT_ID.ifEmpty {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("webClientId", "") ?: ""
    }

    fun setWebClientId(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("webClientId", id.trim()).apply()
    }

    /** True when the build has a Firebase config inside it, so no setup screen is needed. */
    val baked get() = BuildConfig.FB_API_KEY.isNotEmpty()

    fun parse(input: String): FirebaseConfig? = try {
        val prefix = listOf("pic1:", "duo1:").firstOrNull { input.startsWith(it) }
        if (prefix != null) {
            val raw = String(Base64.decode(input.removePrefix(prefix), Base64.NO_WRAP or Base64.URL_SAFE))
            val j = JSONObject(raw)
            FirebaseConfig(j.getString("k"), j.getString("a"), j.getString("p"), j.optString("w", ""))
        } else {
            val j = JSONObject(input)
            val projectId = j.getJSONObject("project_info").getString("project_id")
            val clients = j.getJSONArray("client")
            var chosen: JSONObject = clients.getJSONObject(0)
            for (i in 0 until clients.length()) {
                val c = clients.getJSONObject(i)
                val pkg = c.getJSONObject("client_info").optJSONObject("android_client_info")?.optString("package_name")
                if (pkg == "com.scrat.partnersincrime") chosen = c
            }
            var web = ""
            for (i in 0 until clients.length()) {
                val oc = clients.getJSONObject(i).optJSONArray("oauth_client") ?: continue
                for (k in 0 until oc.length()) {
                    val o = oc.getJSONObject(k)
                    if (o.optInt("client_type") == 3 && web.isEmpty()) web = o.getString("client_id")
                }
            }
            FirebaseConfig(
                chosen.getJSONArray("api_key").getJSONObject(0).getString("current_key"),
                chosen.getJSONObject("client_info").getString("mobilesdk_app_id"),
                projectId, web,
            )
        }
    } catch (e: Exception) { null }

    /** Rules the user publishes once in the Firebase console. Includes Duo's rules so one project serves both apps. */
    const val RULES = """rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    function signedIn() { return request.auth != null; }
    function inPair(id) { return signedIn() && request.auth.uid in id.split('_'); }

    match /users/{uid} {
      allow read: if signedIn();
      allow create, update: if signedIn() && request.auth.uid == uid;
    }

    // Duo chat app
    match /chats/{chatId} {
      allow get, create, update: if inPair(chatId);
      allow list: if signedIn() && request.auth.uid in resource.data.participants;
      match /messages/{messageId} {
        allow read: if inPair(chatId);
        allow create: if inPair(chatId) && request.resource.data.senderId == request.auth.uid
          && request.resource.data.text is string && request.resource.data.text.size() <= 4000;
        allow delete: if inPair(chatId) && resource.data.senderId == request.auth.uid;
      }
    }

    // Partners in Crime
    match /couples/{coupleId} {
      allow get, create, update, delete: if inPair(coupleId);
      allow list: if signedIn() && request.auth.uid in resource.data.participants;
      match /missions/{missionId} {
        allow read, update: if inPair(coupleId);
        allow create: if inPair(coupleId) && request.resource.data.creatorUid == request.auth.uid;
        allow delete: if inPair(coupleId) && resource.data.creatorUid == request.auth.uid;
      }
      match /presence/{uid} {
        allow read: if inPair(coupleId);
        allow write: if inPair(coupleId) && request.auth.uid == uid;
      }
    }
  }
}
"""
}
