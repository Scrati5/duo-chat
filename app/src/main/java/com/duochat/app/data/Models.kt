package com.duochat.app.data

data class UserProfile(
    val uid: String,
    val displayName: String,
    val email: String,
    val avatarColor: Long,
)

data class Message(
    val id: String,
    val senderId: String,
    val text: String,
    val imageData: String?,
    val createdAt: Long,
    val pending: Boolean,
)

data class ChatSummary(
    val chatId: String,
    val otherUid: String,
    val lastMessage: String,
    val lastSenderId: String,
    val updatedAt: Long,
)

/** Deterministic id for a 1:1 chat. Firebase uids never contain '_', so security rules can split it. */
fun chatIdFor(a: String, b: String): String = if (a < b) "${a}_$b" else "${b}_$a"
