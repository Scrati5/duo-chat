package com.scrat.lovequests.data

data class PhaseGuide(
    val phase: Phase,
    val title: String,
    val summary: String,
    val mayFeel: List<String>,
    val doThis: List<String>,
    val avoid: List<String>,
)

/** General, respectful guidance. Every person is different: the best tip is always to ask her. */
object PhaseTips {
    val guides = listOf(
        PhaseGuide(
            Phase.MENSTRUAL, "Her period",
            "Usually the first 3 to 7 days. Energy is often at its lowest and comfort matters most.",
            mayFeel = listOf("Cramps, back pain or headaches", "Tired and low on energy", "Wanting comfort, warmth and rest", "Less up for going out or big plans"),
            doThis = listOf(
                "Ask: \"What would make today easier for you?\"",
                "Heating pad, tea, her comfort snacks, cozy blanket",
                "Take over chores and cooking without being asked",
                "Make sure she has the period products she likes",
                "Offer a gentle back or belly rub (ask first)",
                "Keep plans flexible; a cozy night in is a great date",
            ),
            avoid = listOf(
                "Blaming her mood on her period (\"is it that time?\")",
                "Comments about what or how much she eats",
                "Making her feel guilty for cancelling plans",
                "Acting grossed out about periods",
            ),
        ),
        PhaseGuide(
            Phase.FOLLICULAR, "Follicular phase",
            "After her period until ovulation. Many feel energy, mood and motivation rising.",
            mayFeel = listOf("More energetic and optimistic", "Open to new things and plans", "Creative and focused", "More social"),
            doThis = listOf(
                "Plan something active or new: a hike, a class, a new restaurant",
                "Support her projects and goals; be her hype man",
                "Make social plans with friends together",
                "Great time for planning trips and future stuff together",
            ),
            avoid = listOf("Being a couch potato when she's ready to go", "Shooting down her ideas or plans"),
        ),
        PhaseGuide(
            Phase.OVULATION, "Ovulation",
            "Around the middle of her cycle, a few days. Often a confident, social, affectionate time.",
            mayFeel = listOf("Confident and glowing", "Extra social and talkative", "More affectionate and flirty", "Some feel mild one-sided cramps"),
            doThis = listOf(
                "Plan a proper date night; dress up",
                "Compliment her generously; she may be feeling herself",
                "Be flirty and affectionate",
                "Go somewhere social together",
            ),
            avoid = listOf("Ignoring her when she's dressed up", "Cancelling date plans last minute"),
        ),
        PhaseGuide(
            Phase.LUTEAL, "Luteal phase",
            "After ovulation until her next period. Energy often winds down, and in the last few days some people get PMS.",
            mayFeel = listOf("More tired and wanting cozy time", "More sensitive or easily irritated", "Cravings (salty, sweet, carbs)", "Bloating, sore breasts, trouble sleeping", "Needing more reassurance"),
            doThis = listOf(
                "Extra patience and a soft tone",
                "More reassurance and affection than usual",
                "Keep her favorite snacks stocked",
                "Low-key dates: movies, takeout, a bath",
                "Get her period kit ready before it starts",
                "Take things off her plate",
            ),
            avoid = listOf(
                "Dismissing her feelings as \"just hormones\"",
                "Picking fights over small stuff; let little things go",
                "Teasing about cravings, bloating or mood",
            ),
        ),
    )

    fun of(p: Phase) = guides.first { it.phase == p }

    const val DISCLAIMER = "Predictions are estimates from the dates you log. Every body is different and cycles vary. " +
        "This is not medical advice and must not be used for birth control. The best tip is always to ask her what she needs."
}
