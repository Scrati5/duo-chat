package com.scrat.bountyboard

import com.scrat.bountyboard.data.Adjust
import com.scrat.bountyboard.data.Board
import com.scrat.bountyboard.data.BuyStatus
import com.scrat.bountyboard.data.Claim
import com.scrat.bountyboard.data.ClaimStatus
import com.scrat.bountyboard.data.Item
import com.scrat.bountyboard.data.LinkCode
import com.scrat.bountyboard.data.Purchase
import com.scrat.bountyboard.data.Relay
import com.scrat.bountyboard.data.Role
import com.scrat.bountyboard.data.Task
import com.scrat.bountyboard.work.CheckWorker
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SyncTest {
    private val task = Task("t1", "Dishes", "", 20, "🍽️", repeatable = false, autoApprove = false, createdMs = 1)
    private fun claim(id: String, st: String, u: Long) = Claim(id, "t1", "Dishes", "🍽️", 20, st, 1, if (st != ClaimStatus.PENDING) u else null, updatedMs = u)
    private val item = Item("i1", "Movie pick", "", 30, "🎬", 2, 1)
    private fun buy(id: String, st: String = BuyStatus.PENDING, u: Long = 1) = Purchase(id, "i1", "Movie pick", "🎬", 30, st, 1, updatedMs = u)

    @Test fun codeRoundTrip() {
        val c = LinkCode.generate()
        val again = LinkCode.parse("Enter this code: " + LinkCode.pretty(c.code))
        assertNotNull(again)
        assertEquals(c.topic, again!!.topic)
        val blob = c.seal("""{"hi":1}""")
        assertEquals("""{"hi":1}""", again.open(blob))
        assertNull(LinkCode.generate().open(blob))
        assertNull(LinkCode.parse("ABC"))
    }

    @Test fun balanceIsDerivedAndOrderIndependent() {
        val parts = listOf(
            Board(tasks = mapOf("t1" to task), items = mapOf("i1" to item)),
            Board(claims = mapOf("c1" to claim("c1", ClaimStatus.PENDING, 2))),
            Board(claims = mapOf("c1" to claim("c1", ClaimStatus.APPROVED, 3))),
            Board(adjusts = mapOf("a1" to Adjust("a1", 50, "bonus", 4))),
            Board(purchases = mapOf("p1" to buy("p1"))),
            Board(purchases = mapOf("p1" to buy("p1", BuyStatus.DELIVERED, 6))),
            Board(claims = mapOf("c1" to claim("c1", ClaimStatus.PENDING, 9))), // stale resend after approval
        )
        val x = parts.fold(Board()) { a, b -> a.merge(b) }
        val y = parts.reversed().fold(Board()) { a, b -> a.merge(b) }
        val z = parts.shuffled(java.util.Random(7)).fold(Board()) { a, b -> a.merge(b) }
        assertEquals(40, x.balance) // 20 earned + 50 bonus - 30 spent
        assertEquals(x.balance, y.balance); assertEquals(x.balance, z.balance)
        assertEquals(ClaimStatus.APPROVED, y.claims["c1"]!!.status)
        assertEquals(BuyStatus.DELIVERED, z.purchases["p1"]!!.status)
        assertEquals(1, x.stockLeft(x.items["i1"]!!))
        assertTrue(x.isFinished(task)); assertFalse(x.canClaim(task))
        // refunds give money back, undone bonuses take it away
        val r = x.merge(Board(purchases = mapOf("p1" to buy("p1", BuyStatus.REFUNDED, 10))))
        assertEquals(BuyStatus.REFUNDED, r.purchases["p1"]!!.status) // newest decision wins
        assertEquals(70, r.balance)
        val u = x.merge(Board(adjusts = mapOf("a1" to Adjust("a1", 50, "bonus", 4, deleted = true))))
        assertEquals(-10, u.balance)
        // JSON survives
        assertEquals(x, Board.fromJson(JSONObject(x.toJson().toString())))
        assertEquals(x.ledger().size, 3)
    }

    @Test fun rejectedTaskCanBeRedone() {
        val b = Board(tasks = mapOf("t1" to task), claims = mapOf("c1" to claim("c1", ClaimStatus.REJECTED, 5)))
        assertTrue(b.canClaim(task)); assertEquals(0, b.balance)
    }

    @Test fun notifications() {
        val a = Board(tasks = mapOf("t1" to task), claims = mapOf("c1" to claim("c1", ClaimStatus.PENDING, 2)))
        val b = a.merge(Board(claims = mapOf("c1" to claim("c1", ClaimStatus.APPROVED, 3)), items = mapOf("i1" to item)))
        val n = CheckWorker.changes(a, b, Role.EARNER)
        assertEquals(2, n.size)
        val boss = CheckWorker.changes(b, b.merge(Board(purchases = mapOf("p1" to buy("p1")))), Role.BOSS)
        assertTrue(boss.single().first.startsWith("Purchase to deliver"))
    }

    @Test fun secretGifts() {
        val secret = Item("s1", "Beach day", "hint", 25, "🎁", 1, 1, secret = true, photoId = "abc")
        var b = Board(items = mapOf("s1" to secret), adjusts = mapOf("a" to Adjust("a", 100, "", 1)))
        assertTrue(b.photosNeeded(Role.EARNER).isEmpty()) // earner never gets the photo before buying
        val p = Purchase("p9", "s1", "Beach day", "🎁", 25, BuyStatus.DELIVERED, 2, 2, secret = true, photoId = "abc")
        b = b.merge(Board(purchases = mapOf("p9" to p)))
        assertEquals(listOf("abc"), b.photosNeeded(Role.EARNER))
        assertEquals(75, b.balance); assertEquals(0, b.stockLeft(secret))
        val opened = b.merge(Board(purchases = mapOf("p9" to p.copy(openedMs = 50))))
        assertEquals(50L, b.merge(Board(purchases = mapOf("p9" to p.copy(openedMs = 60)))).merge(opened).purchases["p9"]!!.openedMs)
        assertEquals(opened, Board.fromJson(JSONObject(opened.toJson().toString())))
        val n = CheckWorker.changes(Board(), Board(items = mapOf("s1" to secret)), Role.EARNER)
        assertFalse(n.single().first.contains("Beach")) // notification doesn't spoil it
    }

    @Test fun snapshotPiecesCoverEverything() {
        val b = Board(tasks = mapOf("t1" to task), items = mapOf("i1" to item), purchases = mapOf("p1" to buy("p1")))
        assertEquals(b, b.pieces().fold(Board()) { a, p -> a.merge(p) })
    }

    @Test fun liveRelayRoundTrip() {
        assumeTrue(System.getenv("RELAY_LIVE") == "1")
        val boss = LinkCode.generate()
        val earner = LinkCode.parse(boss.code)!!
        val sent = Board(tasks = mapOf("t1" to task))
        Relay.publish(boss.topic, boss.seal(JSONObject().put("f", "boss").put("d", sent.toJson()).toString()))
        Thread.sleep(1500)
        val got = Relay.poll(earner.topic, "all")
        assertTrue("nothing arrived", got.isNotEmpty())
        val recv = Board.fromJson(JSONObject(earner.open(got.last().body)!!).getJSONObject("d"))
        assertEquals(20, recv.tasks["t1"]!!.reward)
        val done = Board(claims = mapOf("c1" to claim("c1", ClaimStatus.PENDING, 2)))
        Relay.publish(earner.topic, earner.seal(JSONObject().put("f", "earner").put("d", done.toJson()).toString()))
        Thread.sleep(1500)
        val back = Relay.poll(boss.topic, got.last().id)
        assertEquals(1, back.size)
        val merged = sent.merge(Board.fromJson(JSONObject(boss.open(back[0].body)!!).getJSONObject("d")))
        assertEquals(20, merged.pendingEarnings)
        println("RELAYTEST ok topic=${boss.topic}")
    }
}
