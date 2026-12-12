package com.scrat.bountyboard.data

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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The two linked phones: local Board on disk plus sync through the relay. No accounts: a 16-character code links them.
 * Every message is a partial Board that merges in any order, and phones re-send everything now and then because the
 * free relay only keeps messages for about 12 hours.
 */
object Link {
    private const val TAG = "BNTYSYNC"
    private const val SNAPSHOT_EVERY_MS = 4 * 3_600_000L
    private const val MAX_SEALED = 3600 // ntfy message limit is 4096 bytes

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("link", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _role = MutableStateFlow<Role?>(null)
    val role: StateFlow<Role?> = _role.asStateFlow()
    private val _code = MutableStateFlow<String?>(null)
    val code: StateFlow<String?> = _code.asStateFlow()
    private val _board = MutableStateFlow(Board())
    val board: StateFlow<Board> = _board.asStateFlow()
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()
    private val _partnerSeen = MutableStateFlow(false)
    val partnerSeen: StateFlow<Boolean> = _partnerSeen.asStateFlow()

    val isDemo get() = prefs.getBoolean("demo", false)
    val myName get() = prefs.getString("name", "") ?: ""
    private val device by lazy { prefs.getString("device", null) ?: UUID.randomUUID().toString().take(8).also { prefs.edit().putString("device", it).apply() } }
    private val linkCode get() = _code.value?.takeIf { !isDemo }?.let { LinkCode.parse(it) }

    private var outbox = mutableListOf<String>()
    private var syncJob: Job? = null

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        _role.value = Role.of(prefs.getString("role", null))
        _code.value = prefs.getString("code", null)
        _partnerSeen.value = prefs.getBoolean("partnerSeen", false)
        _board.value = load()
        outbox = loadOutbox()
    }

    private fun dataFile() = File(app.filesDir, if (isDemo) "board-demo.json" else "board.json")
    private fun load(): Board = try { Board.fromJson(JSONObject(dataFile().readText())) } catch (e: Exception) { Board() }
    private fun save(b: Board) { runCatching { dataFile().writeText(b.toJson().toString()) } }
    private fun loadOutbox() = try {
        val a = JSONArray(File(app.filesDir, "outbox.json").readText()); MutableList(a.length()) { a.getString(it) }
    } catch (e: Exception) { mutableListOf() }
    private fun saveOutbox() { runCatching { File(app.filesDir, "outbox.json").writeText(JSONArray(outbox).toString()) } }

    // ---------------------------------------------------------------- setup

    fun choose(role: Role, name: String) {
        prefs.edit().putString("role", role.key).putString("name", name.trim()).putBoolean("demo", false).apply()
        _role.value = role
        if (_code.value != null) announce()
    }

    fun createLink(): String {
        val c = LinkCode.generate()
        start(c)
        return c.code
    }

    fun join(input: String): Boolean {
        val c = LinkCode.parse(input) ?: return false
        start(c)
        return true
    }

    private fun start(c: LinkCode) {
        prefs.edit().putBoolean("demo", false).putString("code", c.code).remove("lastId").putBoolean("partnerSeen", false).apply()
        _partnerSeen.value = false
        _board.value = load()
        _code.value = c.code
        announce()
    }

    /** Back to the start screen. Wipes this phone's copy (the partner keeps theirs). */
    fun unlink() {
        syncJob?.cancel(); syncJob = null
        File(app.filesDir, "board.json").delete()
        prefs.edit().remove("code").remove("lastId").remove("role").putBoolean("demo", false).putBoolean("partnerSeen", false).apply()
        synchronized(outbox) { outbox.clear(); saveOutbox() }
        _board.value = Board(); _code.value = null; _role.value = null; _partnerSeen.value = false
    }

    /** Swap sides without unlinking (keeps all records). */
    fun switchSide() {
        val r = _role.value ?: return
        prefs.edit().putString("role", r.other.key).apply()
        _role.value = r.other
        announce()
    }

    fun rename(name: String) {
        prefs.edit().putString("name", name.trim()).apply()
        announce()
    }

    private fun announce() {
        val r = _role.value ?: return
        val now = System.currentTimeMillis()
        val s = _board.value.shared.let { if (r == Role.EARNER) it.copy(earnerName = myName, earnerNameU = now) else it.copy(bossName = myName, bossNameU = now) }
        scope.launch { apply(Board(shared = s), hello = true) }
    }

    // ---------------------------------------------------------------- changes

    private suspend fun apply(partial: Board, hello: Boolean = false) {
        lock.withLock {
            val merged = _board.value.merge(partial)
            _board.value = merged; save(merged)
        }
        if (isDemo) return
        val c = linkCode ?: return
        enqueue(c, partial, hello)
    }

    private fun envelope(partial: Board, hello: Boolean) = JSONObject().put("f", device).put("d", partial.toJson()).apply { if (hello) put("h", true) }.toString()

    private fun enqueue(c: LinkCode, partial: Board, hello: Boolean) {
        synchronized(outbox) { outbox.add(c.seal(envelope(partial, hello))); saveOutbox() }
        scope.launch { flush() }
    }

    private val flushLock = Mutex()
    private suspend fun flush() = flushLock.withLock {
        val c = linkCode ?: return@withLock
        while (true) {
            val next = synchronized(outbox) { outbox.firstOrNull() } ?: return@withLock
            try { Relay.publish(c.topic, next) } catch (e: Exception) { Log.w(TAG, "publish failed: ${e.message}"); return@withLock }
            synchronized(outbox) { outbox.remove(next); saveOutbox() }
        }
    }

    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(12)
    private fun now() = System.currentTimeMillis()

    // Boss: tasks
    fun saveTask(existing: Task?, title: String, notes: String, reward: Int, emoji: String, repeatable: Boolean, autoApprove: Boolean) = scope.launch {
        val t = existing?.copy(title = title, notes = notes, reward = reward, emoji = emoji, repeatable = repeatable, autoApprove = autoApprove, updatedMs = now())
            ?: Task(newId(), title, notes, reward, emoji, repeatable, autoApprove, now())
        apply(Board(tasks = mapOf(t.id to t)))
        if (isDemo && existing == null && _role.value == Role.BOSS) {
            delay(8_000); claim(t.id, fromDemoPartner = true)
        }
    }

    fun deleteTask(t: Task) = scope.launch { apply(Board(tasks = mapOf(t.id to t.copy(deleted = true, updatedMs = now())))) }

    fun approve(c: Claim) = scope.launch {
        apply(Board(claims = mapOf(c.id to c.copy(status = ClaimStatus.APPROVED, decidedMs = now(), updatedMs = now()))))
    }

    fun reject(c: Claim, note: String) = scope.launch {
        apply(Board(claims = mapOf(c.id to c.copy(status = ClaimStatus.REJECTED, decidedMs = now(), note = note.trim(), updatedMs = now()))))
    }

    // Earner: tasks
    fun claim(taskId: String, fromDemoPartner: Boolean = false) = scope.launch {
        val b = _board.value
        val t = b.tasks[taskId] ?: return@launch
        if (!b.canClaim(t)) return@launch
        val auto = t.autoApprove
        val c = Claim(newId(), t.id, t.title, t.emoji, t.reward, if (auto) ClaimStatus.APPROVED else ClaimStatus.PENDING, now(), if (auto) now() else null)
        apply(Board(claims = mapOf(c.id to c)))
        if (isDemo && !auto && !fromDemoPartner && _role.value == Role.EARNER) { delay(7_000); approve(_board.value.claims[c.id] ?: c) }
    }

    // Boss: store
    fun saveItem(existing: Item?, name: String, desc: String, price: Int, emoji: String, stock: Int?) = scope.launch {
        val i = existing?.copy(name = name, desc = desc, price = price, emoji = emoji, stock = stock, updatedMs = now())
            ?: Item(newId(), name, desc, price, emoji, stock, now())
        apply(Board(items = mapOf(i.id to i)))
    }

    fun deleteItem(i: Item) = scope.launch { apply(Board(items = mapOf(i.id to i.copy(deleted = true, updatedMs = now())))) }

    fun deliver(p: Purchase) = scope.launch {
        apply(Board(purchases = mapOf(p.id to p.copy(status = BuyStatus.DELIVERED, doneMs = now(), updatedMs = now()))))
    }

    fun refund(p: Purchase, note: String) = scope.launch {
        apply(Board(purchases = mapOf(p.id to p.copy(status = BuyStatus.REFUNDED, doneMs = now(), note = note.trim(), updatedMs = now()))))
    }

    // Earner: store
    /** Returns false (and buys nothing) if the wallet can't cover it or it's sold out. */
    suspend fun buy(itemId: String): Boolean {
        val p = lock.withLock {
            val b = _board.value
            val i = b.items[itemId]?.takeIf { !it.deleted } ?: return false
            if (!b.canAfford(i) || !b.inStock(i)) return false
            Purchase(newId(), i.id, i.name, i.emoji, i.price, BuyStatus.PENDING, now())
        }
        apply(Board(purchases = mapOf(p.id to p)))
        if (isDemo) scope.launch { delay(9_000); deliver(_board.value.purchases[p.id] ?: p) }
        return true
    }

    /** Earner changes their mind before it's delivered: money comes back. */
    fun cancelPurchase(p: Purchase) = refund(p, "Cancelled")

    // Boss: wallet
    fun adjust(amount: Int, note: String) = scope.launch {
        if (amount == 0) return@launch
        val a = Adjust(newId(), amount, note.trim(), now())
        apply(Board(adjusts = mapOf(a.id to a)))
    }

    fun undoAdjust(a: Adjust) = scope.launch { apply(Board(adjusts = mapOf(a.id to a.copy(deleted = true)))) }

    fun setCurrency(name: String, emoji: String) = scope.launch {
        apply(Board(shared = _board.value.shared.copy(currency = name.trim().ifBlank { "coins" }, currencyEmoji = emoji.ifBlank { "🪙" }, currencyU = now())))
    }

    // ---------------------------------------------------------------- receiving

    private suspend fun receive(msg: RelayMessage, c: LinkCode) {
        prefs.edit().putString("lastId", msg.id).apply()
        val plain = c.open(msg.body) ?: return
        val env = try { JSONObject(plain) } catch (e: Exception) { return }
        if (env.optString("f") == device) return
        if (!_partnerSeen.value) { _partnerSeen.value = true; prefs.edit().putBoolean("partnerSeen", true).apply() }
        val partial = try { Board.fromJson(env.getJSONObject("d")) } catch (e: Exception) { return }
        lock.withLock { val merged = _board.value.merge(partial); _board.value = merged; save(merged) }
        if (env.optBoolean("h")) sendSnapshot(c) // partner just (re)joined: give them everything
    }

    /** Re-send everything, packed so each message stays under the relay's size limit. */
    private fun sendSnapshot(c: LinkCode) {
        val chunks = mutableListOf<Board>()
        var cur: Board? = null
        for (p in _board.value.pieces()) {
            val next = cur?.merge(p) ?: p
            cur = if (cur != null && c.seal(envelope(next, false)).length > MAX_SEALED) { chunks += cur; p } else next
        }
        cur?.let { chunks += it }
        chunks.forEach { enqueue(c, it, hello = false) }
        prefs.edit().putLong("lastSnapshot", now()).apply()
        Log.i(TAG, "snapshot queued in ${chunks.size} part(s)")
    }

    private fun maybeSnapshot(c: LinkCode) {
        if (now() - prefs.getLong("lastSnapshot", 0) > SNAPSHOT_EVERY_MS) sendSnapshot(c)
    }

    /** Live connection while the app is open. */
    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            var backoff = 2_000L
            while (isActive) {
                val c = linkCode
                if (c == null) { _online.value = isDemo; delay(2_000); continue }
                try {
                    flush()
                    maybeSnapshot(c)
                    _online.value = true
                    val mine = c.code
                    Relay.stream(c.topic, prefs.getString("lastId", null) ?: "all", stop = { _code.value != mine || !isActive }) { m ->
                        runBlocking { receive(m, c) }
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
        val c = linkCode ?: return@withContext
        flush()
        Relay.poll(c.topic, prefs.getString("lastId", null) ?: "all").forEach { receive(it, c) }
        maybeSnapshot(c)
        flush()
    }

    // ---------------------------------------------------------------- demo (offline pretend partner)

    fun startDemo(role: Role, name: String) {
        prefs.edit().putString("role", role.key).putString("name", name.trim()).putBoolean("demo", true).putString("code", "DEMO").apply()
        File(app.filesDir, "board-demo.json").delete()
        _role.value = role
        _partnerSeen.value = true
        _code.value = "DEMO"
        _board.value = demoBoard(role, name.trim())
        save(_board.value)
    }

    private fun demoBoard(role: Role, name: String): Board {
        val n = now(); val h = 3_600_000L
        fun t(title: String, notes: String, r: Int, e: String, rep: Boolean = false, auto: Boolean = false, ago: Long) =
            Task(newId(), title, notes, r, e, rep, auto, n - ago)
        val tasks = listOf(
            t("Wash the dishes", "Everything in the sink, and wipe the counter.", 15, "🍽️", rep = true, ago = 2 * h),
            t("Vacuum the living room", "Under the couch too!", 25, "🧹", ago = 5 * h),
            t("Walk the dog", "At least 20 minutes.", 10, "🐕", rep = true, auto = true, ago = 26 * h),
            t("Finish homework", "Show me when it's done.", 40, "📚", ago = 3 * h),
            t("Fold the laundry", "", 20, "👕", ago = 50 * h),
            t("Take out the trash", "", 5, "🗑️", rep = true, ago = 70 * h),
        )
        val items = listOf(
            Item(newId(), "Pick the movie", "You choose what we watch tonight.", 30, "🎬", null, n - 60 * h),
            Item(newId(), "Ice cream trip", "One trip to the ice cream shop.", 60, "🍦", null, n - 60 * h),
            Item(newId(), "1 hour of gaming", "", 45, "🎮", null, n - 59 * h),
            Item(newId(), "Breakfast in bed", "Pancakes included.", 80, "🥞", 2, n - 58 * h),
            Item(newId(), "Skip a chore", "Get out of one chore, any day.", 50, "🎟️", 3, n - 57 * h),
            Item(newId(), "\$10 gift card", "Your pick of store.", 200, "💳", 1, n - 56 * h),
        )
        val tk = tasks.associateBy { it.id }
        val laundry = tasks[4]; val trash = tasks[5]; val dog = tasks[2]; val vac = tasks[1]
        val claims = listOf(
            Claim(newId(), laundry.id, laundry.title, laundry.emoji, laundry.reward, ClaimStatus.APPROVED, n - 48 * h, n - 47 * h),
            Claim(newId(), trash.id, trash.title, trash.emoji, trash.reward, ClaimStatus.APPROVED, n - 30 * h, n - 29 * h),
            Claim(newId(), dog.id, dog.title, dog.emoji, dog.reward, ClaimStatus.APPROVED, n - 20 * h, n - 20 * h),
            Claim(newId(), dog.id, dog.title, dog.emoji, dog.reward, ClaimStatus.APPROVED, n - 8 * h, n - 8 * h),
            Claim(newId(), trash.id, trash.title, trash.emoji, trash.reward, ClaimStatus.APPROVED, n - 6 * h, n - 5 * h),
            Claim(newId(), vac.id, vac.title, vac.emoji, vac.reward, ClaimStatus.PENDING, n - 40 * 60_000L),
        ).associateBy { it.id }
        val adj = Adjust(newId(), 100, "Great report card", n - 24 * h)
        val movie = items[0]
        val purchases = listOf(
            Purchase(newId(), movie.id, movie.name, movie.emoji, movie.price, BuyStatus.DELIVERED, n - 22 * h, n - 21 * h),
            Purchase(newId(), items[4].id, items[4].name, items[4].emoji, items[4].price, BuyStatus.PENDING, n - 2 * h),
        ).associateBy { it.id }
        val partner = if (role == Role.BOSS) "Jamie" else "Mom"
        val s = Shared(
            bossName = if (role == Role.BOSS) name.ifBlank { "Sam" } else partner, earnerName = if (role == Role.EARNER) name.ifBlank { "Sam" } else partner,
            bossNameU = n, earnerNameU = n,
        )
        return Board(tk, claims, items.associateBy { it.id }, purchases, mapOf(adj.id to adj), s)
    }
}
