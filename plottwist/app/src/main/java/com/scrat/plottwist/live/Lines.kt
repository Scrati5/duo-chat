package com.scrat.plottwist.live

import com.scrat.plottwist.data.Journey
import com.scrat.plottwist.data.Original
import com.scrat.plottwist.data.Tone

/** What an actor says back to the viewer. */
data class Reply(val text: String, val feeling: Original.Kind)

/** The words that go to the model, and what comes back. */
object Lines {
    private fun who(o: Original, c: Char) = o.knows[c]?.let { " Who you are, and what you keep to yourself: $it" } ?: ""

    fun prompt(o: Original, ep: Original.Part, who: Char, mood: String, j: Journey, said: String): String {
        val me = o.cast.getValue(who)
        return """You are ${me.name} in "${o.title}", a filmed drama.${who(o, who)}
You are talking face to face with ${o.you}. This is how the story was told to them, so there "you" means them: ${o.logline}
Other characters: ${o.cast.filterKeys { it != who }.values.joinToString { it.name }}. You call the person in front of you "you" and never a name.
What has just happened, oldest first:
${j.said.takeLast(16).joinToString("\n")}
Your mood: $mood. The scene must soon reach this decision: ${ep.question}
They now say to you: "${said.take(300)}"
Answer as ${me.name}, out loud, in one or two short natural spoken sentences, 30 words at most. React to exactly what they said, and answer a question if they asked one. Stay in the scene and in character. If they come close to your secret, hint at it or dodge like a person would, but do not tell it. If they talk about something that has nothing to do with the scene, answer briefly in character and pull them back. Do not end the story or decide for them. Keep it suitable for age 13.
Start with one word for how their words made you feel, WARM, COLD or OTHER, then a colon, then only the words you speak."""
    }

    fun bridge(o: Original, ep: Original.Part, who: Char, j: Journey, said: String, next: String) =
        """You are ${o.cast.getValue(who).name} in "${o.title}", a filmed drama.${who(o, who)}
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

    /** Cleans up what a model wrote so that only words that can be spoken are left. */
    fun read(raw: String?, said: String): Reply? {
        var t = (raw ?: return null).replace(Regex("(?s)<think>.*?(</think>|$)"), " ").replace(Regex("<[^>]*>"), " ").replace(Regex("\\*[^*]*\\*|\\([^)]*\\)|\\[[^]]*]"), " ").replace('’', '\'').replace(Regex("[\"“”*_#]"), "").replace(Regex("\\s+"), " ").trim()
        val f = Regex("^(WARM|COLD|OTHER)\\b[\\s:.-]*", RegexOption.IGNORE_CASE).find(t)
        val feel = when (f?.groupValues?.get(1)?.uppercase()) { "WARM" -> Original.Kind.WARM; "COLD" -> Original.Kind.COLD; "OTHER" -> Original.Kind.OTHER; else -> Tone.of(said) }
        if (f != null) t = t.substring(f.range.last + 1)
        t = t.replace(Regex("^[A-Z][A-Za-z. ]{1,24}: "), "").replace(Regex(" ?[—–] ?"), ", ").trim()
        if (t.length > 230) { val cut = t.take(230); val e = cut.lastIndexOfAny(charArrayOf('.', '!', '?')); t = if (e > 40) cut.take(e + 1) else cut.substringBeforeLast(' ') + "." }
        return if (t.count { it.isLetter() } < 2) null else Reply(t, feel)
    }
}
