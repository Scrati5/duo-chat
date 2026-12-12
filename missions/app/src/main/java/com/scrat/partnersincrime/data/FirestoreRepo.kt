package com.scrat.partnersincrime.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class FirestoreRepo : Repo {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    override val isDemo = false

    override val authState: Flow<String?> = callbackFlow {
        val l = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(l)
        awaitClose { auth.removeAuthStateListener(l) }
    }

    private fun myProfile(): Profile {
        val u = auth.currentUser!!
        return Profile(u.uid, u.displayName?.takeIf { it.isNotBlank() } ?: (u.email ?: "Me").substringBefore('@'), u.email ?: "")
    }

    override fun pairState(uid: String): Flow<PairState> = callbackFlow {
        trySend(PairState.Loading)
        val reg = db.collection("couples").whereArrayContains("participants", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                val me = myProfile()
                val doc = snap?.documents?.firstOrNull()
                if (doc == null) { trySend(PairState.Unpaired(me)); return@addSnapshotListener }
                @Suppress("UNCHECKED_CAST")
                val parts = doc.get("participants") as? List<String> ?: emptyList()
                val partnerUid = parts.firstOrNull { it != uid } ?: uid
                @Suppress("UNCHECKED_CAST")
                val names = doc.get("names") as? Map<String, String> ?: emptyMap()
                @Suppress("UNCHECKED_CAST")
                val emails = doc.get("emails") as? Map<String, String> ?: emptyMap()
                val partner = Profile(partnerUid, names[partnerUid] ?: "Partner", emails[partnerUid] ?: "")
                trySend(PairState.Paired(Couple(doc.id, me.copy(name = names[uid] ?: me.name), partner)))
            }
        awaitClose { reg.remove() }
    }

    override fun missions(coupleId: String): Flow<List<Mission>> = callbackFlow {
        val reg = db.collection("couples").document(coupleId).collection("missions")
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.documents?.mapNotNull { it.toMission() }?.sortedByDescending { it.createdMs } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    override fun presence(coupleId: String, uid: String): Flow<Presence?> = callbackFlow {
        val reg = db.collection("couples").document(coupleId).collection("presence").document(uid)
            .addSnapshotListener { d, err ->
                if (err != null) { trySend(null); return@addSnapshotListener }
                if (d == null || !d.exists() || d.getBoolean("sharing") != true) { trySend(null); return@addSnapshotListener }
                val lat = d.getDouble("lat"); val lng = d.getDouble("lng")
                if (lat == null || lng == null) trySend(null)
                else trySend(Presence(uid, lat, lng, (d.getDouble("heading") ?: 0.0).toFloat(), d.ms("updatedAt") ?: 0L))
            }
        awaitClose { reg.remove() }
    }

    override suspend fun signIn(email: String, password: String) {
        val user = auth.signInWithEmailAndPassword(email.trim(), password).await().user ?: error("Sign in failed")
        val doc = db.collection("users").document(user.uid).get().await()
        if (!doc.exists()) writeProfile(user.uid, user.displayName ?: email.substringBefore('@'), email.trim())
    }

    override suspend fun signInWithGoogle(idToken: String) {
        val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user
            ?: error("Google sign-in failed")
        val doc = db.collection("users").document(user.uid).get().await()
        if (!doc.exists()) writeProfile(user.uid, user.displayName ?: (user.email ?: "Me").substringBefore('@'), user.email ?: "")
    }

    override suspend fun signUp(name: String, email: String, password: String) {
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user ?: error("Sign up failed")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        writeProfile(user.uid, name.trim(), email.trim())
    }

    override suspend fun sendPasswordReset(email: String) { auth.sendPasswordResetEmail(email.trim()).await() }
    override fun signOut() = auth.signOut()

    // Same users/{uid} shape as the Duo app, so accounts are shared between the two.
    private suspend fun writeProfile(uid: String, name: String, email: String) {
        db.collection("users").document(uid).set(
            mapOf(
                "uid" to uid, "displayName" to name, "email" to email, "emailLower" to email.lowercase(),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    override suspend fun pairWith(me: Profile, partnerEmail: String) {
        val q = db.collection("users").whereEqualTo("emailLower", partnerEmail.trim().lowercase()).limit(1).get().await()
        val p = q.documents.firstOrNull() ?: error("No account with that email yet. Ask them to install the app and sign up first.")
        if (p.id == me.uid) error("That's your own email.")
        val partnerName = p.getString("displayName") ?: partnerEmail.substringBefore('@')
        val id = pairId(me.uid, p.id)
        db.collection("couples").document(id).set(
            mapOf(
                "participants" to listOf(me.uid, p.id),
                "names" to mapOf(me.uid to me.name, p.id to partnerName),
                "emails" to mapOf(me.uid to me.email, p.id to (p.getString("email") ?: partnerEmail.trim())),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    override suspend fun unpair(coupleId: String) {
        db.collection("couples").document(coupleId).delete().await()
    }

    private fun missionRef(c: String, m: String) = db.collection("couples").document(c).collection("missions").document(m)

    override suspend fun createMission(couple: Couple, m: NewMission) {
        val ref = db.collection("couples").document(couple.id).collection("missions").document()
        ref.set(
            mapOf(
                "title" to m.title, "briefing" to m.briefing,
                "creatorUid" to couple.me.uid, "assigneeUid" to couple.partner.uid,
                "rewardCategory" to m.rewardCategory.key, "rewardText" to m.rewardText,
                "difficulty" to m.difficulty, "points" to Mission.pointsFor(m.difficulty),
                "lat" to m.lat, "lng" to m.lng, "radiusM" to m.radiusM, "mustBeThere" to m.mustBeThere,
                "deadline" to m.deadlineMs?.let { Timestamp(java.util.Date(it)) },
                "status" to MissionStatus.ACTIVE,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    override suspend fun complete(coupleId: String, missionId: String, lat: Double?, lng: Double?) {
        missionRef(coupleId, missionId).update(
            mapOf("status" to MissionStatus.DONE, "completedAt" to FieldValue.serverTimestamp(), "completedLat" to lat, "completedLng" to lng),
        ).await()
    }

    override suspend fun cashIn(coupleId: String, missionId: String) {
        missionRef(coupleId, missionId).update("cashInAt", FieldValue.serverTimestamp()).await()
    }

    override suspend fun redeem(coupleId: String, missionId: String) {
        missionRef(coupleId, missionId).update(mapOf("status" to MissionStatus.REDEEMED, "redeemedAt" to FieldValue.serverTimestamp())).await()
    }

    override suspend fun cancel(coupleId: String, missionId: String) {
        missionRef(coupleId, missionId).update("status", MissionStatus.CANCELLED).await()
    }

    override suspend fun publishPresence(coupleId: String, uid: String, lat: Double, lng: Double, heading: Float) {
        db.collection("couples").document(coupleId).collection("presence").document(uid).set(
            mapOf("lat" to lat, "lng" to lng, "heading" to heading.toDouble(), "sharing" to true, "updatedAt" to FieldValue.serverTimestamp()),
        ).await()
    }

    override suspend fun clearPresence(coupleId: String, uid: String) {
        db.collection("couples").document(coupleId).collection("presence").document(uid)
            .set(mapOf("sharing" to false, "updatedAt" to FieldValue.serverTimestamp())).await()
    }
}

private fun DocumentSnapshot.ms(field: String): Long? = getTimestamp(field)?.toDate()?.time

/** Pending server timestamps read as null locally, so fall back to "now" for freshly written docs. */
fun DocumentSnapshot.toMission(): Mission? {
    val title = getString("title") ?: return null
    return Mission(
        id = id,
        title = title,
        briefing = getString("briefing") ?: "",
        creatorUid = getString("creatorUid") ?: "",
        assigneeUid = getString("assigneeUid") ?: "",
        rewardCategory = RewardCategory.of(getString("rewardCategory")),
        rewardText = getString("rewardText") ?: "",
        difficulty = (getLong("difficulty") ?: 1L).toInt(),
        lat = getDouble("lat"),
        lng = getDouble("lng"),
        radiusM = (getLong("radiusM") ?: 75L).toInt(),
        mustBeThere = getBoolean("mustBeThere") ?: false,
        deadlineMs = ms("deadline"),
        status = getString("status") ?: MissionStatus.ACTIVE,
        createdMs = ms("createdAt") ?: System.currentTimeMillis(),
        completedMs = ms("completedAt") ?: if (getString("status") == MissionStatus.DONE && contains("completedAt")) System.currentTimeMillis() else null,
        cashInMs = ms("cashInAt") ?: if (contains("cashInAt")) System.currentTimeMillis() else null,
        redeemedMs = ms("redeemedAt"),
    )
}
