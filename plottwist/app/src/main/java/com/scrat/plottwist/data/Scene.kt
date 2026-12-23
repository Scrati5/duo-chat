package com.scrat.plottwist.data

/** Turns the viewer's own words into directions for the AI video model. */
object Scene {
    private val blocked = Regex("(?<![a-z])(nud(e|ity|es)|naked|topless|undress\\w*|strip(s|ped|ping)?|sex\\w*|porn\\w*|nsfw|orgasm\\w*|moan\\w*|erotic\\w*|genital\\w*|penis|vagina|breasts?|boobs?|nipples?|fuck\\w*|cum|horny|lingerie|rap(e|es|ed|ing)|child(ren)?|kids?|minors?|teen\\w*|underage|toddler|bab(y|ies)|schoolgirl|schoolboy|gore|behead\\w*|dismember\\w*)(?![a-z])", RegexOption.IGNORE_CASE)

    /** The show stays PG-13, so some lines change the story without being filmed. */
    fun filmable(typed: String) = !blocked.containsMatchIn(typed)

    /** Which picture of the cast the new scene starts from. */
    fun from(show: Show, typed: String): Visual {
        val m = Intents.read(typed, show)
        // "him" can mean either man. The one standing next to the hero is the better guess.
        val near = m.target == Role.LOVE || (m.target == null && Regex(if (show.love.gender == 'm') "\\b(him|his|he)\\b" else "\\b(her|she)\\b", RegexOption.IGNORE_CASE).containsMatchIn(typed))
        return if (near && m.spoken == null && show.hasTwoShot) Visual.TWO else Visual.HERO
    }

    fun prompt(show: Show, typed: String): String {
        val m = Intents.read(typed, show); val h = show.hero
        val cast = if (from(show, typed) == Visual.TWO) "The picture shows ${h.short}, ${who(h)}, and ${show.love.short}, ${who(show.love)}."
            else "The picture shows ${h.short}, ${who(h)}." + (if (m.target == Role.VILLAIN) " ${show.villain.short} is ${who(show.villain)}." else if (m.target == Role.LOVE) " ${show.love.short} is ${who(show.love)}." else "")
        val act = if (m.spoken != null) "${h.short} looks furious and determined and says out loud: \"${m.spoken.take(110)}\"" else "${h.short} does this, clearly and with big emotion: ${typed.trim().trimEnd('.').take(260)}."
        return "$cast The scene continues from this picture. $act${if (from(show, typed) == Visual.TWO) " ${show.love.short} reacts strongly." else ""} Nobody else is there unless the action needs them. Live-action television drama for ${show.genre.label.lowercase()}, everyone is a fully clothed adult, realistic, cinematic light, natural acting, clear voices, no captions."
    }

    /** The same for an original, where the viewer's own eyes are the camera. */
    fun seen(o: Original, w: Char, typed: String): String {
        val p = o.cast.getValue(w)
        return "First-person point of view, the camera is the viewer's own eyes and keeps moving naturally with them. The picture shows ${p.name}, a ${p.look}. The scene continues from this picture in one take. " +
            "The viewer does this now: \"${typed.trim().trim('*', '"', '(', ')').take(260)}\". The viewer's own hands come into the picture when the action needs them, the action is clearly seen from start to finish, and it changes the place. " +
            "The person in front of the viewer reacts at once with the whole body and face. Nobody speaks, only real sounds of the action, breathing and the room. Live-action television drama, everyone is a fully clothed adult, realistic, cinematic light, natural acting, no captions."
    }

    // The clothes in the picture can differ from the written look, so only age, origin and hair are described.
    private fun who(p: Person): String {
        val look = p.look.split(", wearing")[0].trim()
        return if (look.isBlank()) if (p.gender == 'm') "a man" else "a woman" else "the $look"
    }
}
