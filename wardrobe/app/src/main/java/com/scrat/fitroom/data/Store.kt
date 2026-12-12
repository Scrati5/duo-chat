package com.scrat.fitroom.data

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
import java.util.Base64
import java.util.UUID

/**
 * Local state on disk plus two-phone sync through the relay. No accounts: this phone always has a link code
 * (shown on the main screen); typing the other phone's code links them.
 *
 * Data (avatars, garment records, outfits) travels as small encrypted text messages that merge in any order.
 * Garment photos are big, so they travel separately as encrypted ntfy file attachments (falling back to ~2 KB
 * text chunks if attachments are refused). Attachments expire after ~3 h, so a phone that is missing a photo
 * asks for it ("need") and the phone that has it uploads it again.
 */
object Store {
    private const val TAG = "FITSYNC"
    private const val SNAPSHOT_EVERY_MS = 4 * 3_600_000L
    private const val NEED_EVERY_MS = 10 * 60_000L
    private const val CHUNK = 1900

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("store", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _code = MutableStateFlow("")
    val code: StateFlow<String> = _code.asStateFlow()
    private val _data = MutableStateFlow(WardrobeData())
    val data: StateFlow<WardrobeData> = _data.asStateFlow()
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()
    private val _partnerSeen = MutableStateFlow(false)
    val partnerSeen: StateFlow<Boolean> = _partnerSeen.asStateFlow()
    /** Bumped whenever a photo arrives so the UI reloads images. */
    private val _images = MutableStateFlow(0)
    val images: StateFlow<Int> = _images.asStateFlow()
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    var isDemo = false
        private set
    private val device by lazy { prefs.getString("device", null) ?: UUID.randomUUID().toString().take(8).also { prefs.edit().putString("device", it).apply() } }
    private val link get() = if (isDemo) null else LinkCode.parse(_code.value)

    private var outbox = mutableListOf<String>()
    private var syncJob: Job? = null
    private val uploadedAt = mutableMapOf<String, Long>()
    private val chunks = mutableMapOf<String, Array<String?>>()

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        val c = prefs.getString("code", null) ?: LinkCode.generate().code.also { prefs.edit().putString("code", it).apply() }
        _code.value = c
        _partnerSeen.value = prefs.getBoolean("partnerSeen", false)
        _data.value = load()
        outbox = loadOutbox()
        imgDir().mkdirs()
    }

    // ---------------------------------------------------------------- files

    private fun dataFile() = File(app.filesDir, if (isDemo) "wardrobe-demo.json" else "wardrobe.json")
    private fun load(): WardrobeData = try { WardrobeData.fromJson(JSONObject(dataFile().readText())) } catch (e: Exception) { WardrobeData() }
    private fun save(d: WardrobeData) { runCatching { dataFile().writeText(d.toJson().toString()) } }
    private fun loadOutbox() = try {
        val a = JSONArray(File(app.filesDir, "outbox.json").readText()); MutableList(a.length()) { a.getString(it) }
    } catch (e: Exception) { mutableListOf() }
    private fun saveOutbox() { runCatching { File(app.filesDir, "outbox.json").writeText(JSONArray(outbox).toString()) } }

    private fun imgDir() = File(app.filesDir, "img")
    fun imageFile(id: String) = File(imgDir(), "$id.webp")
    fun hasImage(id: String) = imageFile(id).let { it.exists() && it.length() > 0 }

    /** Saves photo bytes (already compressed) and returns their id. */
    fun putImage(bytes: ByteArray): String {
        val id = LinkCode.hashId(bytes)
        val f = imageFile(id)
        if (!f.exists()) { imgDir().mkdirs(); f.writeBytes(bytes) }
        return id
    }

    // ---------------------------------------------------------------- linking

    /** Links to the other phone's code. This phone's own stuff is kept and shared with them. */
    fun join(input: String): Boolean {
        val c = LinkCode.parse(input) ?: return false
        if (c.code == _code.value) return true
        prefs.edit().putString("code", c.code).remove("lastId").putBoolean("partnerSeen", false).remove("lastSnapshot").apply()
        _partnerSeen.value = false
        _code.value = c.code
        synchronized(outbox) { outbox.clear(); saveOutbox() }
        scope.launch { sendSnapshot(c, hello = true) }
        return true
    }

    /** Stops sharing: this phone gets a fresh code; everything already here stays. */
    fun unlink() {
        val c = LinkCode.generate()
        prefs.edit().putString("code", c.code).remove("lastId").putBoolean("partnerSeen", false).remove("lastSnapshot").apply()
        _partnerSeen.value = false
        _code.value = c.code
        synchronized(outbox) { outbox.clear(); saveOutbox() }
    }

    fun startDemo() {
        isDemo = true
        _data.value = WardrobeData()
        dataFile().delete()
        _partnerSeen.value = true
    }

    // ---------------------------------------------------------------- changes

    private suspend fun apply(partial: WardrobeData) {
        lock.withLock {
            val merged = _data.value.merge(partial)
            _data.value = merged; save(merged)
        }
        val c = link ?: return
        enqueue(c, JSONObject().put("d", partial.toJson()))
    }

    private fun enqueue(c: LinkCode, env: JSONObject) {
        env.put("f", device)
        synchronized(outbox) { outbox.add(c.seal(env.toString())); saveOutbox() }
        scope.launch { flush() }
    }

    private val flushLock = Any()
    private fun flush() {
        val c = link ?: return
        synchronized(flushLock) {
            while (true) {
                val next = synchronized(outbox) { outbox.firstOrNull() } ?: return
                try { Relay.publish(c.topic, next) } catch (e: Exception) { Log.w(TAG, "publish failed: ${e.message}"); return }
                synchronized(outbox) { outbox.remove(next); saveOutbox() }
            }
        }
    }

    private fun now() = System.currentTimeMillis()
    fun newId() = UUID.randomUUID().toString().replace("-", "").take(12)

    fun saveAvatar(a: Avatar) = scope.launch { apply(WardrobeData(avatars = mapOf(a.id to a.copy(updatedMs = now())))) }

    fun addAvatar(g: Gender, name: String): String {
        val a = Avatar(newId(), name, g, Body.default(g), Look.default(g), now())
        scope.launch { apply(WardrobeData(avatars = mapOf(a.id to a))) }
        return a.id
    }

    fun deleteAvatar(id: String) = scope.launch {
        val a = _data.value.avatar(id) ?: return@launch
        apply(WardrobeData(avatars = mapOf(id to a.copy(deleted = true, updatedMs = now()))))
    }

    fun addGarment(g: Garment) = scope.launch {
        apply(WardrobeData(garments = mapOf(g.id to g)))
        val c = link
        if (c != null && _partnerSeen.value) uploadImage(c, g.image)
    }

    fun saveGarment(g: Garment) = scope.launch { apply(WardrobeData(garments = mapOf(g.id to g.copy(updatedMs = now())))) }

    fun deleteGarment(g: Garment) = scope.launch {
        val d = _data.value
        val o = d.outfit(g.avatarId)
        val slots = o.slots.filterValues { it != g.id }
        val outfits = if (slots != o.slots) mapOf(g.avatarId to o.copy(slots = slots, updatedMs = now())) else emptyMap()
        apply(WardrobeData(garments = mapOf(g.id to g.copy(deleted = true, updatedMs = now())), outfits = outfits))
    }

    /** Puts a garment on (or takes it off if already worn). A dress replaces top + bottoms and vice versa. */
    fun toggleWear(avatarId: String, g: Garment) = scope.launch {
        val o = _data.value.outfit(avatarId)
        val slot = g.type.slot
        val s = o.slots.toMutableMap()
        if (s[slot] == g.id) s.remove(slot) else {
            s[slot] = g.id
            if (slot == Slot.DRESS) { s.remove(Slot.TOP); s.remove(Slot.BOTTOM) }
            if (slot == Slot.TOP || slot == Slot.BOTTOM) s.remove(Slot.DRESS)
        }
        apply(WardrobeData(outfits = mapOf(avatarId to o.copy(slots = s, updatedMs = now()))))
    }

    fun setTucked(avatarId: String, tucked: Boolean) = scope.launch {
        val o = _data.value.outfit(avatarId)
        apply(WardrobeData(outfits = mapOf(avatarId to o.copy(tucked = tucked, updatedMs = now()))))
    }

    fun undressAll(avatarId: String) = scope.launch {
        val o = _data.value.outfit(avatarId)
        apply(WardrobeData(outfits = mapOf(avatarId to o.copy(slots = emptyMap(), updatedMs = now()))))
    }

    fun saveLook(avatarId: String, name: String) = scope.launch {
        val o = _data.value.outfit(avatarId)
        if (o.slots.isEmpty()) return@launch
        val l = SavedLook(newId(), avatarId, name.ifBlank { "Look" }, o.slots, o.tucked, now())
        apply(WardrobeData(looks = mapOf(l.id to l)))
    }

    fun wearLook(l: SavedLook) = scope.launch {
        val live = _data.value.wardrobe(l.avatarId).map { it.id }.toSet()
        apply(WardrobeData(outfits = mapOf(l.avatarId to Outfit(l.avatarId, l.slots.filterValues { it in live }, l.tucked, now()))))
    }

    fun deleteLook(l: SavedLook) = scope.launch { apply(WardrobeData(looks = mapOf(l.id to l.copy(deleted = true, updatedMs = now())))) }

    // ---------------------------------------------------------------- photos over the relay

    private fun uploadImage(c: LinkCode, id: String) {
        val f = imageFile(id)
        if (!f.exists()) return
        val last = synchronized(uploadedAt) { uploadedAt[id] ?: 0L }
        if (now() - last < 5 * 60_000L) return
        synchronized(uploadedAt) { uploadedAt[id] = now() }
        val bytes = f.readBytes()
        val msg = c.seal(JSONObject().put("f", device).put("t", "img").put("id", id).toString())
        try {
            Relay.publishFile(c.topic, c.sealBytes(bytes), msg)
            Log.i(TAG, "photo $id uploaded as attachment (${bytes.size} B)")
        } catch (e: AttachmentRefused) {
            Log.w(TAG, "attachments refused (${e.message}), sending $id in chunks")
            val b64 = Base64.getEncoder().encodeToString(bytes)
            val parts = b64.chunked(CHUNK * 4 / 3)
            parts.forEachIndexed { i, p -> enqueue(c, JSONObject().put("t", "c").put("id", id).put("i", i).put("n", parts.size).put("b", p)) }
        } catch (e: Exception) {
            synchronized(uploadedAt) { uploadedAt.remove(id) }
            Log.w(TAG, "photo upload failed: ${e.message}")
        }
    }

    private fun missingImages() = _data.value.neededImages.filter { !hasImage(it) }

    private fun maybeAskForImages(c: LinkCode, force: Boolean = false) {
        val miss = missingImages()
        if (miss.isEmpty()) return
        if (!force && now() - prefs.getLong("lastNeed", 0) < NEED_EVERY_MS) return
        prefs.edit().putLong("lastNeed", now()).apply()
        enqueue(c, JSONObject().put("t", "need").put("ids", JSONArray(miss.take(40))))
        _status.value = "Fetching ${miss.size} photo(s) from the other phone"
    }

    private fun gotImage(id: String, bytes: ByteArray) {
        if (LinkCode.hashId(bytes) != id) { Log.w(TAG, "photo $id failed its checksum"); return }
        putImage(bytes)
        _images.value++
        if (missingImages().isEmpty()) _status.value = ""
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
                if (hasImage(id)) return
                val raw = msg.attachmentUrl?.let { Relay.download(it) } ?: return // expired: we'll ask again
                c.openBytes(raw)?.let { gotImage(id, it) }
            }
            "c" -> {
                val id = env.optString("id"); val n = env.optInt("n"); val i = env.optInt("i")
                if (hasImage(id) || n <= 0 || n > 3000 || i !in 0 until n) return
                val parts = synchronized(chunks) { chunks.getOrPut(id) { arrayOfNulls(n) } }
                if (parts.size != n) return
                parts[i] = env.optString("b")
                if (parts.all { it != null }) {
                    synchronized(chunks) { chunks.remove(id) }
                    runCatching { gotImage(id, Base64.getDecoder().decode(parts.joinToString(""))) }
                }
            }
            "need" -> {
                val ids = env.optJSONArray("ids") ?: return
                for (k in 0 until ids.length()) uploadImage(c, ids.getString(k))
            }
            else -> {
                val partial = WardrobeData.fromJson(env.optJSONObject("d") ?: return)
                lock.withLock { val merged = _data.value.merge(partial); _data.value = merged; save(merged) }
                if (env.optBoolean("h")) sendSnapshot(c, hello = false) // other phone just linked: give them everything
                maybeAskForImages(c)
            }
        }
    }

    /** Re-send all records, split so each message stays under the relay's 4 KB limit. */
    private fun sendSnapshot(c: LinkCode, hello: Boolean) {
        val d = _data.value
        val items = mutableListOf<WardrobeData>()
        d.avatars.values.forEach { items += WardrobeData(avatars = mapOf(it.id to it)) }
        d.garments.values.forEach { items += WardrobeData(garments = mapOf(it.id to it)) }
        d.outfits.values.forEach { items += WardrobeData(outfits = mapOf(it.avatarId to it)) }
        d.looks.values.forEach { items += WardrobeData(looks = mapOf(it.id to it)) }
        val out = mutableListOf<WardrobeData>()
        var cur = WardrobeData()
        for (it in items) {
            val next = cur.merge(it)
            if (c.seal(JSONObject().put("f", device).put("d", next.toJson()).toString()).length > 3500 && !cur.isEmpty) {
                out += cur; cur = it
            } else cur = next
        }
        if (!cur.isEmpty || out.isEmpty()) out += cur
        out.forEachIndexed { i, p ->
            val env = JSONObject().put("d", p.toJson())
            if (hello && i == out.size - 1) env.put("h", true)
            enqueue(c, env)
        }
        prefs.edit().putLong("lastSnapshot", now()).apply()
        Log.i(TAG, "snapshot queued in ${out.size} part(s)")
    }

    private fun maybeSnapshot(c: LinkCode) {
        if (_partnerSeen.value && now() - prefs.getLong("lastSnapshot", 0) > SNAPSHOT_EVERY_MS) sendSnapshot(c, hello = false)
    }

    /** Live connection while the app is open. */
    fun startSync() {
        if (syncJob?.isActive == true || isDemo) return
        syncJob = scope.launch {
            var backoff = 2_000L
            while (isActive) {
                val c = link
                if (c == null) { _online.value = false; delay(2_000); continue }
                try {
                    flush()
                    maybeSnapshot(c)
                    maybeAskForImages(c)
                    _online.value = true
                    val myCode = c.code
                    Relay.stream(c.topic, prefs.getString("lastId", null) ?: "all", stop = { _code.value != myCode || !isActive }) { m ->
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
        val c = link ?: return@withContext
        flush()
        Relay.poll(c.topic, prefs.getString("lastId", null) ?: "all").forEach { receive(it, c) }
        maybeSnapshot(c)
        maybeAskForImages(c)
        flush()
    }

    // ---------------------------------------------------------------- demo

    fun demoApply(d: WardrobeData) = scope.launch { apply(d) }
}
