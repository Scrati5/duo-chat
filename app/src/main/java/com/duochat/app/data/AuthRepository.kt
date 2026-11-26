package com.duochat.app.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class AuthRepository {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    val currentUid: String? get() = auth.currentUser?.uid
    val currentEmail: String? get() = auth.currentUser?.email

    val authState: Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signUp(name: String, email: String, password: String) {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: error("Sign up failed")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        writeProfile(user.uid, name.trim(), email.trim())
    }

    suspend fun signIn(email: String, password: String) {
        val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: error("Sign in failed")
        // Make sure a profile document exists (e.g. if sign-up was interrupted).
        val doc = db.collection("users").document(user.uid).get().await()
        if (!doc.exists()) {
            writeProfile(user.uid, user.displayName ?: email.substringBefore('@'), email.trim())
        }
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun updateDisplayName(name: String) {
        val user = auth.currentUser ?: return
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        db.collection("users").document(user.uid).set(mapOf("displayName" to name.trim()), SetOptions.merge()).await()
    }

    suspend fun updateAvatarColor(color: Long) {
        val uid = currentUid ?: return
        db.collection("users").document(uid).set(mapOf("avatarColor" to color), SetOptions.merge()).await()
    }

    fun signOut() = auth.signOut()

    private suspend fun writeProfile(uid: String, name: String, email: String) {
        val palette = listOf(0xFF6750A4, 0xFF006A6A, 0xFFB3261E, 0xFF7D5260, 0xFF386A20, 0xFF1565C0, 0xFFE65100)
        db.collection("users").document(uid).set(
            mapOf(
                "uid" to uid,
                "displayName" to name,
                "email" to email,
                "emailLower" to email.lowercase(),
                "avatarColor" to palette.random(),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }
}
