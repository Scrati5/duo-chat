package com.scrat.partnersincrime

import com.scrat.partnersincrime.data.CrewCode
import com.scrat.partnersincrime.data.CrewData
import com.scrat.partnersincrime.data.Jackpot
import com.scrat.partnersincrime.data.LOVE_METER_MAX
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.data.Relay
import com.scrat.partnersincrime.data.RewardCategory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SyncTest {
    private fun mission(id: String, love: Int, status: String = MissionStatus.ACTIVE, u: Long = 1) = Mission(
        id, "M$id", "", "giver", "doer", RewardCategory.AFFECTION, "Hug", love, 43.6, -79.3, 50, true, null,
        status, 1, null, null, null, u,
    )

    @Test fun codeRoundTrip() {
        val c = CrewCode.generate()
        val again = CrewCode.parse("Join my crew with this code: " + CrewCode.pretty(c.code))
        assertNotNull(again)
        assertEquals(c.topic, again!!.topic)
        val blob = c.seal("""{"hello":"world"}""")
        assertEquals("""{"hello":"world"}""", again.open(blob))
        assertNull(CrewCode.generate().open(blob)) // other crews can't read it
        assertNull(CrewCode.parse("ABC"))
    }

    @Test fun mergeIsOrderIndependent() {
        val a = CrewData(missions = mapOf("1" to mission("1", 50)))
        val done = CrewData(missions = mapOf("1" to mission("1", 50, MissionStatus.DONE, 5).copy(completedMs = 5)))
        val stale = CrewData(missions = mapOf("1" to mission("1", 50, MissionStatus.ACTIVE, 9)))
        val x = a.merge(done).merge(stale)
        val y = stale.merge(a).merge(done)
        assertEquals(MissionStatus.DONE, x.missions["1"]!!.status)
        assertEquals(x.missions["1"]!!.status, y.missions["1"]!!.status)
        // JSON survives a round trip
        assertEquals(x, CrewData.fromJson(JSONObject(x.toJson().toString())))
    }

    @Test fun loveMeter() {
        var d = CrewData(missions = (1..4).associate { "$it" to mission("$it", 50, MissionStatus.DONE) })
        assertEquals(200, d.totalLove)
        assertEquals(1, d.pendingJackpots)
        assertEquals(LOVE_METER_MAX, d.meter)
        d = d.merge(CrewData(jackpots = mapOf(0 to Jackpot(0, "Spa day", 10, 20))))
        assertEquals(0, d.pendingJackpots)
        assertEquals(50, d.meter)
    }

    /** Live: two "phones" sharing a code talk through the real relay. Runs in CI with RELAY_LIVE=1. */
    @Test fun liveRelayRoundTrip() {
        assumeTrue(System.getenv("RELAY_LIVE") == "1")
        val giver = CrewCode.generate()
        val doer = CrewCode.parse(giver.code)!!
        val sent = CrewData(missions = mapOf("live" to mission("live", 40)))
        Relay.publish(giver.topic, giver.seal(JSONObject().put("f", "giver").put("d", sent.toJson()).toString()))
        Thread.sleep(1500)
        val got = Relay.poll(doer.topic, "all")
        assertTrue("nothing arrived", got.isNotEmpty())
        val env = JSONObject(doer.open(got.last().body)!!)
        val recv = CrewData.fromJson(env.getJSONObject("d"))
        assertEquals(40, recv.missions["live"]!!.love)
        // and back the other way, with "since" so only the new message comes
        val done = CrewData(missions = mapOf("live" to recv.missions["live"]!!.copy(status = MissionStatus.DONE, updatedMs = 99)))
        Relay.publish(doer.topic, doer.seal(JSONObject().put("f", "doer").put("d", done.toJson()).toString()))
        Thread.sleep(1500)
        val back = Relay.poll(giver.topic, got.last().id)
        assertEquals(1, back.size)
        val merged = sent.merge(CrewData.fromJson(JSONObject(giver.open(back[0].body)!!).getJSONObject("d")))
        assertEquals(40, merged.totalLove)
        println("RELAYTEST ok topic=${giver.topic}")
    }
}
