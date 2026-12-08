package com.scrat.pricescout

import com.scrat.pricescout.overlay.ScreenReader
import com.scrat.pricescout.overlay.ScreenReader.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenReaderTest {
    @Test fun amazonAppProductPage() {
        val nodes = listOf(
            Node("Search Amazon.ca", 60),
            Node("Deliver to Alex - Toronto M5V", 140),
            Node("Visit the Sony Store", 260),
            Node("Sony WH-1000XM5 Wireless Noise Cancelling Headphones, Black", 300, height = 90),
            Node("4.6 out of 5 stars", 400),
            Node("-25%", 900),
            Node("$", 900), Node("374", 900, left = 40), Node("99", 900, left = 120),
            Node("List Price: $499.99", 960),
            Node("Add to Cart", 1500),
            Node("Buy Now", 1600),
        )
        val s = ScreenReader.extract(nodes, 2400)!!
        assertTrue(s.title, s.title.startsWith("Sony WH-1000XM5"))
        assertEquals(374.99, s.price!!, 0.001)
        assertEquals(499.99, s.was!!, 0.001)
    }

    @Test fun walmartStylePage() {
        val nodes = listOf(
            Node("Apple AirPods Pro 2 with MagSafe Case (USB-C)", 420, height = 70),
            Node("Now $239.00", 700),
            Node("Was $329.99", 750),
            Node("Pickup today", 900),
        )
        val s = ScreenReader.extract(nodes, 2400)!!
        assertEquals(239.0, s.price!!, 0.001)
        assertEquals(329.99, s.was!!, 0.001)
    }

    @Test fun urls() {
        assertEquals("https://amazon.ca/dp/B0D1XD1ZV3", ScreenReader.urlFrom("amazon.ca/dp/B0D1XD1ZV3"))
        assertNull(ScreenReader.urlFrom("sony headphones"))
        assertTrue(ScreenReader.isSearchUrl("https://www.google.com/search?q=x"))
    }
}
