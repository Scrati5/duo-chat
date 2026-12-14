package com.scrat.lovequests

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.scrat.lovequests.data.*
import com.scrat.lovequests.notify.Reminders
import com.scrat.lovequests.notify.SyncWorker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Two phones that typed the same code share progress (each phone sends a small "card") and notes
 * (merged per field, newest edit wins). Encrypted through ntfy.sh; no accounts.
 */
object Sync {
    private const val TAG = "LQSYNC"
    private const val SNAPSHOT_EVERY_MS = 4 * 3_600_000L
    private const val MAX_SEALED = 3200

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("link", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendLock = Mutex()
    private var syncJob: Job? = null
    private var debounce: Job? = null

    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> get() = _online

    private val device by lazy { prefs.getString("device", null) ?: UUID.randomUUID().toString().take(8).also { prefs.edit().putString("device", it).apply() } }

    fun init(ctx: Context) { if (!::app.isInitialized) app = ctx.applicationContext }

    private fun key(): LinkKey? {
        if (Repo.demo) return null
        val c = Repo.state.value.settings.linkCode
        return if (c.isBlank()) null else LinkKey.of(c)
    }

    private fun now() = System.currentTimeMillis()

    // ------------------------------------------------------------ link / unlink

    fun link(code: String) {
        val norm = LinkKey.normalize(code)
        prefs.edit().remove("lastId").remove("cardSig").remove("lastSnapshot").putStringSet("dirtyNotes", emptySet()).apply()
        Repo.update { s ->
            // Notes typed before linking get a tiny timestamp: they fill gaps on the other phone but never overwrite real edits.
            val u = s.notesU.toMutableMap(); for (k in s.notes.keys) if ((u[k] ?: 0L) == 0L) u[k] = 1L
            s.copy(settings = s.settings.copy(linkCode = norm), partner = null, notesU = u)
        }
        schedule()
        scope.launch { hello() }
        startSync()
        Log.i("LQTEST", "linked")
    }

    fun unlink() {
        stopSync()
        prefs.edit().remove("lastId").remove("cardSig").remove("lastSnapshot").apply()
        Repo.update { s -> s.copy(settings = s.settings.copy(linkCode = ""), partner = null) }
        WorkManager.getInstance(app).cancelUniqueWork("linksync")
    }

    fun schedule() {
        if (!active()) return
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork("linksync", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    // ------------------------------------------------------------ sending

    /** Called after any local change (quest ticked, settings, etc.). */
    private fun active() = !Repo.demo && Repo.state.value.linked

    fun localChanged() {
        if (!active()) return
        debounce?.cancel()
        debounce = scope.launch { delay(2_500); flush() }
    }

    fun noteChanged(k: String) {
        if (!active()) return
        val d = prefs.getStringSet("dirtyNotes", emptySet())!!.toMutableSet().apply { add(k) }
        prefs.edit().putStringSet("dirtyNotes", d).apply()
        localChanged()
    }

    private fun card(): PartnerCard = PartnerCard.build(Repo.state.value, Repo.byId(), Repo.today(), now())

    private fun sig(c: PartnerCard) = c.copy(sentAt = 0, receivedAt = 0).toJson().toString()

    private fun envelope(t: String, hello: Boolean = false, fill: JSONObject.() -> Unit) =
        JSONObject().put("f", device).put("t", t).apply { if (hello) put("h", true) }.apply(fill).toString()

    /** Sends the card if it changed and any edited notes. */
    suspend fun flush(force: Boolean = false, hello: Boolean = false) = sendLock.withLock {
        val k = key() ?: return@withLock
        val c = card()
        val sg = sig(c)
        try {
            if (force || hello || sg != prefs.getString("cardSig", null)) {
                Relay.publish(k.topic, k.seal(envelope("p", hello) { put("c", c.toJson()) }))
                prefs.edit().putString("cardSig", sg).apply()
                Log.i(TAG, "card sent")
            }
            val dirty = if (force || hello) Repo.state.value.notes.keys else prefs.getStringSet("dirtyNotes", emptySet())!!.toSet()
            if (dirty.isNotEmpty()) {
                sendNotes(k, dirty)
                prefs.edit().putStringSet("dirtyNotes", emptySet()).apply()
            }
            if (force || hello) prefs.edit().putLong("lastSnapshot", now()).apply()
        } catch (e: Exception) {
            Log.w(TAG, "send failed: ${e.message}")
        }
    }

    private fun sendNotes(k: LinkKey, keys: Collection<String>) {
        val s = Repo.state.value
        var batch = mutableListOf<String>()
        fun send(b: List<String>) { if (b.isNotEmpty()) Relay.publish(k.topic, k.seal(envelope("n") { put("n", LinkMerge.notesJson(s, b)) })) }
        for (key in keys.filter { it in s.notes }) {
            val next = batch + key
            if (batch.isNotEmpty() && k.seal(envelope("n") { put("n", LinkMerge.notesJson(s, next)) }).length > MAX_SEALED) {
                send(batch); batch = mutableListOf(key)
            } else batch = next.toMutableList()
        }
        send(batch)
    }

    private suspend fun hello() = flush(hello = true)

    // ------------------------------------------------------------ receiving

    private suspend fun receive(m: RelayMessage, k: LinkKey) {
        prefs.edit().putString("lastId", m.id).apply()
        val env = k.open(m.body)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        if (env.optString("f") == device) return
        when (env.optString("t")) {
            "p" -> {
                val card = runCatching { PartnerCard.fromJson(env.getJSONObject("c")) }.getOrNull() ?: return
                val prev = Repo.state.value.partner
                if (prev != null && card.sentAt < prev.sentAt) return // older than what we have
                Repo.updateRemote { it.copy(partner = card.copy(receivedAt = now())) }
                Log.i("LQTEST", "partner card from ${card.name} (${card.today.count { it.done }}/${card.today.size})")
                alert(prev, card)
            }
            "n" -> {
                val incoming = runCatching { LinkMerge.parseNotes(env.getJSONObject("n")) }.getOrNull() ?: return
                Repo.updateRemote { s -> LinkMerge.mergeNotes(s, incoming) ?: s }
                Log.i("LQTEST", "notes merged coffee=${Repo.state.value.notes["coffee"]}")
            }
        }
        if (env.optBoolean("h")) flush(force = true) // partner just linked: give them everything
    }

    private fun alert(prev: PartnerCard?, card: PartnerCard) {
        val s = Repo.state.value.settings
        if (prev == null || !s.partnerAlerts || !s.notificationsOn || card.viewer) return
        if (prev.day != card.day) return
        val before = prev.today.filter { it.done }.map { it.title }.toSet()
        val newly = card.today.filter { it.done && it.title !in before }
        if (newly.isEmpty()) return
        val who = card.name.ifBlank { "Your partner" }
        val allDone = card.today.filter { !it.bonus }.all { it.done }
        Reminders.post(
            app, 20, Reminders.CH_PARTNER,
            if (allDone) "$who finished every quest today 🌸" else "$who completed a quest 💐",
            newly.joinToString("\n") { "${it.emoji} ${it.title}" }, "partner",
        )
    }

    /** CI hook: links for real, then a pretend second phone publishes a card on the same code. */
    fun selfTest(code: String) {
        Repo.settings { it.copy(onboarded = true, myName = "Alex") }
        link(code)
        scope.launch {
            delay(6_000)
            val k = key() ?: return@launch
            val fake = card().copy(name = "Tester", sentAt = now())
            Relay.publish(k.topic, k.seal(JSONObject().put("f", "selftest").put("t", "p").put("c", fake.toJson()).toString()))
            Relay.publish(k.topic, k.seal(JSONObject().put("f", "selftest").put("t", "n")
                .put("n", JSONObject().put("coffee", org.json.JSONArray().put("Synced latte").put(now()))).toString()))
            Log.i("LQTEST", "selftest partner published")
        }
    }

    // ------------------------------------------------------------ connection

    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            var backoff = 2_000L
            while (isActive) {
                val k = key()
                if (k == null) { _online.value = false; delay(3_000); continue }
                try {
                    flush(force = now() - prefs.getLong("lastSnapshot", 0) > SNAPSHOT_EVERY_MS)
                    _online.value = true
                    val code = k.code
                    Relay.stream(k.topic, prefs.getString("lastId", null) ?: "all", stop = { key()?.code != code || !isActive }) { msg ->
                        runBlocking { receive(msg, k) }
                        backoff = 2_000L
                    }
                } catch (e: Exception) { Log.w(TAG, "stream: ${e.message}") }
                _online.value = false
                delay(backoff); backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        }
    }

    fun stopSync() { syncJob?.cancel(); syncJob = null; _online.value = false }

    /** One catch-up round for the background worker. */
    suspend fun pollOnce() = withContext(Dispatchers.IO) {
        val k = key() ?: return@withContext
        runCatching { Relay.poll(k.topic, prefs.getString("lastId", null) ?: "all").forEach { receive(it, k) } }
            .onFailure { Log.w(TAG, "poll: ${it.message}") }
        flush(force = now() - prefs.getLong("lastSnapshot", 0) > SNAPSHOT_EVERY_MS)
    }
}
