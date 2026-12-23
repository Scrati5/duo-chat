package com.scrat.plottwist

import com.scrat.plottwist.data.*
import org.junit.Assert.*
import org.junit.Test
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
