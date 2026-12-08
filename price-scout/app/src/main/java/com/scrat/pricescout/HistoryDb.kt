package com.scrat.pricescout

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Every price the app sees is kept, so each search builds price history for the listings it finds.
 * Watched items get re-checked in the background, which is what makes fake-sale checks possible
 * for stores that don't publish history (everything except Amazon).
 */
class HistoryDb(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "history.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE obs(id INTEGER PRIMARY KEY, k TEXT, store TEXT, title TEXT, price REAL, was REAL, ts INTEGER, url TEXT, q TEXT)")
        db.execSQL("CREATE INDEX obs_k ON obs(k, ts)")
        db.execSQL("CREATE TABLE watch(id INTEGER PRIMARY KEY, q TEXT UNIQUE, upc TEXT, asin TEXT, target REAL, best REAL, best_store TEXT, checked INTEGER, created INTEGER)")
        db.execSQL("CREATE TABLE kv(k TEXT PRIMARY KEY, v TEXT, ts INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    /** Records offers, but at most one point per listing per 6 hours unless the price changed. */
    fun record(query: String, offers: List<Offer>, now: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (o in offers) {
                if (o.confidence == Confidence.AI) continue
                val last = db.rawQuery("SELECT price, ts FROM obs WHERE k=? ORDER BY ts DESC LIMIT 1", arrayOf(o.key)).use { c ->
                    if (c.moveToFirst()) c.getDouble(0) to c.getLong(1) else null
                }
                if (last != null && kotlin.math.abs(last.first - o.price) < 0.01 && now - last.second < 6 * 3600_000L) continue
                db.insert("obs", null, ContentValues().apply {
                    put("k", o.key); put("store", o.store); put("title", o.title); put("price", o.price)
                    o.wasPrice?.let { put("was", it) }; put("ts", now); put("url", o.url); put("q", query.lowercase())
                })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun history(key: String): List<PricePoint> =
        readableDatabase.rawQuery("SELECT ts, price, was FROM obs WHERE k=? ORDER BY ts", arrayOf(key)).use { c ->
            buildList { while (c.moveToNext()) add(PricePoint(c.getLong(0), c.getDouble(1), if (c.isNull(2)) null else c.getDouble(2))) }
        }

    data class Watch(val id: Long, val q: String, val upc: String, val asin: String, val target: Double?, val best: Double?, val bestStore: String, val checked: Long)

    fun watches(): List<Watch> = readableDatabase.rawQuery("SELECT id,q,upc,asin,target,best,best_store,checked FROM watch ORDER BY created DESC", null).use { c ->
        buildList {
            while (c.moveToNext()) add(Watch(c.getLong(0), c.getString(1), c.getString(2) ?: "", c.getString(3) ?: "",
                if (c.isNull(4)) null else c.getDouble(4), if (c.isNull(5)) null else c.getDouble(5), c.getString(6) ?: "", c.getLong(7)))
        }
    }

    fun isWatched(q: String) = readableDatabase.rawQuery("SELECT 1 FROM watch WHERE q=?", arrayOf(q.lowercase())).use { it.moveToFirst() }

    fun addWatch(q: Query, best: Offer?) {
        writableDatabase.insertWithOnConflict("watch", null, ContentValues().apply {
            put("q", q.text.lowercase()); put("upc", q.upc); put("asin", q.asin)
            best?.let { put("best", it.price); put("best_store", it.store) }
            put("checked", System.currentTimeMillis()); put("created", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun setTarget(id: Long, target: Double?) {
        writableDatabase.update("watch", ContentValues().apply { if (target == null) putNull("target") else put("target", target) }, "id=?", arrayOf("$id"))
    }

    fun updateWatch(id: Long, best: Offer?) {
        writableDatabase.update("watch", ContentValues().apply {
            put("checked", System.currentTimeMillis())
            best?.let { put("best", it.price); put("best_store", it.store) }
        }, "id=?", arrayOf("$id"))
    }

    fun removeWatch(q: String) { writableDatabase.delete("watch", "q=?", arrayOf(q.lowercase())) }

    fun put(k: String, v: String) {
        writableDatabase.insertWithOnConflict("kv", null, ContentValues().apply { put("k", k); put("v", v); put("ts", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun get(k: String, maxAgeMs: Long): String? = readableDatabase.rawQuery("SELECT v, ts FROM kv WHERE k=?", arrayOf(k)).use { c ->
        if (c.moveToFirst() && System.currentTimeMillis() - c.getLong(1) < maxAgeMs) c.getString(0) else null
    }

    companion object {
        @Volatile private var inst: HistoryDb? = null
        fun get(ctx: Context) = inst ?: synchronized(this) { inst ?: HistoryDb(ctx).also { inst = it } }
    }
}
