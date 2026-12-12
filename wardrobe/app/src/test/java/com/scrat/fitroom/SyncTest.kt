package com.scrat.fitroom

import com.scrat.fitroom.data.Avatar
import com.scrat.fitroom.data.LinkCode
import com.scrat.fitroom.data.Relay
import com.scrat.fitroom.data.WardrobeData
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

class SyncTest {
    @Test fun codeRoundTrip() {
        val c = LinkCode.generate()
        val again = LinkCode.parse("my code: " + LinkCode.pretty(c.code))
        assertNotNull(again)
        assertEquals(c.topic, again!!.topic)
        val blob = c.seal("""{"hello":"world"}""")
        assertEquals("""{"hello":"world"}""", again.open(blob))
        assertNull(LinkCode.generate().open(blob))
        val bytes = Random(1).nextBytes(5000)
        assertArrayEquals(bytes, again.openBytes(c.sealBytes(bytes)))
        assertNull(LinkCode.parse("ABC"))
    }

    /** Live: two phones sharing a code exchange a record and a photo attachment through the real relay. Runs in CI. */
    @Test fun liveRelayRoundTrip() {
        assumeTrue(System.getenv("RELAY_LIVE") == "1")
        val a = LinkCode.generate()
        val b = LinkCode.parse(a.code)!!
        val av = Avatar.starters()[0].copy(name = "Live", updatedMs = 42)
        Relay.publish(a.topic, a.seal(JSONObject().put("f", "A").put("d", WardrobeData(avatars = mapOf(av.id to av)).toJson()).toString()))
        // a 60 KB "photo" as an encrypted attachment
        val photo = Random(9).nextBytes(60_000)
        val id = LinkCode.hashId(photo)
        var attachment = true
        try {
            Relay.publishFile(a.topic, a.sealBytes(photo), a.seal(JSONObject().put("f", "A").put("t", "img").put("id", id).toString()))
        } catch (e: com.scrat.fitroom.data.AttachmentRefused) {
            attachment = false
            println("RELAYTEST attachments refused: ${e.message}")
        }
        Thread.sleep(2000)
        val got = Relay.poll(b.topic, "all")
        assertTrue("nothing arrived", got.size >= 1)
        val rec = WardrobeData.fromJson(JSONObject(b.open(got[0].body)!!).getJSONObject("d"))
        assertEquals("Live", rec.avatar(av.id)!!.name)
        if (attachment) {
            val img = got.first { JSONObject(b.open(it.body)!!).optString("t") == "img" }
            assertNotNull("attachment url", img.attachmentUrl)
            val raw = Relay.download(img.attachmentUrl!!)
            assertNotNull("download", raw)
            val plain = b.openBytes(raw!!)
            assertArrayEquals(photo, plain)
            assertEquals(id, LinkCode.hashId(plain!!))
        }
        println("RELAYTEST ok topic=${a.topic} attachment=$attachment")
    }
}
