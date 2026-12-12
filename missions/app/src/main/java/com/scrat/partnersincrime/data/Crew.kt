package com.scrat.partnersincrime.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/**
 * The two-phone "crew": local state on disk plus sync through the relay. No accounts: a pairing code links the phones.
 * Every message is a partial CrewData that merges order-independently, and phones re-send everything now and then
 * because the free relay only keeps messages for about 12 hours.
 */
object Crew {
    private const val TAG = "PICSYNC"
    private const val SNAPSHOT_EVERY_MS = 4 * 3_600_000L

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("crew", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _role = MutableStateFlow<Role?>(null)
    val role: StateFlow<Role?> = _role.asStateFlow()
    private val _code = MutableStateFlow<String?>(null)
    val code: StateFlow<String?> = _code.asStateFlow()
    private val _data = MutableStateFlow(CrewData())
    val data: StateFlow<CrewData> = _data.asStateFlow()
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()
    /** True once anything from the partner's phone has arrived. */
    private val _partnerSeen = MutableStateFlow(false)
    val partnerSeen: StateFlow<Boolean> = _partnerSeen.asStateFlow()

    val isDemo get() = prefs.getBoolean("demo", false)
    val myName get() = prefs.getString("name", "") ?: ""
    private val device by lazy { prefs.getString("device", null) ?: UUID.randomUUID().toString().take(8).also { prefs.edit().putString("device", it).apply() } }
    private val crewCode get() = _code.value?.takeIf { !isDemo }?.let { CrewCode.parse(it) }

    private var outbox = mutableListOf<String>()
    private var syncJob: Job? = null

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        _role.value = Role.of(prefs.getString("role", null))
        _code.value = prefs.getString("code", null)
        _partnerSeen.value = prefs.getBoolean("partnerSeen", false)
        _data.value = load()
        outbox = loadOutbox()
    }

    private fun dataFile() = File(app.filesDir, if (isDemo) "crew-demo.json" else "crew.json")
    private fun load(): CrewData = try { CrewData.fromJson(JSONObject(dataFile().readText())) } catch (e: Exception) { CrewData() }
    private fun save(d: CrewData) { runCatching { dataFile().writeText(d.toJson().toString()) } }
    private fun loadOutbox() = try {
        val a = JSONArray(File(app.filesDir, "outbox.json").readText()); MutableList(a.length()) { a.getString(it) }
    } catch (e: Exception) { mutableListOf() }
    private fun saveOutbox() { runCatching { File(app.filesDir, "outbox.json").writeText(JSONArray(outbox).toString()) } }

    // ---------------------------------------------------------------- setup

    fun choose(role: Role, name: String) {
        prefs.edit().putString("role", role.key).putString("name", name.trim()).apply()
        _role.value = role
    }

    /** Starts a new crew and returns its code to show the partner. */
    fun createCrew(): String {
        val c = CrewCode.generate()
        prefs.edit().putBoolean("demo", false).putString("code", c.code).remove("lastId").putBoolean("partnerSeen", false).apply()
        _partnerSeen.value = false
        _data.value = load()
        _code.value = c.code
        announce()
        return c.code
    }

    fun join(input: String): Boolean {
        val c = CrewCode.parse(input) ?: return false
        prefs.edit().putBoolean("demo", false).putString("code", c.code).remove("lastId").putBoolean("partnerSeen", false).apply()
        _partnerSeen.value = false
        _data.value = load()
        _code.value = c.code
        announce()
        return true
    }

    fun startDemo(role: Role, name: String) {
        choose(role, name)
        prefs.edit().putBoolean("demo", true).putString("code", "DEMO").apply()
        File(app.filesDir, "crew-demo.json").delete()
        demoSeeded = false
        _data.value = CrewData()
        _partnerSeen.value = true
        _code.value = "DEMO"
    }

    /** Back to the start screen. Keeps nothing from the crew on this phone. */
    fun leave() {
        syncJob?.cancel(); syncJob = null
        if (!isDemo) File(app.filesDir, "crew.json").delete()
        prefs.edit().remove("code").remove("lastId").remove("role").putBoolean("demo", false).putBoolean("partnerSeen", false).apply()
        outbox.clear(); saveOutbox()
        _data.value = CrewData(); _code.value = null; _role.value = null; _partnerSeen.value = false
    }

    private fun announce() {
        val r = _role.value ?: return
        val now = System.currentTimeMillis()
        val s = if (r == Role.DOER) Shared(doerName = myName, namesUpdatedDoer = now) else Shared(giverName = myName, namesUpdatedGiver = now)
        scope.launch { apply(CrewData(shared = s), hello = true) }
    }

    // ---------------------------------------------------------------- changes

    private suspend fun apply(partial: CrewData, hello: Boolean = false) {
        lock.withLock {
            val merged = _data.value.merge(partial)
            _data.value = merged; save(merged)
        }
        if (isDemo) return
        val c = crewCode ?: return
        enqueue(c, partial, hello)
    }

    private fun enqueue(c: CrewCode, partial: CrewData, hello: Boolean) {
        val env = JSONObject().put("f", device).put("d", partial.toJson())
        if (hello) env.put("h", true)
        synchronized(outbox) { outbox.add(c.seal(env.toString())); saveOutbox() }
        scope.launch { flush() }
    }

    private fun flush() {
        val c = crewCode ?: return
        while (true) {
            val next = synchronized(outbox) { outbox.firstOrNull() } ?: return
            try { Relay.publish(c.topic, next) } catch (e: Exception) { Log.w(TAG, "publish failed: ${e.message}"); return }
            synchronized(outbox) { outbox.remove(next); saveOutbox() }
        }
    }

    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(12)

    private fun edit(id: String, f: (Mission) -> Mission) = scope.launch {
        val m = _data.value.missions[id] ?: return@launch
        val e = f(m).copy(updatedMs = System.currentTimeMillis())
        apply(CrewData(missions = mapOf(id to e)))
    }

    fun createMission(n: NewMission) {
        val now = System.currentTimeMillis()
        val m = Mission(
            newId(), n.title, n.briefing, Role.GIVER.key, Role.DOER.key, n.rewardCategory, n.rewardText, n.love,
            n.lat, n.lng, n.radiusM, n.mustBeThere, n.deadlineMs, MissionStatus.ACTIVE, now, null, null, null, now,
        )
        scope.launch {
            apply(CrewData(missions = mapOf(m.id to m)))
            if (isDemo) { delay(12_000); edit(m.id) { it.copy(status = MissionStatus.DONE, completedMs = System.currentTimeMillis()) } }
        }
    }

    fun complete(id: String) = edit(id) { it.copy(status = MissionStatus.DONE, completedMs = System.currentTimeMillis()) }
    fun cashIn(id: String) = edit(id) { it.copy(cashInMs = System.currentTimeMillis()) }
    fun redeem(id: String) = edit(id) { it.copy(status = MissionStatus.REDEEMED, redeemedMs = System.currentTimeMillis()) }
    fun cancel(id: String) = edit(id) { it.copy(status = MissionStatus.CANCELLED) }

    fun setJackpotReward(text: String) = scope.launch {
        apply(CrewData(shared = _data.value.shared.copy(jackpotReward = text.trim(), jackpotUpdated = System.currentTimeMillis())))
    }

    fun claimJackpot() = scope.launch {
        val d = _data.value
        if (d.pendingJackpots == 0) return@launch
        val n = d.delivered
        apply(CrewData(jackpots = mapOf(n to Jackpot(n, d.shared.jackpotReward, System.currentTimeMillis(), null))))
    }

    fun deliverJackpot() = scope.launch {
        val d = _data.value
        if (d.pendingJackpots == 0) return@launch
        val n = d.delivered
        val old = d.jackpots[n]
        apply(CrewData(jackpots = mapOf(n to Jackpot(n, d.shared.jackpotReward, old?.claimedMs, System.currentTimeMillis()))))
    }

    // ---------------------------------------------------------------- receiving

    private suspend fun receive(msg: RelayMessage, c: CrewCode) {
        prefs.edit().putString("lastId", msg.id).apply()
        val plain = c.open(msg.body) ?: return
        val env = try { JSONObject(plain) } catch (e: Exception) { return }
        if (env.optString("f") == device) return
        if (!_partnerSeen.value) { _partnerSeen.value = true; prefs.edit().putBoolean("partnerSeen", true).apply() }
        val partial = CrewData.fromJson(env.getJSONObject("d"))
        lock.withLock { val merged = _data.value.merge(partial); _data.value = merged; save(merged) }
        if (env.optBoolean("h")) sendSnapshot(c) // partner just (re)joined: give them everything
    }

    /** Re-send everything, split so each message stays under the relay's 4 KB limit. */
    private fun sendSnapshot(c: CrewCode) {
        val d = _data.value
        val chunks = mutableListOf<CrewData>()
        var cur = CrewData(jackpots = d.jackpots, shared = d.shared)
        for (m in d.missions.values.sortedBy { it.createdMs }) {
            val next = cur.copy(missions = cur.missions + (m.id to m))
            if (c.seal(JSONObject().put("f", device).put("d", next.toJson()).toString()).length > 3600 && cur.missions.isNotEmpty()) {
                chunks += cur; cur = CrewData(missions = mapOf(m.id to m))
            } else cur = next
        }
        chunks += cur
        chunks.forEach { enqueue(c, it, hello = false) }
        prefs.edit().putLong("lastSnapshot", System.currentTimeMillis()).apply()
        Log.i(TAG, "snapshot queued in ${chunks.size} part(s)")
    }

    private fun maybeSnapshot(c: CrewCode) {
        if (System.currentTimeMillis() - prefs.getLong("lastSnapshot", 0) > SNAPSHOT_EVERY_MS) sendSnapshot(c)
    }

    /** Live connection while the app is open. */
    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            var backoff = 2_000L
            while (isActive) {
                val c = crewCode
                if (c == null) { _online.value = false; delay(2_000); continue }
                try {
                    flush()
                    maybeSnapshot(c)
                    _online.value = true
                    val myCode = c.code
                    Relay.stream(c.topic, prefs.getString("lastId", null) ?: "all", stop = { _code.value != myCode || !isActive }) { m ->
                        kotlinx.coroutines.runBlocking { receive(m, c) }
                        backoff = 2_000L
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "stream: ${e.message}")
                }
                _online.value = false
                delay(backoff); backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        }
    }

    fun stopSync() { syncJob?.cancel(); syncJob = null; _online.value = false }

    /** One catch-up round for the background worker. */
    suspend fun pollOnce() = withContext(Dispatchers.IO) {
        val c = crewCode ?: return@withContext
        flush()
        Relay.poll(c.topic, prefs.getString("lastId", null) ?: "all").forEach { receive(it, c) }
        maybeSnapshot(c)
        flush()
    }

    // ---------------------------------------------------------------- demo partner

    private var demoSeeded = false

    fun demoSeed(lat: Double, lng: Double) {
        if (!isDemo || demoSeeded) return
        demoSeeded = true
        fun off(m: Double, deg: Double): Pair<Double, Double> {
            val r = Math.toRadians(deg)
            return lat + (m * cos(r)) / 111_320.0 to lng + (m * sin(r)) / (111_320.0 * cos(Math.toRadians(lat)))
        }
        val now = System.currentTimeMillis()
        fun m(t: String, b: String, cat: RewardCategory, rw: String, love: Int, p: Pair<Double, Double>?, rad: Int, must: Boolean, ago: Long, st: String = MissionStatus.ACTIVE) =
            Mission(newId(), t, b, Role.GIVER.key, Role.DOER.key, cat, rw, love, p?.first, p?.second, rad, must, null, st, now - ago,
                if (st != MissionStatus.ACTIVE) now - ago / 2 else null, null, null, now - ago)
        val list = listOf(
            m("Coffee Run", "Grab my usual from the cafe on the corner and bring it back warm. No witnesses.", RewardCategory.AFFECTION, "Back massage (15 min)", 25, off(350.0, 40.0), 60, true, 600_000),
            m("The Laundry Job", "Two loads. Fold everything. Socks must be paired. This is not a drill.", RewardCategory.TIME, "Movie night, your pick", 40, null, 0, false, 3_600_000),
            m("Flower Drop", "Pick up a bouquet at the market and hide it somewhere I'll find it tonight.", RewardCategory.CHORES, "I cook dinner", 50, off(900.0, 200.0), 120, true, 7_200_000),
            m("Sunset Recon", "Find us a new spot to watch the sunset.", RewardCategory.TREAT, "Dessert of your choice", 30, off(1600.0, 300.0), 150, false, 9_000_000),
            m("Trash Duty", "Take the bins out before the truck comes.", RewardCategory.AFFECTION, "10 kisses", 70, null, 0, false, 86_400_000, MissionStatus.DONE),
        )
        val partnerName = if (_role.value == Role.DOER) "Alex" else "Jordan"
        val s = Shared("Weekend getaway", now, if (_role.value == Role.GIVER) partnerName else myName,
            if (_role.value == Role.DOER) partnerName else myName, now, now)
        scope.launch { apply(CrewData(missions = if (_role.value == Role.DOER) list.associateBy { it.id } else list.filter { it.title == "Trash Duty" }.associateBy { it.id }, shared = s)) }
    }
}
