package com.scrat.pricescout

import com.scrat.pricescout.sources.LinkResolver
import com.scrat.pricescout.sources.Parsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun weekly(fromDaysAgo: Int, toDaysAgo: Int, price: (Int) -> Double) =
        (fromDaysAgo downTo toDaysAgo step 7).map { PricePoint(now - it * day, price(it)) }

    @Test fun hikeThenDiscountIsFake() {
        val h = weekly(180, 5) { if (it > 30) 99.0 else 149.0 }
        val a = FakeSale.analyze(Offer("S", "Thing", 99.0, 149.0, source = "t"), h, null, emptyList(), now)
        assertEquals(a.reasons.joinToString(), Verdict.FAKE, a.verdict)
    }

    @Test fun genuineSaleIsReal() {
        val h = weekly(180, 5) { 149.0 }
        val a = FakeSale.analyze(Offer("S", "Thing", 119.0, 149.0, source = "t"), h, null, emptyList(), now)
        assertTrue(a.reasons.joinToString(), a.verdict == Verdict.REAL_SALE || a.verdict == Verdict.GREAT)
    }

    @Test fun inflatedWasVsChartTypical() {
        val chart = HistoryStats(lowest = 80.0, highest = 200.0, typical90 = 100.0, typical180 = 100.0)
        val a = FakeSale.analyze(Offer("Amazon.ca", "Thing", 99.0, 199.0, source = "amazon"), emptyList(), chart, emptyList(), now)
        assertTrue(a.reasons.joinToString(), a.verdict == Verdict.FAKE || a.verdict == Verdict.SUSPICIOUS)
    }

    @Test fun cheaperElsewhere() {
        val me = Offer("A", "Sony WH-1000XM5", 449.0, source = "t", match = 1.0)
        val other = Offer("B", "Sony WH-1000XM5 headphones", 379.0, source = "t", match = 1.0)
        val a = FakeSale.analyze(me, emptyList(), null, listOf(me, other), now)
        assertEquals(Verdict.CHEAPER_ELSEWHERE, a.verdict)
    }

    @Test fun noDataIsUnknown() {
        assertEquals(Verdict.UNKNOWN, FakeSale.analyze(Offer("A", "x", 10.0, source = "t"), emptyList(), null, emptyList(), now).verdict)
    }

    @Test fun matchingPrefersModelNumbers() {
        val q = "Sony WH-1000XM5"
        assertTrue(Matching.score(q, "Sony WH-1000XM5 Wireless Noise Cancelling Headphones - Black") >= Matching.SAME)
        assertTrue(Matching.score(q, "Sony WH-1000XM4 Wireless Headphones") < Matching.SAME)
        assertTrue(Matching.score(q, "Hard Case for Sony WH-1000XM5 Headphones") < Matching.SAME)
        assertTrue(Matching.score("airpods pro 2", "Apple AirPods Pro 2 with USB-C") >= Matching.SAME)
        assertTrue(Matching.score("airpods pro 2", "Apple AirPods Pro (2nd generation) with MagSafe Charging Case (USB-C)") >= Matching.SAME)
        assertTrue(Matching.score("airpods pro 2", "Belkin USB-C Portable Charger for AirPods Pro 2") < Matching.SAME)
        assertTrue(Matching.score("airpods pro 2", "Laut HOLO Case for AirPods Pro 2nd Gen") < Matching.SAME)
    }

    @Test fun broadQueryDetected() {
        val l = listOf(59.99, 120.0, 449.0, 999.0, 5999.0).map { Offer("S", "Sony", it, source = "t", match = 1.0) }
        assertTrue(Matching.tooBroad(l))
    }

    @Test fun moneyParsing() {
        assertEquals(1299.99, Parsers.money("$1,299.99")!!, 0.001)
        assertEquals(1299.99, Parsers.money("1 299,99 \$")!!, 0.001)
        assertEquals(5.0, Parsers.money("CDN$ 5")!!, 0.001)
    }

    @Test fun bestBuyJson() {
        val j = """{"products":[{"sku":"17519419","name":"Apple AirPods Pro 2","regularPrice":329.99,"salePrice":249.99,
            "productUrl":"/en-ca/product/x/17519419","thumbnailImage":"https://img/x.jpg","saleEndDate":"2026-12-14T00:00:00"}]}"""
        val o = Parsers.bestBuy(j).single()
        assertEquals(249.99, o.price, 0.001)
        assertEquals(329.99, o.wasPrice!!, 0.001)
        assertTrue(o.url.startsWith("https://www.bestbuy.ca/"))
    }

    @Test fun flippJson() {
        val j = """{"items":[{"flyer_item_id":123,"merchant_name":"Canadian Tire","name":"Mastercraft Drill","current_price":59.99,
            "original_price":null,"valid_to":"2026-12-12T23:59:59-05:00","post_price_text":"","pre_price_text":"","sale_story":"SAVE 50%"},
            {"flyer_item_id":124,"merchant_name":"No Frills","name":"Apples","current_price":1.99,"post_price_text":"/lb"}],
            "ecom_items":[{"merchant":"Staples","name":"Drill kit","current_price":79.0,"original_price":99.0,"url":"https://staples.ca/x"}]}"""
        val o = Parsers.flipp(j)
        assertEquals(2, o.size)
        assertEquals("Canadian Tire", o[0].store)
        assertEquals(99.0, o[1].wasPrice!!, 0.001)
    }

    @Test fun amazonHtml() {
        val html = """<div data-component-type="s-search-result" data-asin="B0D1XD1ZV3"><h2 aria-label="Apple AirPods Pro 2"><span>Apple AirPods Pro 2</span></h2>
            <span class="a-price"><span class="a-offscreen">$249.00</span></span>
            <span class="a-price a-text-price"><span class="a-offscreen">$329.00</span></span><img class="s-image" src="https://m.media/x.jpg"></div>"""
        val o = Parsers.amazonSearch(html).single()
        assertEquals("B0D1XD1ZV3", o.listingId)
        assertEquals(249.0, o.price, 0.001)
        assertEquals(329.0, o.wasPrice!!, 0.001)
        assertEquals("B0D1XD1ZV3", Parsers.asinFrom("https://www.amazon.ca/Apple-AirPods/dp/B0D1XD1ZV3/ref=sr_1_1?x=1"))
    }

    @Test fun walmartNextData() {
        val j = """{"props":{"pageProps":{"initialData":{"searchResult":{"itemStacks":[{"items":[
            {"usItemId":"6000207","name":"Apple AirPods Pro 2","canonicalUrl":"/en/ip/apple/6000207","priceInfo":{"currentPrice":{"price":239.0,"priceString":"$239.00"},"wasPrice":{"price":329.0}},"imageInfo":{"thumbnailUrl":"https://i5/x.jpg"}}]}]}}}}}"""
        val o = Parsers.walmart(j).single()
        assertEquals(239.0, o.price, 0.001)
        assertEquals(329.0, o.wasPrice!!, 0.001)
        assertEquals("https://www.walmart.ca/en/ip/apple/6000207", o.url)
        // Walmart.ca's real shape (Dec 2026): strings
        val ca = """{"x":[{"usItemId":"66B77DYBWI00","name":"Beats Studio Pro","canonicalUrl":"/en/ip/x/66B77DYBWI00",
            "priceInfo":{"itemPrice":"","linePrice":"$36.99","linePriceDisplay":"Now $36.99","wasPrice":"$349.99","unitPrice":""}}]}"""
        val c = Parsers.walmart(ca).single()
        assertEquals(36.99, c.price, 0.001)
        assertEquals(349.99, c.wasPrice!!, 0.001)
    }

    @Test fun jsonLdProduct() {
        val html = """<html><head><script type="application/ld+json">{"@context":"https://schema.org","@type":"Product","name":"DeWalt 20V Drill",
            "gtin13":"0885911475525","brand":{"@type":"Brand","name":"DEWALT"},"offers":{"@type":"Offer","price":"179.99","priceCurrency":"CAD"}}</script></head></html>"""
        val p = Parsers.productPage(html, "https://www.homedepot.ca/product/x")
        assertNotNull(p)
        assertEquals(179.99, p!!.price!!, 0.001)
        assertEquals("0885911475525", p.gtin)
        assertEquals("homedepot.ca", p.store)
    }

    @Test fun aiOffersAndJsonExtraction() {
        val ans = Gemini.extractJson("Here you go:\n```json\n[{\"store\":\"Costco\",\"product\":\"AirPods Pro 2\",\"price_cad\":229.99,\"url\":\"https://www.costco.ca/x\"}]\n```")
        val o = Parsers.aiOffers(ans, setOf("costco.ca")).single()
        assertEquals(Confidence.AI, o.confidence)
        assertEquals(229.99, o.price, 0.001)
        assertTrue(o.note.startsWith("AI web search"))
    }

    @Test fun sharedTextParsing() {
        assertEquals("https://a.co/d/abc123", LinkResolver.urlIn("Check this out on Amazon https://a.co/d/abc123"))
        assertEquals("Apple AirPods Pro 2 Wireless Earbuds", LinkResolver.shortName("Apple AirPods Pro 2 Wireless Earbuds, Active Noise Cancellation, Hearing Aid"))
        assertEquals("Apple AirPods Pro (2nd generation) Wireless Earbuds with MagSafe Charging Case",
            LinkResolver.shortName("Apple AirPods Pro (2nd generation) Wireless Earbuds with MagSafe Charging Case (White) | Best Buy Canada"))
    }

    @Test fun chartStats() {
        val o = org.json.JSONObject("""{"lowest":189,"highest":329,"typical_90d":249,"typical_180d":259,"points":[{"date":"2026-06-01","price":259},{"date":"2026-11","price":329}]}""")
        val s = Parsers.chartStats(o)!!
        assertEquals(2, s.points.size)
        assertEquals(249.0, s.typical90!!, 0.001)
    }
}
