package com.scrat.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class DictionaryTest {
    companion object {
        val dict = Dictionary()
        @BeforeClass @JvmStatic fun load() {
            File("src/main/assets/words.tsv").bufferedReader().useLines { dict.load(it) }
        }
    }

    private fun fix(w: String) = dict.suggest(w).autoCorrect

    @Test fun typos() {
        assertEquals("the", fix("teh"))
        assertEquals("the", fix("tge"))
        assertEquals("hello", fix("helo"))
        assertEquals("because", fix("becuase"))
        assertEquals("tomorrow", fix("tomorow"))
        assertEquals("The", fix("Teh"))
        assertEquals("THE", fix("TEH"))
    }

    @Test fun contractionsAndI() {
        assertEquals("don't", fix("dont"))
        assertEquals("I'm", fix("im"))
        assertEquals("I", fix("i"))
        assertEquals("can't", fix("cant"))
        assertEquals("Don't", fix("Dont"))
    }

    @Test fun validWordsStay() {
        for (w in listOf("its", "were", "well", "hello", "Hello", "the", "a", "I", "it's", "don't", "ok")) {
            assertNull("$w should not be corrected", fix(w))
        }
    }

    @Test fun completions() {
        val r = dict.suggest("tomo")
        assertTrue(r.candidates.toString(), r.candidates.contains("tomorrow"))
        val s = dict.suggest("Beca")
        assertTrue(s.candidates.toString(), s.candidates.contains("Because"))
    }

    @Test fun learnedWordsStick() {
        val d = Dictionary()
        File("src/main/assets/words.tsv").bufferedReader().useLines { d.load(it, listOf("Ascendin")) }
        assertNull(d.suggest("Ascendin").autoCorrect)
    }

    @Test fun speed() {
        val t = System.nanoTime()
        repeat(50) { dict.suggest("recieve"); dict.suggest("definately"); dict.suggest("t") }
        val ms = (System.nanoTime() - t) / 1e6 / 150
        println("avg suggest ms=$ms")
        assertTrue("too slow: $ms ms", ms < 30)
    }
}
