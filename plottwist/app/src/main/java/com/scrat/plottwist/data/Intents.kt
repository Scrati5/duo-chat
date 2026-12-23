package com.scrat.plottwist.data

/** What the viewer's typed line is trying to do. */
enum class Intent { CONFRONT, LIE, RUN, ROMANCE, FORGIVE, REVENGE, INVESTIGATE, CONFESS, BARGAIN, TRUST, REFUSE, FIGHT, PROTECT, EXPOSE, WAIT, JOKE, OTHER }

data class Move(val intent: Intent, val target: Role?, val spoken: String?, val raw: String)

object Intents {
    // Longest and most specific cues score higher.
    private val cues: Map<Intent, List<String>> = mapOf(
        Intent.CONFRONT to listOf("confront", "ask",  "accuse", "demand", "call out", "call him out", "call her out", "ask why", "tell me the truth", "how dare", "yell", "shout", "scream", "face him", "face her", "explain yourself", "slap", "look in the eye", "question", "answer me", "why did you", "liar"),
        Intent.LIE to listOf("lie", "pretend", "fake", "bluff", "deny", "trick", "deceive", "make up", "cover story", "play dumb", "act like", "disguise", "manipulate", "false name", "swap", "hide the truth"),
        Intent.RUN to listOf("run", "escape", "leave", "flee", "get out", "hide", "drive away", "walk away", "walk out", "disappear", "go home", "sneak out", "storm out", "quit", "jump out", "slip away", "get away", "back away"),
        Intent.ROMANCE to listOf("kiss", "love", "flirt", "hold hand", "hug", "embrace", "dance", "date", "marry", "propose", "touch", "romance", "seduce", "hold him", "hold her", "in love", "closer", "sleep next"),
        Intent.FORGIVE to listOf("forgive", "sorry", "apolog", "make peace", "second chance", "let it go", "understand", "comfort", "move on", "mercy", "spare"),
        Intent.REVENGE to listOf("revenge", "destroy", "ruin", "payback", "make him pay", "make her pay", "make them pay", "get even", "sabotage", "crush", "burn", "frame", "poison", "take everything", "bankrupt", "bring down", "take down", "trap", "against him", "against her", "use it against", "against"),
        Intent.INVESTIGATE to listOf("investigat", "search", "look for", "look at", "look inside", "follow", "find out", "dig", "spy", "open", "read", "examine", "inspect", "check", "clue", "evidence", "track", "listen", "snoop", "hack", "study", "explore", "go to", "peek", "trace", "chase", "go through"),
        Intent.CONFESS to listOf("confess", "tell the truth", "admit", "reveal", "come clean", "tell him", "tell her", "tell them", "tell everyone who i", "show who i", "the truth about me", "my secret"),
        Intent.BARGAIN to listOf("deal", "bargain", "offer", "negotiate", "trade", "pay", "bribe", "blackmail", "agree if", "contract", "threaten", "buy", "propose a", "sell", "exchange", "terms"),
        Intent.TRUST to listOf("trust", "believe", "accept", "agree", "say yes", "go with", "join", "work together", "team up", "ask for help", "stay", "take his hand", "take her hand", "ally", "follow the plan"),
        Intent.REFUSE to listOf("refuse", "reject", "say no", "decline", "tear up", "rip up", "throw it", "never", "break up", "push him away", "push her away", "ignore", "turn down", "dump", "divorce"),
        Intent.FIGHT to listOf("fight", "punch", "attack", "hit", "kick", "shoot", "stab", "tackle", "grab", "kill", "weapon", "gun", "knife", "sword", "break the", "smash", "bite", "wrestle", "push", "knock", "throw", "steal", "charge"),
        Intent.PROTECT to listOf("protect", "save", "rescue", "defend", "shield", "help", "warn", "stand in front", "take the blame", "sacrifice", "heal", "carry", "guard"),
        Intent.EXPOSE to listOf("expose", "in front of everyone", "publicly", "public", "tell everyone", "announce", "press", "police", "reporter", "livestream", "live stream", "microphone", "broadcast", "post it", "call the cops", "play the recording", "news"),
        Intent.WAIT to listOf("wait", "say nothing", "silent", "silence", "stay quiet", "watch", "do nothing", "stand still", "think", "breathe", "sleep on it"),
        Intent.JOKE to listOf("joke", "laugh", "sing", "smile", "eat", "pizza", "make fun", "prank", "tease", "wink", "dance badly", "cook", "drink", "party", "order food"),
    )
    private val cueRegex: List<Triple<Intent, Regex, Int>> = cues.flatMap { (i, l) ->
        l.map { c -> Triple(i, Regex("(?<![a-z])" + Regex.escape(c) + "(?:s|es|d|ed|ing|er|ize|ise|e)?" + (if (c.length <= 4) "(?![a-z])" else "")), 2 + c.length / 3 + 3 * c.count { it == ' ' }) }
    }
    private val negated = Regex("(?<![a-z])(don't|do not|dont|never|won't|will not|refuse to|not)\\s+(\\w+\\s+)?")

    fun read(raw: String, show: Show): Move {
        val text = raw.trim()
        val low = text.lowercase().replace('’', '\'')
        val scores = HashMap<Intent, Int>()
        for ((i, r, w) in cueRegex) {
            val m = r.find(low) ?: continue
            val before = low.substring(maxOf(0, m.range.first - 14), m.range.first)
            val neg = negated.containsMatchIn("$before ") && i !in setOf(Intent.REFUSE, Intent.WAIT)
            val target = if (!neg) i else opposite(i)
            // Earlier words carry the main action.
            val early = if (m.range.first < 14) 2 else 0
            scores.merge(target, w + early, Int::plus)
        }
        val intent = scores.maxWithOrNull(compareBy<Map.Entry<Intent, Int>>({ it.value }, { -it.key.ordinal }))?.key ?: Intent.OTHER
        return Move(intent, target(low, show), spoken(text), text)
    }

    private fun opposite(i: Intent) = when (i) {
        Intent.TRUST, Intent.FORGIVE, Intent.ROMANCE, Intent.BARGAIN -> Intent.REFUSE
        Intent.RUN -> Intent.TRUST
        Intent.CONFESS, Intent.EXPOSE -> Intent.LIE
        Intent.FIGHT, Intent.REVENGE, Intent.CONFRONT -> Intent.FORGIVE
        else -> Intent.WAIT
    }

    private fun target(low: String, s: Show): Role? {
        fun hit(p: Person) = p.name.lowercase().split(" ").any { it.length > 2 && Names.short(it).lowercase() == it && Regex("(?<![a-z])" + Regex.escape(it) + "(?![a-z])").containsMatchIn(low) && it !in setOf("the", "of") } ||
            low.contains(p.short.lowercase())
        val l = hit(s.love); val v = hit(s.villain)
        if (l && !v) return Role.LOVE
        if (v && !l) return Role.VILLAIN
        if (l) return if (low.indexOf(s.love.short.lowercase()) <= low.indexOf(s.villain.short.lowercase())) Role.LOVE else Role.VILLAIN
        val him = Regex("(?<![a-z])(him|he|his)(?![a-z])").containsMatchIn(low)
        val her = Regex("(?<![a-z])(her|she|hers)(?![a-z])").containsMatchIn(low)
        if (him != her) {
            val g = if (him) 'm' else 'f'
            if (s.love.gender == g && s.villain.gender != g) return Role.LOVE
            if (s.villain.gender == g && s.love.gender != g) return Role.VILLAIN
        }
        return null
    }

    private val actionStart = Regex("^(i|we|let's|lets|he|she|they|my character|then)\\s+(\\w+)", RegexOption.IGNORE_CASE)
    private val speechVerbs = setOf("am", "love", "hate", "want", "need", "know", "never", "don't", "can't", "won't", "will", "trust", "believe", "forgive", "was", "have", "think", "miss", "swear", "promise", "could", "should", "would", "did", "didn't", "are", "were", "do", "loved", "knew")

    /** If the viewer typed dialogue, return the words the hero should say. */
    fun spoken(text: String): String? {
        Regex("[\"“]([^\"”]{2,})[\"”]").find(text)?.let { return it.groupValues[1].trim() }
        val say = Regex("^(?:i\\s+)?(?:say|tell (?:him|her|them)|shout|whisper|yell|scream|reply|answer)[:,]\\s*(.{2,})$", RegexOption.IGNORE_CASE).find(text)
        if (say != null) return say.groupValues[1].trim()
        val a = actionStart.find(text)
        val second = Regex("(?<![a-z])(you|your|you're)(?![a-z])", RegexOption.IGNORE_CASE).containsMatchIn(text)
        if (second) return text
        if (a != null) return if (a.groupValues[1].equals("i", true) && a.groupValues[2].lowercase() in speechVerbs) text else null
        if (Regex("^(i'm|i'll|i've|i'd|no\\b|yes\\b|please|stop|why|what|how|who)", RegexOption.IGNORE_CASE).containsMatchIn(text)) return text
        return null
    }
}
