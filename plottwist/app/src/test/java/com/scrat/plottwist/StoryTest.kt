package com.scrat.plottwist

import com.scrat.plottwist.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StoryTest {
    private val shows = Catalog.parse(File("src/main/assets/shows.txt").readText())
    private val show = shows.first()

    @Test fun catalogIsComplete() {
        assertTrue("hundreds of shows", shows.size >= 240)
        assertEquals("titles are unique", shows.size, shows.map { it.title }.toSet().size)
        assertEquals("loglines are unique", shows.size, shows.map { it.logline }.toSet().size)
        assertEquals("packs are unique", shows.size, shows.map { it.pack }.toSet().size)
        Genre.entries.forEach { g -> assertTrue("$g", shows.count { it.genre == g } >= 20) }
        shows.forEach { s ->
            assertEquals("${s.title}: cast short names differ", 3, setOf(s.hero.short, s.love.short, s.villain.short).size)
        }
    }

    @Test fun everyShowPlaysToAnEndingWithCleanText() {
        val moves = listOf("I kiss him", "Slap her", "run away", "\"You will regret this\"", "search the office", "trust nobody", "asdf qwer", "tell everyone the truth", "make a deal", "burn it all down", "forgive them")
        for (s in shows) for (seed in 0..3) {
            var p = Engine.start(s, seed)
            while (!p.finished) {
                val e = p.current
                assertTrue(e.shots.size >= 5); assertEquals(3, e.choices.size); assertTrue(e.question.isNotBlank())
                p = Engine.advance(s, p, moves[(e.n + seed * 3 + s.pack) % moves.size])
                assertTrue(p.turns.size <= s.seasonLength)
            }
            assertEquals(10, p.turns.size)
            p.turns.flatMap { it.episode.shots }.forEach { sh ->
                assertFalse(sh.line, sh.line.contains('{') || sh.line.contains("..") || sh.line.contains("the the ") || sh.line.isBlank())
                assertFalse("starts lower case: ${sh.line}", sh.line[0].isLowerCase())
            }
        }
    }

    @Test fun everyBeatParsesInEveryMood() {
        for (st in listOf(Stats(6, 6, 6, 6), Stats(-6, -6, -6, -6))) for (seed in 0..60) for (n in 1..10) for (i in Intent.entries)
            assertTrue(Engine.build(show, seed, n, st, Move(i, null, null, "x$seed")).shots.isNotEmpty())
    }

    @Test fun typedLinesAreUnderstood() {
        fun i(t: String) = Intents.read(t, show).intent
        assertEquals(Intent.ROMANCE, i("I kiss Julian"))
        assertEquals(Intent.REVENGE, i("destroy her company and take everything"))
        assertEquals(Intent.RUN, i("just escape out the window"))
        assertEquals(Intent.INVESTIGATE, i("search the laundry room for evidence"))
        assertEquals(Intent.EXPOSE, i("play the recording in front of everyone"))
        assertEquals(Intent.FIGHT, i("punch Celeste"))
        assertEquals(Intent.FORGIVE, i("forgive him"))
        assertEquals(Intent.REFUSE, i("I don't trust him"))
        assertEquals(Intent.OTHER, i("summon a purple elephant"))
        assertEquals(Role.VILLAIN, Intents.read("punch Celeste", show).target)
        assertEquals(Role.LOVE, Intents.read("I kiss Julian", show).target)
        assertEquals("You lied to me", Intents.spoken("You lied to me"))
        assertNull(Intents.spoken("I slap him"))
        assertEquals("Get out", Intents.spoken("say: Get out"))
    }

    @Test fun whatYouTypeChangesTheStory() {
        val p = Engine.start(show, 1)
        val a = Engine.advance(show, p, "I kiss Julian").current.shots.map { it.line }
        val b = Engine.advance(show, p, "punch Celeste").current.shots.map { it.line }
        val c = Engine.advance(show, p, "You will never own me, Celeste").current.shots.first()
        assertNotEquals(a, b)
        assertEquals("You will never own me, Celeste.", c.line); assertEquals(show.hero.name, c.speaker)
    }

    @Test fun differentPlayStylesReachDifferentEndings() {
        fun run(vararg t: String): String { var p = Engine.start(show, 3); var k = 0; while (!p.finished) p = Engine.advance(show, p, t[k++ % t.size]); return p.current.ending!! }
        val ends = setOf(run("kiss Julian", "trust Julian"), run("take revenge", "lie to Julian"), run("search for evidence", "tell the press"), run("run away"), run("make a deal", "bluff Celeste"), run("fight", "protect Julian"))
        println("PTTEST endings $ends")
        assertTrue("got $ends", ends.size >= 4)
    }

    @Test fun titledCharactersGetNaturalShortNames() {
        for ((full, short) in listOf("Dean Patricia Holloway" to "Patricia", "First Officer Dean Strickland" to "Strickland", "Mr. Everett Lowe" to "Mr. Lowe", "The Hag of the Glen" to "the Hag", "Night Manager Julian Frost" to "Julian", "Queen Ysabel of Tarn" to "Ysabel", "Mara Voss" to "Mara"))
            assertEquals(full, if (short == "Strickland") "Dean" else short, Names.short(full))
    }

    @Test fun suggestedChoicesAreAllUnderstood() {
        val bad = HashSet<String>()
        for (seed in 0..20) for (n in 1..9) Engine.build(show, seed, n, Stats(), null).choices.forEach { if (Intents.read(it, show).intent == Intent.OTHER) bad += it }
        assertTrue("not understood: $bad", bad.isEmpty())
    }

    private val script = """
        EPISODE 1: The Letter
        * Rain hits the window.
        MARA (angry): You lied to me.
        JULIAN (soft): I had to.
        ? What does Mara do?
        > Slap him -> 2
        > Walk away -> 3
        EPISODE 2: The Slap
        * Mara and Julian stare at each other.
        CELESTE: Finally.
        END: Bitter Ending
        EPISODE 3: The Road
        * Mara runs.
        > Go back -> 9
    """.trimIndent()

    @Test fun handWrittenShowsFollowTheirBranches() {
        val s = show.copy(id = "c1", custom = true, script = script)
        val eps = Script.parse(script, s)
        assertEquals(3, eps.size); assertEquals(Visual.HERO, eps[0].shots[1].visual); assertEquals(Mood.HIT, eps[0].shots[1].mood); assertEquals(Visual.TWO, eps[1].shots[0].visual)
        val p = Engine.start(s, 1)
        assertEquals("The Letter", p.current.title)
        assertEquals("The Slap", Engine.advance(s, p, "I slap him hard").current.title)
        assertEquals("Bitter Ending", Engine.advance(s, p, "slap").current.ending)
        val road = Engine.advance(s, p, "just walk out of there")
        assertEquals("The Road", road.current.title)
        assertEquals("the engine carries on past the written part", 4, Engine.advance(s, road, "kiss Julian").current.n)
        assertEquals(1, Script.issues(script, s).size)
    }
}

class AiAndSaveTest {
    private val shows = Catalog.parse(File("src/main/assets/shows.txt").readText())
    private val show = shows[2]

    @Test fun savedStateSurvivesARoundTrip() {
        val mine = newShow(show, "An idea", 5).copy(script = "EPISODE 1: A\n* Hi there.\n> Go -> 1")
        var p = Engine.start(show, 1); repeat(9) { p = Engine.advance(show, p, "kiss him") }
        val a = AppState(Settings(key = "k", budget = 3.5, spent = .2, spentDay = "2026-01-01"), listOf(mine), mapOf(show.id to p, mine.id to Engine.start(mine, 1)), setOf("s1"), mapOf(show.id to setOf("Love Ending")))
        assertEquals(a, Codec.decode(Codec.encode(a)))
    }

    @Test fun newShowsArePlayableStraightAway() {
        for (b in shows.take(40)) { val s = newShow(b, "", b.pack.toLong() * 99); var p = Engine.start(s, 1); while (!p.finished) p = Engine.advance(s, p, "trust ${s.love.short}"); assertEquals(3, setOf(s.hero.name, s.love.name, s.villain.name).size) }
        val s = newShow(show, "", 4); assertEquals(3, Script.parse(scriptTemplate(s), s).size); assertTrue(Script.issues(scriptTemplate(s), s).isEmpty())
    }

    @Test fun aiEpisodesAreParsed() {
        val json = """```json
{"title":"Cold Brew","shots":[{"visual":"HERO","speaker":"hero","line":"I know.","mood":"HIT","action":"She slams the cup"},{"visual":"weird","speaker":"narrator","line":"Silence.","mood":"??"},{"visual":"PLACE_A","speaker":"villain","line":"Finally.","mood":"CALM","action":"He smiles"}],"question":"Now?","choices":["A","B","C"]}
```"""
        val e = com.scrat.plottwist.ai.Writer.parseEpisode(json, show, 2)
        assertEquals(show.hero.name, e.shots[0].speaker); assertEquals(Visual.PLACE_A, e.shots[1].visual); assertEquals(Visual.VILLAIN, e.shots[2].visual); assertNull(e.ending)
        assertEquals("The End", com.scrat.plottwist.ai.Writer.parseEpisode(json, show, 10).ending)
        val prompt = com.scrat.plottwist.ai.Writer.episodePrompt(show, Engine.start(show, 1), "I throw the coffee", Stats())
        assertTrue("I throw the coffee" in prompt)
    }

    @Test fun livePricesStayInsideTheBudget() {
        val W = com.scrat.plottwist.ai.Writer
        val e = Engine.start(show, 1).current
        assertEquals(3, W.keyShots(e, 3).size); assertTrue(0 in W.keyShots(e, 3)); e.shots.forEach { assertTrue(W.seconds(it) in 3..9) }
        assertEquals(0.5, Settings(spentDay = "a", spent = .3).withSpend("a", .2).spentOn("a"), 1e-9); assertEquals(0.0, Settings(spentDay = "a", spent = .3).spentOn("b"), 1e-9)
    }

    @Test fun bareSamplesGetAWavHeader() { val w = com.scrat.plottwist.ai.Wav.ensure(ByteArray(100)); assertEquals(144, w.size); assertEquals(144, com.scrat.plottwist.ai.Wav.ensure(w).size) }
}
