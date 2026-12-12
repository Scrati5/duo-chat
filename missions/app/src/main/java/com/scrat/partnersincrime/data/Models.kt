package com.scrat.partnersincrime.data

enum class RewardCategory(val key: String, val label: String, val emoji: String, val color: Long, val presets: List<String>) {
    AFFECTION(
        "affection", "Affection", "❤️", 0xFFFF4F8B,
        listOf("Long hug", "10 kisses", "Cuddle session", "Back massage (15 min)", "Foot rub", "Love note", "Slow dance", "Compliment shower"),
    ),
    TIME(
        "time", "Time together", "⏳", 0xFF4AA8FF,
        listOf("Date night, your pick", "Movie night, your pick", "Sunset walk", "Breakfast in bed", "Phone-free evening", "Game night", "Picnic", "Day trip"),
    ),
    CHORES(
        "chores", "Chores", "🧹", 0xFF57D163,
        listOf("I do the dishes", "I cook dinner", "I do the laundry", "I clean the bathroom", "Trash duty for a week", "I make the bed for a week", "I run your errand", "Car wash"),
    ),
    TREAT(
        "treat", "Treats", "🍩", 0xFFFFC93C,
        listOf("Your favourite snack", "Coffee run", "Dessert of your choice", "Takeout, your pick", "Flowers", "Surprise gift"),
    ),
    CUSTOM("custom", "Custom", "⭐", 0xFFB388FF, emptyList());

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

object MissionStatus {
    const val ACTIVE = "active"
    const val DONE = "done"           // completed, reward owed by the creator
    const val REDEEMED = "redeemed"   // reward delivered
    const val CANCELLED = "cancelled"
}

data class Mission(
    val id: String,
    val title: String,
    val briefing: String,
    val creatorUid: String,
    val assigneeUid: String,
    val rewardCategory: RewardCategory,
    val rewardText: String,
    val difficulty: Int,
    val lat: Double?,
    val lng: Double?,
    val radiusM: Int,
    val mustBeThere: Boolean,
    val deadlineMs: Long?,
    val status: String,
    val createdMs: Long,
    val completedMs: Long?,
    val cashInMs: Long?,
    val redeemedMs: Long?,
) {
    val hasLocation get() = lat != null && lng != null
    val points get() = pointsFor(difficulty)
    val isActive get() = status == MissionStatus.ACTIVE
    val rewardOwed get() = status == MissionStatus.DONE

    companion object {
        fun pointsFor(difficulty: Int) = when (difficulty) { 1 -> 100; 2 -> 250; else -> 500 }
    }
}

data class NewMission(
    val title: String,
    val briefing: String,
    val rewardCategory: RewardCategory,
    val rewardText: String,
    val difficulty: Int,
    val lat: Double?,
    val lng: Double?,
    val radiusM: Int,
    val mustBeThere: Boolean,
    val deadlineMs: Long?,
)

data class Profile(val uid: String, val name: String, val email: String)

data class Couple(val id: String, val me: Profile, val partner: Profile)

data class Presence(val uid: String, val lat: Double, val lng: Double, val heading: Float, val updatedMs: Long)
