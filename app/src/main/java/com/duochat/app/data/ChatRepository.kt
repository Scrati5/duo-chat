package com.duochat.app.data

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class ChatRepository {
    private val db = FirebaseFirestore.getInstance()

    fun users(): Flow<List<UserProfile>> = callbackFlow {
        val reg = db.collection("users").addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(TAG, "users listener", err)
                return@addSnapshotListener
            }
            trySend(snap?.documents?.mapNotNull { it.toUser() } ?: emptyList())
        }
        awaitClose { reg.remove() }
    }

    fun user(uid: String): Flow<UserProfile?> = callbackFlow {
        val reg = db.collection("users").document(uid).addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w(TAG, "user listener", err)
                return@addSnapshotListener
            }
            trySend(snap?.toUser())
        }
        awaitClose { reg.remove() }
    }

    fun chats(myUid: String): Flow<List<ChatSummary>> = callbackFlow {
        // No orderBy here on purpose: array-contains + orderBy would need a composite index.
        val reg = db.collection("chats").whereArrayContains("participants", myUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "chats listener", err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { d ->
                    @Suppress("UNCHECKED_CAST")
                    val participants = d.get("participants") as? List<String> ?: return@mapNotNull null
                    val other = participants.firstOrNull { it != myUid } ?: return@mapNotNull null
                    ChatSummary(
                        chatId = d.id,
                        otherUid = other,
                        lastMessage = d.getString("lastMessage").orEmpty(),
                        lastSenderId = d.getString("lastSenderId").orEmpty(),
                        updatedAt = d.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: 0L,
                    )
                } ?: emptyList()
                trySend(list.sortedByDescending { it.updatedAt })
            }
        awaitClose { reg.remove() }
    }

    fun messages(chatId: String): Flow<List<Message>> = callbackFlow {
        val reg = db.collection("chats").document(chatId).collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(500)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "messages listener", err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.map { d ->
                    Message(
                        id = d.id,
                        senderId = d.getString("senderId").orEmpty(),
                        text = d.getString("text").orEmpty(),
                        imageData = d.getString("imageData"),
                        createdAt = d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.toDate()?.time ?: System.currentTimeMillis(),
                        pending = d.metadata.hasPendingWrites(),
                    )
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    /**
     * Writes the message and updates the chat summary atomically. Firestore applies it to the local
     * cache immediately (so it shows as "sending"), and this suspends until the server confirms.
     */
    suspend fun sendMessage(chatId: String, senderId: String, text: String, imageData: String?) {
        val chatRef = db.collection("chats").document(chatId)
        val msgRef = chatRef.collection("messages").document()
        val preview = when {
            imageData != null && text.isNotBlank() -> "📷 $text"
            imageData != null -> "📷 Photo"
            else -> text
        }
        val batch = db.batch()
        batch.set(
            chatRef,
            mapOf(
                "participants" to chatId.split("_"),
                "lastMessage" to preview.take(120),
                "lastSenderId" to senderId,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        )
        val data = hashMapOf<String, Any>(
            "senderId" to senderId,
            "text" to text,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        if (imageData != null) data["imageData"] = imageData
        batch.set(msgRef, data)
        batch.commit().await()
    }

    suspend fun deleteMessage(chatId: String, messageId: String) {
        db.collection("chats").document(chatId).collection("messages").document(messageId).delete().await()
    }

    private fun DocumentSnapshot.toUser(): UserProfile? {
        if (!exists()) return null
        return UserProfile(
            uid = id,
            displayName = getString("displayName") ?: getString("email")?.substringBefore('@') ?: "Someone",
            email = getString("email").orEmpty(),
            avatarColor = getLong("avatarColor") ?: 0xFF6750A4,
        )
    }

    companion object {
        private const val TAG = "ChatRepository"
    }
}
