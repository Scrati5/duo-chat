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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.io.ByteArrayOutputStream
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
    /** Bumped whenever a photo lands on this phone, so the UI reloads images. */
    private val _photos = MutableStateFlow(0)
    val photos: StateFlow<Int> = _photos.asStateFlow()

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

    // ---------------------------------------------------------------- photos

    private const val NEED_EVERY_MS = 5 * 60_000L
    private const val CHUNK = 1900
    private val uploadedAt = mutableMapOf<String, Long>()
    private val chunks = mutableMapOf<String, Array<String?>>()

    private fun photosDir() = File(app.filesDir, "photos").also { it.mkdirs() }
    fun photoFile(id: String) = File(photosDir(), "$id.jpg")
    fun hasPhoto(id: String?) = id != null && photoFile(id).exists()

    /** Stores already-compressed JPEG bytes and returns their id (a hash of the bytes). */
    fun savePhoto(bytes: ByteArray): String {
        val id = LinkCode.hashId(bytes)
        val f = photoFile(id)
        if (!f.exists()) { val tmp = File(photosDir(), "$id.tmp"); tmp.writeBytes(bytes); tmp.renameTo(f) }
        _photos.value++
        return id
    }

    fun missingPhotos(): List<String> { val r = _role.value ?: return emptyList(); return _board.value.photosNeeded(r).filter { !hasPhoto(it) } }

    private fun uploadPhoto(c: LinkCode, id: String) {
        val f = photoFile(id)
        if (!f.exists()) return
        synchronized(uploadedAt) { if (now() - (uploadedAt[id] ?: 0L) < 60_000L) return; uploadedAt[id] = now() }
        val bytes = f.readBytes()
        val msg = c.seal(JSONObject().put("f", device).put("t", "img").put("id", id).toString())
        try {
            Relay.publishFile(c.topic, c.sealBytes(bytes), msg)
            Log.i(TAG, "photo $id uploaded (${bytes.size} B)")
        } catch (e: AttachmentRefused) {
            Log.w(TAG, "attachments refused (${e.message}), sending $id in chunks")
            val parts = java.util.Base64.getEncoder().encodeToString(bytes).chunked(CHUNK * 4 / 3)
            parts.forEachIndexed { i, p -> enqueueRaw(c, JSONObject().put("t", "c").put("id", id).put("i", i).put("n", parts.size).put("b", p)) }
        } catch (e: Exception) {
            synchronized(uploadedAt) { uploadedAt.remove(id) }
            Log.w(TAG, "photo upload failed: ${e.message}")
        }
    }

    private fun maybeAskForPhotos(c: LinkCode, force: Boolean = false) {
        val miss = missingPhotos()
        if (miss.isEmpty()) return
        if (!force && now() - prefs.getLong("lastNeed", 0) < NEED_EVERY_MS) return
        prefs.edit().putLong("lastNeed", now()).apply()
        enqueueRaw(c, JSONObject().put("t", "need").put("ids", JSONArray(miss.take(20))))
    }

    private fun gotPhoto(id: String, bytes: ByteArray) {
        if (LinkCode.hashId(bytes) != id) { Log.w(TAG, "photo $id failed its checksum"); return }
        savePhoto(bytes)
    }

    /** Shrinks a picked photo to at most 1280 px and JPEG-compresses it. */
    fun compress(bmp: Bitmap): ByteArray {
        val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val b = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    }

    fun loadPhoto(id: String, maxSide: Int): Bitmap? {
        val f = photoFile(id)
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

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

    private fun enqueueRaw(c: LinkCode, j: JSONObject) {
        synchronized(outbox) { outbox.add(c.seal(j.put("f", device).toString())); saveOutbox() }
        scope.launch { flush() }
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
    fun saveItem(existing: Item?, name: String, desc: String, price: Int, emoji: String, stock: Int?, secret: Boolean = false, photoId: String? = null) = scope.launch {
        val i = existing?.copy(name = name, desc = desc, price = price, emoji = emoji, stock = stock, secret = secret, photoId = photoId, updatedMs = now())
            ?: Item(newId(), name, desc, price, emoji, stock, now(), secret = secret, photoId = photoId)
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
            if (i.secret) Purchase(newId(), i.id, i.name, i.emoji, i.price, BuyStatus.DELIVERED, now(), now(), secret = true, photoId = i.photoId)
            else Purchase(newId(), i.id, i.name, i.emoji, i.price, BuyStatus.PENDING, now())
        }
        apply(Board(purchases = mapOf(p.id to p)))
        if (p.secret) linkCode?.let { c -> maybeAskForPhotos(c, force = true) }
        else if (isDemo) scope.launch { delay(9_000); deliver(_board.value.purchases[p.id] ?: p) }
        return true
    }

    /** Earner unwraps a secret gift. */
    fun openGift(p: Purchase) = scope.launch {
        if (p.openedMs != null) return@launch
        apply(Board(purchases = mapOf(p.id to p.copy(openedMs = now()))))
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
        when (env.optString("t")) {
            "img" -> {
                val id = env.optString("id")
                if (hasPhoto(id)) return
                val raw = msg.attachmentUrl?.let { Relay.download(it) } ?: return // expired: we'll ask again
                c.openBytes(raw)?.let { gotPhoto(id, it) }
            }
            "c" -> {
                val id = env.optString("id"); val n = env.optInt("n"); val i = env.optInt("i")
                if (hasPhoto(id) || n <= 0 || n > 3000 || i !in 0 until n) return
                val parts = synchronized(chunks) { chunks.getOrPut(id) { arrayOfNulls(n) } }
                if (parts.size != n) return
                parts[i] = env.optString("b")
                if (parts.all { it != null }) {
                    synchronized(chunks) { chunks.remove(id) }
                    runCatching { gotPhoto(id, java.util.Base64.getDecoder().decode(parts.joinToString(""))) }
                }
            }
            "need" -> {
                val ids = env.optJSONArray("ids") ?: return
                val mine = _board.value
                // Only hand out photos the partner is entitled to: a secret item's photo only once it's been bought.
                val allowed = mine.gifts.mapNotNull { it.photoId }.toSet()
                for (k in 0 until ids.length()) ids.getString(k).takeIf { it in allowed }?.let { uploadPhoto(c, it) }
            }
            else -> {
                val partial = try { Board.fromJson(env.getJSONObject("d")) } catch (e: Exception) { return }
                lock.withLock { val merged = _board.value.merge(partial); _board.value = merged; save(merged) }
                if (env.optBoolean("h")) sendSnapshot(c) // partner just (re)joined: give them everything
                maybeAskForPhotos(c)
            }
        }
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
                    maybeAskForPhotos(c, force = true)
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
        maybeAskForPhotos(c)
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

    /** A stand-in "photo" for the demo: a gradient card with a big emoji and a caption. */
    private fun demoPhoto(emoji: String, caption: String, c1: Int, c2: Int): String {
        val w = 900; val h = 1200
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 420f }
        cv.drawText(emoji, w / 2f, h * 0.55f, p)
        p.textSize = 80f; p.color = android.graphics.Color.WHITE; p.isFakeBoldText = true
        cv.drawText(caption, w / 2f, h * 0.8f, p)
        return savePhoto(compress(bmp))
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
            Item(newId(), "Beach day this weekend!", "Something you'll love 💝", 25, "🎁", 1, n - 55 * h, secret = true,
                photoId = demoPhoto("🏖️", "Beach day!", 0xFF38BDF8.toInt(), 0xFFFDE68A.toInt())),
        )
        val giftPhoto = demoPhoto("🍕", "Pizza night, you pick", 0xFFF97316.toInt(), 0xFFDB2777.toInt())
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
            Purchase(newId(), "gone", "Pizza night, you pick", "🎁", 20, BuyStatus.DELIVERED, n - 30 * 60_000L, n - 30 * 60_000L, secret = true, photoId = giftPhoto),
        ).associateBy { it.id }
        val partner = if (role == Role.BOSS) "Jamie" else "Mom"
        val s = Shared(
            bossName = if (role == Role.BOSS) name.ifBlank { "Sam" } else partner, earnerName = if (role == Role.EARNER) name.ifBlank { "Sam" } else partner,
            bossNameU = n, earnerNameU = n,
        )
        return Board(tk, claims, items.associateBy { it.id }, purchases, mapOf(adj.id to adj), s)
    }
}
