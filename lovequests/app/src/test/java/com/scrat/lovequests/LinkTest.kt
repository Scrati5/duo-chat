package com.scrat.lovequests

import com.scrat.lovequests.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LinkTest {
    private val lib: Map<String, Quest> by lazy {
        val f = listOf("src/main/assets/quests.txt", "app/src/main/assets/quests.txt").map(::File).first { it.exists() }
        QuestLibrary.parse(f.readText()).associateBy { it.id }
    }

    @Test fun sameCodeSameChannel() {
        val a = LinkKey.of("4421")!!; val b = LinkKey.of(" 44-21 ")!!
        assertEquals(a.topic, b.topic)
        assertNotEquals(a.topic, LinkKey.of("4422")!!.topic)
        val sealed = a.seal("hello 💞")
        assertEquals("hello 💞", b.open(sealed))
        assertNull(LinkKey.of("4422")!!.open(sealed))
        assertNull(LinkKey.of("12"))
    }

    @Test fun cardRoundTrip() {
        val ids = lib.keys.take(3)
        val s = AppState(
            settings = Settings(myName = "Alex", herName = "Emma"), installDay = 10,
            days = mapOf(20L to DayPlan(20, ids.mapIndexed { i, id -> Assigned(id, done = i == 0, doneAt = 5) })),
        )
        val c = PartnerCard.build(s, lib, 20, 1234)
        assertEquals(3, c.today.size); assertEquals(1, c.today.count { it.done }); assertEquals(1, c.recent.size)
        assertEquals(7, c.week.size)
        assertEquals(c, PartnerCard.fromJson(JSONObject(c.toJson().toString())))
        val st = s.copy(partner = c)
        assertEquals(st, Codec.decode(Codec.encode(st)))
    }

    @Test fun notesNewestWins() {
        val mine = AppState(notes = mapOf("coffee" to "latte", "flower" to "rose"), notesU = mapOf("coffee" to 100L, "flower" to 300L))
        val theirs = AppState(notes = mapOf("coffee" to "iced oat latte", "flower" to "tulip", "snack" to "gummies"), notesU = mapOf("coffee" to 200L, "flower" to 250L, "snack" to 1L))
        val merged = LinkMerge.mergeNotes(mine, LinkMerge.parseNotes(LinkMerge.notesJson(theirs)))!!
        assertEquals("iced oat latte", merged.notes["coffee"])
        assertEquals("rose", merged.notes["flower"])
        assertEquals("gummies", merged.notes["snack"])
        assertNull(LinkMerge.mergeNotes(merged, LinkMerge.parseNotes(LinkMerge.notesJson(theirs))))
    }

    @Test fun liveRelayRoundTrip() {
        if (System.getenv("LQ_RELAY") != "1") return
        val k = LinkKey.of("test" + System.nanoTime())!!
        Relay.publish(k.topic, k.seal("""{"f":"phoneA","t":"p"}"""))
        Thread.sleep(1500)
        val got = Relay.poll(k.topic, "all").mapNotNull { k.open(it.body) }
        println("LQTEST relay got $got")
        assertTrue(got.any { it.contains("phoneA") })
    }
}
