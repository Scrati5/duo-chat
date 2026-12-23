package com.scrat.plottwist.live

import com.scrat.plottwist.data.Journey
import com.scrat.plottwist.data.Original
import com.scrat.plottwist.data.Tone

/** What an actor says back to the viewer. */
data class Reply(val text: String, val feeling: Original.Kind)

/** The words that go to the model, and what comes back. */
object Lines {
    private fun who(o: Original, c: Char) = o.knows[c]?.let { "\nAbout you: $it" } ?: ""

    /** [written] are the reactions from the script. They show the model how this person talks. */
    fun prompt(o: Original, ep: Original.Part, who: Char, mood: String, j: Journey, said: String, written: List<Original.Line>): String {
        val me = o.cast.getValue(who); val like = written.associate { it.kind to it.text }
        return """Write the next line of dialogue in the film "${o.title}". You play ${me.name}.${who(o, who)}
You are talking to ${o.you}. Call them "you", never a name.

The scene so far:
${j.said.takeLast(12).joinToString("\n")}

How ${me.name} talks, in answers that the writer wrote for this moment:
To kind words -> WARM: ${like[Original.Kind.WARM] ?: "Thank you. I mean it."}
To hard words -> COLD: ${like[Original.Kind.COLD] ?: "Say that again."}
To anything else -> OTHER: ${like[Original.Kind.OTHER] ?: "Go on."}

Now they say to you: "${said.take(300)}"

Write what ${me.name} answers. One or two short sentences, at most 25 words, plain and spoken, with the same voice as above, but new words. It must be a real answer to what they just said, with something specific from the scene or from your past in it. Never repeat their words back, never say that you do not understand. Dodge or hint if they get close to your secret. Feeling: $mood. Suitable for age 13.
Begin with WARM, COLD or OTHER for how their words made you feel, then a colon, then only the spoken words."""
    }

    fun bridge(o: Original, ep: Original.Part, who: Char, j: Journey, said: String, next: String) =
        """You play ${o.cast.getValue(who).name} in the film "${o.title}".${who(o, who)}
This is how the story was told to ${o.you}, the person you are with: ${o.logline}
What has just happened, oldest first:
${j.said.takeLast(12).joinToString("\n")}
The person you are with now does or says: "${said.take(300)}"
React in character in one or two short spoken sentences, 30 words at most, in a way that leads into what happens next: $next
Keep it suitable for age 13. Start with WARM, COLD or OTHER, then a colon, then only the words you speak."""

    fun pick(o: Original, ep: Original.Part, said: String) =
        """In the story "${o.title}" the question is: ${ep.question}
${ep.choices.mapIndexed { i, c -> "${i + 1}. ${c.first}" }.joinToString("\n")}
The viewer answered: "${said.take(300)}"
Which numbered way forward is closest to what the viewer wants? Answer with the number only."""

    // Signs that a model has stepped out of the scene. The filmed reaction is better then.
    private val assistant = Regex("language model|\\bAI\\b|(can|may) I (help|assist) you|(input|question) you'd like|1\\. ", RegexOption.IGNORE_CASE)
    private val eager = Regex("^(sure|certainly|absolutely|here's|here is|here are)\\b", RegexOption.IGNORE_CASE)

    /** Cleans up what a model wrote so that only words that can be spoken are left. */
    fun read(raw: String?, said: String): Reply? {
        var t = (raw ?: return null).replace(Regex("(?s)<think>.*?(</think>|$)"), " ").replace(Regex("<[^>]*>"), " ").replace(Regex("\\*[^*]*\\*|\\([^)]*\\)|\\[[^]]*]"), " ").replace('’', '\'').replace(Regex("[\"“”*_#]"), "").replace(Regex("\\s+"), " ").trim()
        val f = Regex("^(WARM|COLD|OTHER)\\b[\\s:.-]*", RegexOption.IGNORE_CASE).find(t)
        if (assistant.containsMatchIn(t) || f == null && eager.containsMatchIn(t)) return null
        val feel = when (f?.groupValues?.get(1)?.uppercase()) { "WARM" -> Original.Kind.WARM; "COLD" -> Original.Kind.COLD; "OTHER" -> Original.Kind.OTHER; else -> Tone.of(said) }
        if (f != null) t = t.substring(f.range.last + 1)
        t = t.replace(Regex("^[A-Z][A-Za-z. ]{1,24}: "), "").replace(Regex(" ?[—–] ?"), ", ").trim()
        if (t.length > 230) { val cut = t.take(230); val e = cut.lastIndexOfAny(charArrayOf('.', '!', '?')); t = if (e > 40) cut.take(e + 1) else cut.substringBeforeLast(' ') + "." }
        return if (t.count { it.isLetter() } < 2) null else Reply(t, feel)
    }
}
