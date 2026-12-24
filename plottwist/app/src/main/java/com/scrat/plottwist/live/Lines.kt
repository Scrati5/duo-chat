package com.scrat.plottwist.live

import com.scrat.plottwist.data.Journey
import com.scrat.plottwist.data.Original
import com.scrat.plottwist.data.Tone

/** What an actor says back to the viewer. */
data class Reply(val text: String, val feeling: Original.Kind)

/** What a deed of the viewer leads to: what is seen, what the character says, and what could be done next. */
data class Outcome(val see: String, val say: String, val next: List<String>, val name: String? = null)

/** The words that go to the model, and what comes back. */
object Lines {
    private fun who(o: Original, c: Char) = o.knows[c]?.let { "$it\n\n" } ?: ""

    /** Small models answer best when they are told who they are, see the shape of an answer three times, and are then asked at the very end. */
    fun prompt(o: Original, who: Char, mood: String, j: Journey, said: String) =
        """${who(o, who)}You are ${o.cast.getValue(who).name}, an adult, in the film "${o.title}", talking to ${o.you}. Mood: $mood.
${j.said.takeLast(12).joinToString("\n")}

Someone kind says: "You look tired." You could answer -> I am. It has been a long night, and I didn't expect to see you.
Someone rude says: "You're useless." You could answer -> Then go. The door works both ways.
Someone asks: "What time is it?" You could answer -> Late. Why, is somebody waiting for you?

Now they say: "${said.take(300)}" You answer, as ${o.cast.getValue(who).name}, straight to the point and with your own past in mind, in one or two short sentences ->"""

    fun bridge(o: Original, ep: Original.Part, who: Char, j: Journey, said: String, next: String) =
        """${who(o, who)}You are ${o.cast.getValue(who).name}, an adult, in the film "${o.title}".
This is how the story was told to ${o.you}, the person you are with: ${o.logline}
What has just happened, oldest first:
${j.said.takeLast(12).joinToString("\n")}
The person you are with now does or says: "${said.take(300)}"
React in character in one or two short spoken sentences, 30 words at most, in a way that leads into what happens next: $next
Write only the words you speak."""

    fun pick(o: Original, ep: Original.Part, said: String) =
        """In the story "${o.title}" the question is: ${ep.question}
${ep.choices.mapIndexed { i, c -> "${i + 1}. ${c.first}" }.joinToString("\n")}
The viewer answered: "${said.take(300)}"
Is that the same as one of the numbered ways forward? Answer with its number only, or with 0 when it is something else."""

    private fun scene(o: Original, who: Char, j: Journey) = """A secret note to ${o.cast.getValue(who).name}: ${who(o, who)}The film "${o.title}" is written while it is being watched. The story: ${o.logline}
The viewer plays ${o.you}. In front of them stands ${o.cast.getValue(who).name}. Everyone is an adult.
What has just happened, oldest first:
${j.said.takeLast(12).joinToString("\n")}
"""

    /** The viewer did something that nobody planned for, so the story follows it. */
    fun deed(o: Original, who: Char, j: Journey, did: String) = scene(o, who, j) + """
Whatever the viewer does really happens and changes the story. It is told in four short lines, and nothing else. This is how it looked in another film, when the viewer kicked a door open:
SEE: You kick the door open, and three men turn around with cards in their hands.
SAY: Well, now they know we're here. Stay behind me.
ONE: Grab the cash and run
TWO: Sit down and ask to play

SEE tells what the deed leads to, SAY is what ${o.cast.getValue(who).name} says out loud, ONE and TWO are two very different things the viewer could do next, at most seven words each, starting with a verb.
Now the viewer does this: "${did.take(300)}"
SEE: You"""

    fun finale(o: Original, who: Char, j: Journey) = scene(o, who, j) + """
The story ends now, because of everything the viewer did. The ending is told in three short lines, and nothing else. This is how it looked in another film:
SEE: You drive until the sea stops you. Behind you, the city finally goes quiet.
SAY: I would do it all again. Even the bad parts.
NAME: The Last Road Ending

SEE tells how it all ends for the viewer, SAY is the last thing ${o.cast.getValue(who).name} says out loud, NAME is a title for this ending.
SEE: You"""

    private val label = Regex("\\b(SEE|SAY|ONE|TWO|NAME)\\b\\**\\s*:")

    /** Reads the labelled lines. Null when the model did not keep to them, or wrote something that does not belong in the film. */
    fun turn(raw: String?): Outcome? {
        // The prompt ends with "SEE: You", so an answer may carry on in the middle of that sentence.
        val t = (raw ?: return null).replace(Regex("(?s)<think>.*?(</think>|$)"), " ").trim().let { if (it.startsWith("SEE") || it.startsWith("**SEE") || !it.contains("SAY")) it else "SEE: " + (if (it.startsWith("You")) "" else "You ") + it }; val at = label.findAll(t).toList(); val m = HashMap<String, String>()
        at.forEachIndexed { i, l -> m.putIfAbsent(l.groupValues[1], t.substring(l.range.last + 1, at.getOrNull(i + 1)?.range?.first ?: t.length).let { v -> if (l.groupValues[1] == "SAY") Regex("[\"“]([^\"”]{2,}[.!?,…])[\"”]").findAll(v).joinToString(" ") { it.groupValues[1] }.trimEnd(',').ifBlank { v } else v }.substringBefore("\n\n").replace(Regex("[*_#\"“”]"), "").replace('’', '\'').replace(Regex(" ?[—–] ?"), ", ").replace(Regex("\\s+"), " ").trim().trimEnd('-', ' ')) }
        val see = m["SEE"]?.takeIf { it.length in 8..400 } ?: return null; // A description of the character instead of their words cannot be spoken. The film then uses a line of its own.
        val say = read(m["SAY"], "")?.text?.takeIf { x -> !Regex("^(He|She|They|[A-Z][a-z]+) (is |just |slowly |suddenly |only )?[a-z]+(s|es)\\b(?! (it|that|this|up)\\b)").containsMatchIn(x) || x.startsWith("This") || x.startsWith("That") || x.startsWith("What") } ?: ""
        if (assistant.containsMatchIn(see) || young.containsMatchIn(see) || !com.scrat.plottwist.data.Scene.filmable(see)) return null
        return Outcome(see, say, listOfNotNull(m["ONE"], m["TWO"]).map { it.trimEnd('.').removePrefix("You ").replaceFirstChar { c -> c.uppercase() } }.filter { it.length in 4..70 && !young.containsMatchIn(it) && com.scrat.plottwist.data.Scene.filmable(it) }.distinct(), m["NAME"]?.trimEnd('.')?.takeIf { it.length in 3..40 })
    }

    // The cast are adults. A model that gives one of them a younger age has it wrong.
    private val young = Regex("\\b(1[0-7]|[1-9]|(four|fif|six|seven)teen|ten|eleven|twelve|thirteen)\\b( years old|, at|\\.|$)|\\b(\\d|1[0-7]|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|\\w+teen)[- ]year[- ]old|\\b(schoolgirl|schoolboy|underage|minor)\\b", RegexOption.IGNORE_CASE)
    // Signs that a model has stepped out of the scene. The filmed reaction is better then.
    private val assistant = Regex("language model|option \\d|nuance|you want to emphasize|\\bAI\\b|(can|may) I (help|assist) you|(input|question) you'd like|1\\. ", RegexOption.IGNORE_CASE)
    private val eager = Regex("^(sure|certainly|absolutely|here's|here is|here are)\\b", RegexOption.IGNORE_CASE)

    /** Cleans up what a model wrote so that only words that can be spoken are left. */
    fun read(raw: String?, said: String): Reply? {
        var t = (raw ?: return null).replace(Regex("(?s)<think>.*?(</think>|$)"), " ").replace(Regex("<[^>]*>"), " ").replace(Regex("\\*[^*]*\\*|\\([^)]*\\)|\\[[^]]*]"), " ").replace('’', '\'').replace(Regex("[\"“”*_#]"), "").replace(Regex("\\s+"), " ").trim()
        val f = Regex("^(WARM|COLD|OTHER)\\b[\\s:.-]*", RegexOption.IGNORE_CASE).find(t)
        if (assistant.containsMatchIn(t) || young.containsMatchIn(t) || f == null && eager.containsMatchIn(t)) return null
        val feel = when (f?.groupValues?.get(1)?.uppercase()) { "WARM" -> Original.Kind.WARM; "COLD" -> Original.Kind.COLD; "OTHER" -> Original.Kind.OTHER; else -> Tone.of(said) }
        if (f != null) t = t.substring(f.range.last + 1)
        t = t.replace(Regex("^[A-Z][A-Za-z. ]{1,24}: "), "").replace(Regex(" ?[—–] ?"), ", ").trim()
        if (t.length > 230) { val cut = t.take(230); val e = cut.lastIndexOfAny(charArrayOf('.', '!', '?')); t = if (e > 40) cut.take(e + 1) else cut.substringBeforeLast(' ') + "." }
        return if (t.count { it.isLetter() } < 2) null else Reply(t, feel)
    }
}
