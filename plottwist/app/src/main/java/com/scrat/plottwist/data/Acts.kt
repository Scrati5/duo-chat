package com.scrat.plottwist.data

/** What the viewer does with their hands and feet in an original, as opposed to what they say. */
object Acts {
    /** The actions that were filmed ahead with every actor. They stand in when the free film server has no time left. */
    private val filmed: List<Pair<String, Regex>> = listOf(
        "shove" to "push|shove|punch|hit|slap|kick|tackle|attack|fight|knock (him|her|them) (down|over|out)|trip|headbutt|wrestle|throw (him|her|them)",
        "break" to "smash|shatter|break|crush|destroy|throw|toss|hurl|drop|burn|spill|splash|pour|tear|rip|flip|explode|blow up",
        "threat" to "threaten|point (a|the|my|his|her) (gun|knife|weapon|sword)|gun|knife|sword|weapon|aim|stab|shoot|kill|choke|strangle|tie (him|her|them)|arrest|handcuff|corner",
        "embrace" to "hug|embrace|cuddle|hold (him|her|them|you)( close| tight)?$|wrap my arms|take (him|her|them|you) in my arms",
        "near" to "kiss|lean in|touch (his|her|their|your) (face|cheek|hair)|caress|stroke|flirt|dance",
        "hand" to "(take|hold|grab|squeeze|reach for|shake) (his|her|their|your) (hand|arm|wrist|fingers)|handshake|high.?five",
        "comfort" to "comfort|console|wipe|calm (him|her|them)|help (him|her|them) up|pat|reassure|cover (him|her|them)|bandage",
        "leave" to "leave|run|escape|flee|walk (away|out|off)|storm out|go (home|away|out)|get out|drive|jump|climb|exit|back away|turn away",
        "come" to "follow|go (with|after|to|into|upstairs|downstairs|back)|come with|lead|sneak|walk|enter|chase|open the door",
        "hush" to "hide|crouch|duck|quiet|whisper|turn off the light|listen|cover (his|her|their|your) mouth|lock",
        "search" to "search|look (for|under|behind|in|inside|around)|examine|inspect|check|investigate|open|read|find|dig",
        "call" to "call|phone|dial|text|film|record|take a (photo|picture)|police|livestream",
        "give" to "give|hand|offer|show|pass|return|pay|present|propose|put .* (in|on) (his|her|their|your)",
        "drink" to "drink|eat|sip|swallow|taste|toast|cheers|cook|smoke",
        "laugh" to "laugh|joke|tickle|giggle|sing|wink|make (a )?funny|prank|tease|smile",
        "shout" to "shout|scream|yell|roar|bang|slam|clap|whistle",
    ).map { (k, v) -> k to Regex("(?<![a-z'])(?:$v)(?:s|es|ed|ing)?(?![a-z])") }

    private const val DO = "push|shove|punch|hit|slap|kick|tackle|attack|fight|knock|trip|wrestle|throw|smash|shatter|break|crush|destroy|toss|hurl|drop|burn|spill|splash|pour|tear|rip|flip|threaten|point|aim|stab|shoot|choke|tie|arrest|hug|embrace|cuddle|wrap|kiss|lean|touch|stroke|dance|take|grab|squeeze|reach|shake|comfort|wipe|pat|run|walk|storm|jump|climb|back away|turn|follow|sneak|chase|hide|crouch|duck|search|examine|inspect|open|pick|dig|dial|film|record|give|hand|pass|drink|eat|sip|swallow|cook|laugh|tickle|sing|wink|scream|bang|slam|clap|whistle|pull|lift|carry|catch|cut|light|sit|stand|kneel|fall|faint|cry|draw|write|steal|push|press|block|lock|unlock|set|put|lie down|leave|snatch|pretend|smile|nod|step|stare|look"
    private val opening = Regex("^(i |then i |i'll |i will |i just |quickly |slowly |suddenly |and |then )*(quickly |slowly |suddenly |gently |angrily )*($DO)(?![a-z])")

    private fun low(t: String) = t.trim().lowercase().replace('’', '\'')

    /** Whether these words, typed while a character waits for an answer, describe a deed. "Leave me alone" and "open up to me" are talk. */
    fun deed(typed: String): Boolean {
        val t = low(typed)
        if (t.startsWith("*") || t.startsWith("(")) return true
        if (t.endsWith("?") || t.startsWith("\"") || Regex("(?<![a-z])(me|please|you should|you must|let's)(?![a-z])").containsMatchIn(t)) return false
        if (!opening.containsMatchIn(t)) return false
        // Orders to the other person start with the bare verb and have no one else in them. "Run!" is talk, "run out the door" is a deed.
        return t.startsWith("i ") || t.startsWith("i'll") || Regex("(?<![a-z])(him|her|them|his|the|my|a|an|out|away|down|up|over)(?![a-z])").containsMatchIn(t)
    }

    /** The filmed action that is closest to these words, or null when none of them fits. */
    fun of(typed: String): String? = low(typed).let { t -> filmed.mapNotNull { (k, r) -> r.find(t)?.let { k to it.range.first } }.minByOrNull { it.second }?.first }

    val all = filmed.map { it.first }

    /** What a character says after an action when no model is there to write it. */
    fun answer(act: String?, turn: Int): Pair<String, Original.Kind> = when (act) {
        "shove" -> listOf("What is wrong with you? You could have hurt me.", "Do that again, and we are finished.")[turn % 2] to Original.Kind.COLD
        "break" -> listOf("Do you have any idea what you just did?", "Well. There is no putting that back together.")[turn % 2] to Original.Kind.COLD
        "threat" -> listOf("Easy. Nobody has to get hurt. Tell me what you want.", "You don't want to do this. I can see it in your hands.")[turn % 2] to Original.Kind.COLD
        "embrace" -> listOf("I didn't know how much I needed that.", "Don't let go yet. Just one more second.")[turn % 2] to Original.Kind.WARM
        "near" -> listOf("You really do pick your moments.", "Careful. I might start to believe you.")[turn % 2] to Original.Kind.WARM
        "hand" -> listOf("Your hands are freezing. Are you as scared as I am?", "All right. Together, then.")[turn % 2] to Original.Kind.WARM
        "comfort" -> listOf("Thank you. Nobody has done that for me in a long time.", "I'm all right. I will be. Stay a minute.")[turn % 2] to Original.Kind.WARM
        "leave" -> listOf("Wait. Please. If you go now, you will never know the rest.", "Don't you walk away from this!")[turn % 2] to Original.Kind.OTHER
        "come" -> listOf("This way. Quickly, and stay close to me.", "All right. But if it goes wrong, you run.")[turn % 2] to Original.Kind.OTHER
        "hush" -> listOf("Did you hear that? Somebody is out there.", "Don't move. Don't even breathe.")[turn % 2] to Original.Kind.OTHER
        "search" -> listOf("What are you looking for? Oh. I had hoped you wouldn't find that.", "Look closer. It is not what it seems.")[turn % 2] to Original.Kind.OTHER
        "call" -> listOf("Put that away. If they hear about this, it is over for both of us.", "Who are you calling?")[turn % 2] to Original.Kind.COLD
        "give" -> listOf("Where did you get this?", "For me? You shouldn't trust me with that.")[turn % 2] to Original.Kind.WARM
        "drink" -> listOf("To bad decisions, then.", "You drink like someone with a secret.")[turn % 2] to Original.Kind.WARM
        "laugh" -> listOf("How can you laugh now? No, don't stop. I needed it.", "You are impossible. You know that?")[turn % 2] to Original.Kind.WARM
        "shout" -> listOf("Keep your voice down. They will hear you.", "Shouting at me won't change what happened.")[turn % 2] to Original.Kind.COLD
        else -> listOf("I did not see that coming.", "You never do what I expect.")[turn % 2] to Original.Kind.OTHER
    }
}
