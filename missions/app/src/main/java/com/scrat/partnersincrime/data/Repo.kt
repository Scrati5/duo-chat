package com.scrat.partnersincrime.data

import kotlinx.coroutines.flow.Flow

sealed interface PairState {
    data object Loading : PairState
    data class Unpaired(val me: Profile) : PairState
    data class Paired(val couple: Couple) : PairState
}

/** Everything the UI needs from the backend. FirestoreRepo is the real one; DemoRepo runs offline. */
interface Repo {
    val isDemo: Boolean
    /** uid of the signed-in user, or null. */
    val authState: Flow<String?>
    fun pairState(uid: String): Flow<PairState>
    fun missions(coupleId: String): Flow<List<Mission>>
    fun presence(coupleId: String, uid: String): Flow<Presence?>

    suspend fun signIn(email: String, password: String)
    suspend fun signInWithGoogle(idToken: String)
    suspend fun signUp(name: String, email: String, password: String)
    suspend fun sendPasswordReset(email: String)
    fun signOut()

    suspend fun pairWith(me: Profile, partnerEmail: String)
    suspend fun unpair(coupleId: String)

    suspend fun createMission(couple: Couple, m: NewMission)
    suspend fun complete(coupleId: String, missionId: String, lat: Double?, lng: Double?)
    suspend fun cashIn(coupleId: String, missionId: String)
    suspend fun redeem(coupleId: String, missionId: String)
    suspend fun cancel(coupleId: String, missionId: String)

    suspend fun publishPresence(coupleId: String, uid: String, lat: Double, lng: Double, heading: Float)
    suspend fun clearPresence(coupleId: String, uid: String)
}

fun pairId(a: String, b: String) = listOf(a, b).sorted().joinToString("_")
