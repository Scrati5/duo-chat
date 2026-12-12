package com.scrat.bountyboard.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything both phones share. Each record type merges order-independently, so any set of messages in any order
 * ends in the same Board on both phones. The wallet balance is never stored: it is always worked out from the records.
 */

enum class Role(val key: String) {
    BOSS("boss"),     // posts tasks, stocks the store, approves and delivers
    EARNER("earner"); // does tasks, earns, shops
    val other get() = if (this == BOSS) EARNER else BOSS
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } }
}

object ClaimStatus {
    const val PENDING = "pending"
    const val APPROVED = "approved"
    const val REJECTED = "rejected"
    fun rank(s: String) = if (s == PENDING) 0 else 1
}

object BuyStatus {
    const val PENDING = "pending"
    const val DELIVERED = "delivered"
    const val REFUNDED = "refunded"
    fun rank(s: String) = if (s == PENDING) 0 else 1
}

private fun JSONObject.optLongOrNull(k: String) = if (has(k)) getLong(k) else null
private fun JSONObject.optIntOrNull(k: String) = if (has(k)) getInt(k) else null

/** Newest edit wins; ties broken by content so both phones pick the same one. */
private fun <T> lww(a: T, b: T, ua: Long, ub: Long, json: (T) -> JSONObject): T = when {
    ub > ua -> b
    ua > ub -> a
    json(b).toString() > json(a).toString() -> b
    else -> a
}

data class Task(
    val id: String,
    val title: String,
    val notes: String,
    val reward: Int,
    val emoji: String,
    val repeatable: Boolean,
    val autoApprove: Boolean,
    val createdMs: Long,
    val deleted: Boolean = false,
    val updatedMs: Long = createdMs,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("t", title); put("n", notes); put("r", reward); put("e", emoji)
        put("rp", repeatable); put("aa", autoApprove); put("c", createdMs); put("x", deleted); put("u", updatedMs)
    }
    companion object {
        fun fromJson(j: JSONObject) = Task(
            j.getString("id"), j.optString("t"), j.optString("n"), j.optInt("r"), j.optString("e", "✅"),
            j.optBoolean("rp"), j.optBoolean("aa"), j.optLong("c"), j.optBoolean("x"), j.optLong("u"),
        )
        fun merge(a: Task?, b: Task): Task {
            if (a == null) return b
            val w = lww(a, b, a.updatedMs, b.updatedMs) { it.toJson() }
            return w.copy(deleted = a.deleted || b.deleted, updatedMs = maxOf(a.updatedMs, b.updatedMs))
        }
    }
}

/** One "I did it" for a task. Approved claims are what pays the earner. */
data class Claim(
    val id: String,
    val taskId: String,
    val title: String,
    val emoji: String,
    val reward: Int,
    val status: String,
    val createdMs: Long,
    val decidedMs: Long? = null,
    val note: String = "",
    val updatedMs: Long = createdMs,
) {
    val paid get() = status == ClaimStatus.APPROVED
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("tk", taskId); put("t", title); put("e", emoji); put("r", reward); put("s", status)
        put("c", createdMs); decidedMs?.let { put("d", it) }; put("n", note); put("u", updatedMs)
    }
    companion object {
        fun fromJson(j: JSONObject) = Claim(
            j.getString("id"), j.optString("tk"), j.optString("t"), j.optString("e", "✅"), j.optInt("r"),
            j.optString("s", ClaimStatus.PENDING), j.optLong("c"), j.optLongOrNull("d"), j.optString("n"), j.optLong("u"),
        )
        fun merge(a: Claim?, b: Claim): Claim {
            if (a == null) return b
            val ra = ClaimStatus.rank(a.status); val rb = ClaimStatus.rank(b.status)
            val w = when {
                rb > ra -> b
                ra > rb -> a
                else -> lww(a, b, a.updatedMs, b.updatedMs) { it.toJson() }
            }
            return w.copy(updatedMs = maxOf(a.updatedMs, b.updatedMs))
        }
    }
}

data class Item(
    val id: String,
    val name: String,
    val desc: String,
    val price: Int,
    val emoji: String,
    val stock: Int?, // null = unlimited
    val createdMs: Long,
    val deleted: Boolean = false,
    val updatedMs: Long = createdMs,
    /** Secret rewards hide their name and photo until bought and opened; desc is the public hint. */
    val secret: Boolean = false,
    val photoId: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("nm", name); put("d", desc); put("p", price); put("e", emoji)
        stock?.let { put("st", it) }; put("c", createdMs); put("x", deleted); put("u", updatedMs)
        if (secret) put("sc", true); photoId?.let { put("ph", it) }
    }
    companion object {
        fun fromJson(j: JSONObject) = Item(
            j.getString("id"), j.optString("nm"), j.optString("d"), j.optInt("p"), j.optString("e", "🎁"),
            j.optIntOrNull("st"), j.optLong("c"), j.optBoolean("x"), j.optLong("u"),
            j.optBoolean("sc"), j.optString("ph").ifBlank { null },
        )
        fun merge(a: Item?, b: Item): Item {
            if (a == null) return b
            val w = lww(a, b, a.updatedMs, b.updatedMs) { it.toJson() }
            return w.copy(deleted = a.deleted || b.deleted, updatedMs = maxOf(a.updatedMs, b.updatedMs))
        }
    }
}

data class Purchase(
    val id: String,
    val itemId: String,
    val name: String,
    val emoji: String,
    val price: Int,
    val status: String,
    val createdMs: Long,
    val doneMs: Long? = null,
    val note: String = "",
    val updatedMs: Long = createdMs,
    val secret: Boolean = false,
    val photoId: String? = null,
    val openedMs: Long? = null,
) {
    val counts get() = status != BuyStatus.REFUNDED
    val unopenedGift get() = secret && openedMs == null && counts
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("it", itemId); put("nm", name); put("e", emoji); put("p", price); put("s", status)
        put("c", createdMs); doneMs?.let { put("d", it) }; put("n", note); put("u", updatedMs)
        if (secret) put("sc", true); photoId?.let { put("ph", it) }; openedMs?.let { put("op", it) }
    }
    companion object {
        fun fromJson(j: JSONObject) = Purchase(
            j.getString("id"), j.optString("it"), j.optString("nm"), j.optString("e", "🎁"), j.optInt("p"),
            j.optString("s", BuyStatus.PENDING), j.optLong("c"), j.optLongOrNull("d"), j.optString("n"), j.optLong("u"),
            j.optBoolean("sc"), j.optString("ph").ifBlank { null }, j.optLongOrNull("op"),
        )
        fun merge(a: Purchase?, b: Purchase): Purchase {
            if (a == null) return b
            val ra = BuyStatus.rank(a.status); val rb = BuyStatus.rank(b.status)
            val w = when {
                rb > ra -> b
                ra > rb -> a
                else -> lww(a, b, a.updatedMs, b.updatedMs) { it.toJson() }
            }
            val opened = listOfNotNull(a.openedMs, b.openedMs).minOrNull()
            return w.copy(updatedMs = maxOf(a.updatedMs, b.updatedMs), openedMs = opened)
        }
    }
}

/** A bonus (positive) or deduction (negative) the boss gives outside of tasks. Can be undone (deleted). */
data class Adjust(val id: String, val amount: Int, val note: String, val createdMs: Long, val deleted: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().apply { put("id", id); put("a", amount); put("n", note); put("c", createdMs); put("x", deleted) }
    companion object {
        fun fromJson(j: JSONObject) = Adjust(j.getString("id"), j.optInt("a"), j.optString("n"), j.optLong("c"), j.optBoolean("x"))
        fun merge(a: Adjust?, b: Adjust) = if (a == null) b else a.copy(deleted = a.deleted || b.deleted)
    }
}

/** Settings either phone can change; newest wins per field group. */
data class Shared(
    val bossName: String = "",
    val earnerName: String = "",
    val bossNameU: Long = 0,
    val earnerNameU: Long = 0,
    val currency: String = "coins",
    val currencyEmoji: String = "🪙",
    val currencyU: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("bn", bossName); put("en", earnerName); put("bu", bossNameU); put("eu", earnerNameU)
        put("cu", currency); put("ce", currencyEmoji); put("cuu", currencyU)
    }
    fun merge(o: Shared): Shared {
        fun pick(ua: Long, ub: Long, a: String, b: String) = if (ub > ua || (ub == ua && b > a)) b else a
        val cur = when {
            o.currencyU > currencyU -> o.currency to o.currencyEmoji
            currencyU > o.currencyU -> currency to currencyEmoji
            (o.currency + o.currencyEmoji) > (currency + currencyEmoji) -> o.currency to o.currencyEmoji
            else -> currency to currencyEmoji
        }
        return Shared(
            pick(bossNameU, o.bossNameU, bossName, o.bossName), pick(earnerNameU, o.earnerNameU, earnerName, o.earnerName),
            maxOf(bossNameU, o.bossNameU), maxOf(earnerNameU, o.earnerNameU), cur.first, cur.second, maxOf(currencyU, o.currencyU),
        )
    }
    companion object {
        fun fromJson(j: JSONObject?) = if (j == null) Shared() else Shared(
            j.optString("bn"), j.optString("en"), j.optLong("bu"), j.optLong("eu"),
            j.optString("cu", "coins").ifBlank { "coins" }, j.optString("ce", "🪙").ifBlank { "🪙" }, j.optLong("cuu"),
        )
    }
}

data class LedgerLine(val timeMs: Long, val emoji: String, val label: String, val sub: String, val amount: Int, val pending: Boolean = false, val adjustId: String? = null)

data class Board(
    val tasks: Map<String, Task> = emptyMap(),
    val claims: Map<String, Claim> = emptyMap(),
    val items: Map<String, Item> = emptyMap(),
    val purchases: Map<String, Purchase> = emptyMap(),
    val adjusts: Map<String, Adjust> = emptyMap(),
    val shared: Shared = Shared(),
) {
    // ------------------------------------------------------------ money (always derived, never stored)
    val earned get() = claims.values.filter { it.paid }.sumOf { it.reward }
    val bonuses get() = adjusts.values.filter { !it.deleted }.sumOf { it.amount }
    val spent get() = purchases.values.filter { it.counts }.sumOf { it.price }
    val balance get() = earned + bonuses - spent
    val pendingEarnings get() = claims.values.filter { it.status == ClaimStatus.PENDING }.sumOf { it.reward }

    // ------------------------------------------------------------ views
    val liveTasks get() = tasks.values.filter { !it.deleted }.sortedByDescending { it.createdMs }
    val liveItems get() = items.values.filter { !it.deleted }.sortedBy { it.price }
    val pendingClaims get() = claims.values.filter { it.status == ClaimStatus.PENDING }.sortedBy { it.createdMs }
    val pendingPurchases get() = purchases.values.filter { it.status == BuyStatus.PENDING }.sortedBy { it.createdMs }

    fun claimsFor(taskId: String) = claims.values.filter { it.taskId == taskId }
    fun pendingClaimFor(taskId: String) = claims.values.firstOrNull { it.taskId == taskId && it.status == ClaimStatus.PENDING }
    fun timesPaid(taskId: String) = claims.values.count { it.taskId == taskId && it.paid }

    /** A one-off task is finished once it has been paid. A repeatable one never finishes. */
    fun isFinished(t: Task) = !t.repeatable && timesPaid(t.id) > 0
    fun canClaim(t: Task) = !t.deleted && !isFinished(t) && pendingClaimFor(t.id) == null

    fun sold(itemId: String) = purchases.values.count { it.itemId == itemId && it.counts }
    fun stockLeft(i: Item): Int? = i.stock?.let { (it - sold(i.id)).coerceAtLeast(0) }
    fun canAfford(i: Item) = balance >= i.price
    fun inStock(i: Item) = stockLeft(i)?.let { it > 0 } ?: true

    /** Secret gifts the earner has bought, newest first. */
    val gifts get() = purchases.values.filter { it.secret && it.counts }.sortedByDescending { it.createdMs }
    /** Photos this side of the link should have on the phone. The earner only ever gets photos of gifts it bought. */
    fun photosNeeded(r: Role): List<String> = if (r == Role.EARNER) gifts.mapNotNull { it.photoId }.distinct()
        else (items.values.filter { !it.deleted }.mapNotNull { it.photoId } + gifts.mapNotNull { it.photoId }).distinct()

    fun nameOf(r: Role) = (if (r == Role.BOSS) shared.bossName else shared.earnerName).ifBlank { if (r == Role.BOSS) "Boss" else "Earner" }

    /** Every movement of money, newest first. */
    fun ledger(): List<LedgerLine> {
        val out = mutableListOf<LedgerLine>()
        claims.values.forEach {
            when (it.status) {
                ClaimStatus.APPROVED -> out += LedgerLine(it.decidedMs ?: it.createdMs, it.emoji, it.title, "Task approved", it.reward)
                ClaimStatus.PENDING -> out += LedgerLine(it.createdMs, it.emoji, it.title, "Waiting for approval", it.reward, pending = true)
                else -> {}
            }
        }
        adjusts.values.filter { !it.deleted }.forEach {
            out += LedgerLine(it.createdMs, if (it.amount >= 0) "🎉" else "➖", it.note.ifBlank { if (it.amount >= 0) "Bonus" else "Deduction" },
                if (it.amount >= 0) "Bonus" else "Deduction", it.amount, adjustId = it.id)
        }
        purchases.values.forEach {
            when (it.status) {
                BuyStatus.REFUNDED -> {}
                BuyStatus.DELIVERED -> out += if (it.secret) LedgerLine(it.createdMs, "🎁", if (it.openedMs != null) it.name else "Secret gift", if (it.openedMs != null) "Secret gift · opened" else "Secret gift · not opened yet", -it.price)
                    else LedgerLine(it.createdMs, it.emoji, it.name, "Bought · delivered", -it.price)
                else -> out += LedgerLine(it.createdMs, it.emoji, it.name, "Bought · waiting for delivery", -it.price)
            }
        }
        return out.sortedByDescending { it.timeMs }
    }

    // ------------------------------------------------------------ merge + JSON

    fun merge(o: Board) = Board(
        mergeMap(tasks, o.tasks, Task::merge), mergeMap(claims, o.claims, Claim::merge), mergeMap(items, o.items, Item::merge),
        mergeMap(purchases, o.purchases, Purchase::merge), mergeMap(adjusts, o.adjusts, Adjust::merge), shared.merge(o.shared),
    )

    val isEmpty get() = tasks.isEmpty() && claims.isEmpty() && items.isEmpty() && purchases.isEmpty() && adjusts.isEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        if (tasks.isNotEmpty()) put("tk", JSONArray(tasks.values.map { it.toJson() }))
        if (claims.isNotEmpty()) put("cl", JSONArray(claims.values.map { it.toJson() }))
        if (items.isNotEmpty()) put("it", JSONArray(items.values.map { it.toJson() }))
        if (purchases.isNotEmpty()) put("pu", JSONArray(purchases.values.map { it.toJson() }))
        if (adjusts.isNotEmpty()) put("ad", JSONArray(adjusts.values.map { it.toJson() }))
        put("sh", shared.toJson())
    }

    /** Splits into one-record Boards (plus the shared settings), for packing a snapshot into small messages. */
    fun pieces(): List<Board> = buildList {
        add(Board(shared = shared))
        tasks.values.sortedBy { it.createdMs }.forEach { add(Board(tasks = mapOf(it.id to it))) }
        items.values.sortedBy { it.createdMs }.forEach { add(Board(items = mapOf(it.id to it))) }
        claims.values.sortedBy { it.createdMs }.forEach { add(Board(claims = mapOf(it.id to it))) }
        purchases.values.sortedBy { it.createdMs }.forEach { add(Board(purchases = mapOf(it.id to it))) }
        adjusts.values.sortedBy { it.createdMs }.forEach { add(Board(adjusts = mapOf(it.id to it))) }
    }

    companion object {
        private fun <T> mergeMap(a: Map<String, T>, b: Map<String, T>, f: (T?, T) -> T): Map<String, T> {
            if (b.isEmpty()) return a
            val out = a.toMutableMap()
            b.forEach { (k, v) -> out[k] = f(out[k], v) }
            return out
        }
        private fun <T> arr(j: JSONObject, k: String, f: (JSONObject) -> T, id: (T) -> String): Map<String, T> {
            val a = j.optJSONArray(k) ?: return emptyMap()
            return (0 until a.length()).map { f(a.getJSONObject(it)) }.associateBy(id)
        }
        fun fromJson(j: JSONObject) = Board(
            arr(j, "tk", Task::fromJson) { it.id }, arr(j, "cl", Claim::fromJson) { it.id }, arr(j, "it", Item::fromJson) { it.id },
            arr(j, "pu", Purchase::fromJson) { it.id }, arr(j, "ad", Adjust::fromJson) { it.id }, Shared.fromJson(j.optJSONObject("sh")),
        )
    }
}

const val MAX_TITLE = 60
const val MAX_NOTES = 300
const val MAX_AMOUNT = 1_000_000
