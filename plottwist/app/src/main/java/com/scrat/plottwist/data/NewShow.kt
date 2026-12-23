package com.scrat.plottwist.data

import java.util.Random

private val girls = listOf("Mira Calder", "Ivy Sorrento", "Jade Whitlow", "Nova Hartley", "Elsa Monroe", "Carmen Drake", "Ruth Ashby", "Tara Quell", "Lila Fontaine", "Amira Stone")
private val boys = listOf("Leo Archer", "Damon Reyes", "Caleb Winters", "Ezra Knight", "Miles Hawthorn", "Rafael Stone", "Jonah Pierce", "Silas Moon", "Adrian Wolfe", "Kieran Blake")

/** A complete, playable starting point for a custom show. Everything in it can be edited. The faces come from [base]'s cast. */
fun newShow(base: Show, idea: String = "", seed: Long = System.nanoTime()): Show {
    val r = Random(seed)
    val used = HashSet<String>()
    fun name(g: Char): String { val l = (if (g == 'm') boys else girls).filter { it !in used }; return l[r.nextInt(l.size)].also { used += it } }
    fun p(role: Role) = base.person(role).let { Person(name(it.gender), it.gender, it.look, base.face(role)) }
    val h = p(Role.HERO); val l = p(Role.LOVE); val v = p(Role.VILLAIN)
    val secrets = listOf("${h.short} has been living under a borrowed name", "${h.short} was there on the night it all began", "${h.short} already owns the thing ${v.short} is trying to steal")
    val twists = listOf("${v.short} and ${l.short} have been working together from the start, to keep ${h.short} alive", "the letter that started it all was written by ${h.short}", "${l.short} has known the secret since the first day")
    val schemes = listOf("take everything that ${h.short} loves", "make ${h.short} disappear before the week is out", "turn ${l.short} against ${h.short} for good")
    val clues = listOf("a key with no lock", "a photograph torn in half", "a phone that only rings at midnight", "a letter that was never sent")
    fun pick(x: List<String>) = x[r.nextInt(x.size)]
    return Show("c" + java.lang.Long.toString(seed and Long.MAX_VALUE, 36), base.pack, base.genre, "Untitled show", idea.trim().ifEmpty { "${h.short} has one secret, one enemy and one week to choose between them." },
        h, l, v, base.placeA, base.placeB, pick(secrets), pick(schemes), pick(clues), pick(twists), custom = true, tone = base.tone)
}

val SCRIPT_HELP = """EPISODE 1: The Letter
* Rain hits the window of the old hotel.
HERO (angry): You lied to me.
LOVE (soft): I was trying to protect you.
? What do you do?
> Slap them -> 2
> Walk away -> 3

EPISODE 2: The Slap
VILLAIN: I have waited so long for that.
END: Bitter Ending

EPISODE 3: The Road
* The road is empty. The phone rings."""

fun scriptTemplate(s: Show) = SCRIPT_HELP.replace("HERO", s.hero.short.uppercase()).replace("LOVE", s.love.short.uppercase()).replace("VILLAIN", s.villain.short.uppercase())
