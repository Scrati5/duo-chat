package com.ascendin.pricepeek

import com.ascendin.pricepeek.TitlePicker.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private val title = "GOTCOZY Heated Blanket-Soft Plush Electric Blanket 50\"X60\" (Pink)"

    /** The Amazon app product page from the bug report, top of the page. */
    private fun amazonPage(offset: Int = 0, ids: Boolean = false) = listOf(
        Node("$", top = 300 + offset), Node("74", top = 300 + offset), Node("99", top = 300 + offset),
        Node("prime", top = 300 + offset), Node("4.3", top = 300 + offset), Node("2,360", top = 300 + offset),
        Node("Sponsored", top = 300 + offset),
        Node("Brand: GOTCOZY", top = 400 + offset),
        Node("4.2 out of 5 stars", top = 400 + offset, left = 700), Node("(8,172)", top = 400 + offset, left = 940),
        Node(title, viewId = if (ids) "title" else "", top = 445 + offset, height = 90),
        Node("Ribbed Faux Fur Heated Throw Blanket,Adjustable Heat Levels,Auto Shut-Off,Machine Washable,ETL/FCC,Cozy Gift for Mom", top = 540 + offset, height = 130),
        Node("#1 Best Seller", top = 690 + offset), Node("in Electric Bed Blankets", top = 690 + offset, left = 290),
        Node("Safer chemicals", top = 770 + offset),
        Node("600+ bought in past month", top = 840 + offset, height = 50),
        Node("Working", top = 1900 + offset), Node("On the sofa", top = 1900 + offset), Node("In bed", top = 1900 + offset),
        Node("$74.99", top = 2400 + offset),
    )

    @Test fun picksTitleNotBadge() {
        val p = TitlePicker.pick(amazonPage())
        assertNotNull(p)
        assertEquals(title, p!!.title)
        assertEquals("GOTCOZY", p.brand)
        assertTrue(p.strong)
    }

    @Test fun picksTitleById() {
        val p = TitlePicker.pick(amazonPage(ids = true))!!
        assertEquals(title, p.title)
        assertEquals("id:title", p.why)
    }

    /** Second screenshot: scrolled so the title is above the screen, but still in the tree. */
    @Test fun scrolledTitleStillFound() {
        val p = TitlePicker.pick(amazonPage(offset = -500))!!
        assertEquals(title, p.title)
        assertTrue(p.strong)
    }

    /** If the app drops off-screen text, there's nothing title-like left: no pick (service falls back to the remembered title). */
    @Test fun onlyBadgesMeansNoPick() {
        val p = TitlePicker.pick(listOf(Node("Safer chemicals", top = 280), Node("600+ bought in past month", top = 330, height = 60),
            Node("Working", top = 1900), Node("On the sofa", top = 1900), Node("In bed", top = 1900)))
        assertNull(p)
    }

    @Test fun junkLines() {
        listOf("600+ bought in past month", "1K+ bought in past month", "#1 Best Seller", "in Electric Bed Blankets",
            "4.2 out of 5 stars", "(8,172)", "Sponsored", "Amazon's Choice", "Limited time deal", "Visit the GOTCOZY Store",
            "FREE delivery Tuesday, December 16", "$74.99", "Brand: GOTCOZY", "Climate Pledge Friendly", "10K+ sold",
        ).forEach { assertTrue(it, TitlePicker.isJunk(it) || !TitlePicker.looksLikeTitle(it)) }
        assertFalse(TitlePicker.isJunk(title))
        assertTrue(TitlePicker.looksLikeTitle(title))
    }

    @Test fun pricesNearTitle() {
        // first price below the title (the sponsored $74.99 above it is ignored)
        val nodes = amazonPage().toMutableList().apply { add(Node("$", top = 900)); add(Node("59", top = 900)); add(Node("99", top = 900)) }
        assertEquals(59.99, TitlePicker.pick(nodes)!!.price!!, 0.001)
    }

    @Test fun temuStyleNoBrandScored() {
        val p = TitlePicker.pick(listOf(
            Node("Almost sold out", top = 900), Node("$32.18", top = 950), Node("-57%", top = 950),
            Node("Electric Heated Blanket Throw 50x60 Inch Soft Flannel, 6 Heat Levels, Auto Off", top = 1010, height = 70),
            Node("10K+ sold", top = 1100), Node("4.7", top = 1100), Node("Free shipping", top = 1150),
        ))!!
        assertTrue(p.title.startsWith("Electric Heated Blanket"))
        assertFalse(p.strong)
    }

    @Test fun searchWords() {
        assertEquals("Heated Blanket Soft Plush Electric 50x60", Matching.searchQuery(title, "GOTCOZY"))
        assertEquals("GOTCOZY Heated Blanket Soft Plush Electric 50x60", Matching.searchQuery(title, "GOTCOZY", sameStore = true))
        assertEquals("Hakko FX888D Digital Soldering Station",
            Matching.searchQuery("Hakko FX888D Digital Soldering Station, Blue and Yellow - FX888D-23BY", ""))
    }

    @Test fun matchScores() {
        val q = Matching.searchQuery(title, "GOTCOZY")
        assertEquals(0.0, Matching.score(q, "Fascinating Facts For 8 Year Old Kids: Explore the Wonders of the Universe"), 0.001)
        assertTrue(Matching.score(q, "Electric Heated Throw Blanket 50\" x 60\" Soft Plush Flannel, 6 Heat Settings") >= Matching.CLOSE)
        assertTrue(Matching.score(q, "Vegan Vitamin D3 1000 IU, 120 Capsules") < Matching.SHOW)
        // an accessory for the product isn't the product
        assertTrue(Matching.score("AirPods Pro 2", "Silicone case for AirPods Pro 2") < Matching.CLOSE)
    }

    @Test fun storeDetection() {
        assertEquals(Store.AMAZON, Store.onScreen(Store.AMAZON_APP, null))
        assertEquals(Store.TEMU, Store.onScreen(Store.TEMU_APP, null))
        assertEquals(Store.AMAZON, Store.onScreen("com.android.chrome", "amazon.ca/GOTCOZY-Heated/dp/B0ABCDEFGH"))
        assertEquals(Store.TEMU, Store.onScreen("com.sec.android.app.sbrowser", "https://www.temu.com/ca/blanket-g-601099.html"))
        assertNull(Store.onScreen("com.android.chrome", "google.com/search?q=x"))
    }

    @Test fun parseAndRank() {
        val json = """{"items":[
            {"t":"Fascinating Facts For 8 Year Old Kids","p":"$13.99","u":"https://www.amazon.ca/dp/A","i":"","ad":true},
            {"t":"Electric Heated Blanket Throw 50x60 Soft Plush","p":"$45.99","u":"https://www.amazon.ca/dp/B","i":"","ad":false},
            {"t":"Heated Blanket Electric Soft Plush 50\"x60\"","p":"$ 39.50","u":"https://www.amazon.ca/dp/C","i":"","ad":false},
            {"t":"no price","p":"","u":"https://www.amazon.ca/dp/D","i":"","ad":false}]}"""
        val r = Parse.results(Store.AMAZON, json)
        assertEquals(3, r.offers.size)
        val ranked = Parse.rank("Heated Blanket Soft Plush Electric 50x60", r.offers, byMatch = false)
        val cheapestClose = ranked.filter { it.match >= Matching.CLOSE }.minByOrNull { it.price }!!
        assertEquals(39.50, cheapestClose.price, 0.001)
        assertTrue(Parse.results(Store.TEMU, """{"blocked":true}""").blocked)
        assertEquals(1299.0, Parse.money("CA$1,299.00")!!, 0.001)
    }
}

class PriceTest {
    @Test fun prices() {
        assertEquals(74.99, TitlePicker.priceIn("$74.99")!!, 0.001)
        assertEquals(1299.0, TitlePicker.priceIn("CA$1,299.00")!!, 0.001)
        assertEquals(74.99, TitlePicker.priceIn("$7499")!!, 0.001) // "$ 74 99" merged, never "749"
        assertEquals(129.0, TitlePicker.priceIn("$129")!!, 0.001)
        assertNull(TitlePicker.priceIn("600+ bought in past month"))
    }
}

class HistoryTest {
    @Test fun ids() {
        assertEquals("B0ABCDEFGH", History.asin("https://www.amazon.ca/GOTCOZY-Heated/dp/B0ABCDEFGH/ref=sr_1_1?k=x"))
        assertEquals("B0ABCDEFGH", History.asin("amazon.ca/gp/aw/d/B0ABCDEFGH"))
        assertNull(History.asin("https://www.amazon.ca/s?k=blanket"))
        assertEquals("601099512345678", History.temuId("https://www.temu.com/ca/heated-blanket-g-601099512345678.html?x=1"))
        assertTrue(History.camelChart("B0ABCDEFGH", 180).contains("tp=6m"))
        assertTrue(History.keepaChart("B0ABCDEFGH", 180).contains("range=180"))
        assertEquals(History.titleKey(Store.TEMU, "Heated Blanket, Soft Plush 50x60"), History.titleKey(Store.TEMU, "heated blankets soft plush 50\" x 60\""))
    }
}
