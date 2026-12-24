package com.scrat.plottwist

import com.scrat.plottwist.data.*
import org.junit.Assert.*
import org.junit.Test
import com.scrat.plottwist.live.Lines
import java.io.File

class OriginalTest {
    private val all = File("src/main/assets/originals").listFiles()!!.filter { it.extension == "txt" }.sorted().map { Original.parse(it.nameWithoutExtension, it.readText()) }

    @Test fun everyFilmCanBeWalkedToEveryEnding() {
        assertTrue(all.size >= 12)
        for (o in all) {
            assertEquals(3, o.cast.size); val seen = LinkedHashSet<Int>(); val todo = ArrayDeque(listOf(1))
            while (todo.isNotEmpty()) {
                val n = todo.removeFirst(); if (!seen.add(n)) continue; val e = o.episodes[n] ?: error("${o.title}: no episode $n")
                if (e.ending == null) { assertTrue("${o.title} $n", e.choices.size >= 2 && e.question.isNotBlank()); e.choices.forEach { todo += it.second } } else assertTrue(e.choices.isEmpty())
            }
            assertEquals("${o.title}: unreachable episodes", o.episodes.keys, seen); assertTrue(o.episodes.values.count { it.ending != null } >= 2)
        }
    }

    @Test fun everyQuestionHasAnAnswerForAnyFeeling() = all.forEach { o -> o.episodes.values.forEach { e ->
        assertTrue("${o.title} ${e.n} never asks the viewer anything", e.lines.any { it.kind == Original.Kind.ASK })
        e.lines.forEachIndexed { i, l -> if (l.kind == Original.Kind.ASK) assertEquals("${o.title} ${l.id}", listOf(Original.Kind.WARM, Original.Kind.COLD, Original.Kind.OTHER), e.lines.drop(i + 1).take(3).map { it.kind }) }
        assertEquals(e.lines.indices.map { "${e.n}_$it" }, e.lines.map { it.id })
    } }

    @Test fun plainWordsAreFelt() {
        for (t in listOf("yes I believe you", "I'm sorry", "You are safe with me", "don't be scared, I'm here", "I don't hate you")) assertEquals(t, Original.Kind.WARM, Tone.of(t))
        for (t in listOf("no", "You are a liar", "I don't trust you", "leave me alone", "I hate this")) assertEquals(t, Original.Kind.COLD, Tone.of(t))
        assertEquals(Original.Kind.OTHER, Tone.of("What time is it?"))
    }

    @Test fun typedPlansFindTheirWay() {
        val c = listOf("Tell Nora the truth about the date", "Keep it from her and ask what she can see")
        assertEquals(0, Tone.closest("tell her the truth", c)); assertEquals(1, Tone.closest("ask her what she can see out there", c)); assertNull(Tone.closest("eat a sandwich", c))
    }

    @Test fun deedsAreToldFromTalk() {
        for (t in listOf("I throw my wine in her face", "hug her", "*sits down*", "I grab the vial and run out the door", "kiss him", "I'll break the window", "slowly take his hand", "I slap him", "run out the door"))
            assertTrue(t, Acts.deed(t))
        for (t in listOf("Run!", "Leave me alone", "Give me the vial", "I love you", "Who are you?", "take me home please", "You broke my heart", "I think you are lying", "Look at me", "no", "Tell me the truth"))
            assertFalse(t, Acts.deed(t))
    }

    @Test fun deedsFindTheirFootage() {
        for ((t, a) in listOf("I throw my wine in her face" to "break", "hug her" to "embrace", "I slap him" to "shove", "I grab his hand" to "hand", "run out the door" to "leave", "I kiss her" to "near", "smash the vial" to "break", "I hide under the desk" to "hush", "call the police" to "call"))
            assertEquals(t, a, Acts.of(t))
        assertNull(Acts.of("think about it")); assertEquals(16, Acts.all.size); Acts.all.forEach { assertTrue(Acts.answer(it, 3).first.length > 10) }
    }

    @Test fun deedsAreAimedAtTheRightPerson() {
        val o = all.first { it.id == "03" }; val e = o.episodes.getValue(1)
        assertEquals('L', o.target("I throw my coffee in her face", e, 'F')); assertEquals('F', o.target("push him", e, 'F')); assertEquals('V', o.target("call Dorian", e, 'L')); assertEquals('F', o.target("I open the door", e, 'F'))
    }

    @Test fun aWrittenTurnIsRead() {
        val t = Lines.turn("SEE: You throw the wine, and the whole table goes silent.\nSAY: \"Well. At last, someone with a spine.\"\nONE: Climb onto the table\n**TWO:** Walk out into the snow.")!!
        assertEquals("You throw the wine, and the whole table goes silent.", t.see); assertEquals("Well. At last, someone with a spine.", t.say); assertEquals(listOf("Climb onto the table", "Walk out into the snow"), t.next)
        assertEquals("You have made your move", Lines.turn("SEE: You ruin the dress.\nSAY: \"You have made your move,\" she whispers, her voice low.\nONE: Hold her gaze")!!.say)
        assertEquals("You run out into the rain.", Lines.turn("run out into the rain.\nSAY: Come back!\nONE: Keep running\nTWO: Turn around")!!.see)
        assertEquals("", Lines.turn("SEE: You kiss him.\nSAY: Cole freezes, his eyes widening in complete shock.\nONE: You pull back")!!.say); assertEquals(listOf("Pull back"), Lines.turn("SEE: You kiss him.\nSAY: Oh!\nONE: You pull back.")!!.next)
        for (t in listOf("This changes everything.", "Nobody does that to me.", "What is this?", "You destroy what you can no longer hold", "Well, that's one way to start a shift.")) assertEquals(t, Lines.turn("SEE: You run away.\nSAY: $t")!!.say)
        assertNotNull(Lines.turn("SEE: You run. SAY: Wait for me! ONE: Hide behind the car TWO: Turn around and face him"))
        assertEquals("The Broken Glass Ending", Lines.turn("SEE: You leave, and nobody follows you.\nSAY: Goodbye, then.\nNAME: The Broken Glass Ending")!!.name)
        assertNull(Lines.turn("Sure! What would you like to happen?")); assertNull(Lines.turn(null)); assertNull(Lines.turn("SEE: You meet a 15 years old girl.\nSAY: Hello there."))
    }

    @Test fun modelTextBecomesSpokenWords() {
        val r = com.scrat.plottwist.live.Lines.read("**WARM:** \"You really mean that?\" *smiles* Then stay — please.", "x")!!
        assertEquals(Original.Kind.WARM, r.feeling); assertEquals("You really mean that? Then stay, please.", r.text)
        for (t in listOf("Sure! If you're looking to create a game, here's a quick guide", "I can't help. Could you share the question you'd like to ask?", "OTHER: As an AI, I have no memories.", "Which one resonates best depends on the exact nuance you want.", "Fourteen. Fourteen years old, at times.")) assertNull(com.scrat.plottwist.live.Lines.read(t, "x"))
        assertEquals("Sure. Whatever you say.", com.scrat.plottwist.live.Lines.read("COLD: Sure. Whatever you say.", "x")!!.text)
        assertEquals("No.", com.scrat.plottwist.live.Lines.read("COLD: Nora Quill: No.", "x")!!.text); assertNull(com.scrat.plottwist.live.Lines.read("  ", "x"))
    }

    @Test fun journeysSurviveSaving() {
        val j = Journey("03", listOf(1, 2, 5), listOf("Iris: Hello.", "You: \"no\""), -1, false, 9)
        assertEquals(j, Codec.decode(Codec.encode(AppState(journeys = mapOf("03" to j)))).journeys["03"])
    }
}
