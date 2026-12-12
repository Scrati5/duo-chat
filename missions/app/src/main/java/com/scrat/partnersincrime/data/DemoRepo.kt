package com.scrat.partnersincrime.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** Offline sandbox: a fake partner who posts missions and completes yours after a short delay. */
class DemoRepo : Repo {
    override val isDemo = true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val me = Profile("me", "You", "you@example.com")
    private val partner = Profile("partner", "Alex", "alex@example.com")
    private val couple = Couple(pairId(me.uid, partner.uid), me, partner)
    private val list = MutableStateFlow<List<Mission>>(emptyList())
    private val partnerPos = MutableStateFlow<Presence?>(null)
    private var seeded = false
    private var counter = 0

    override val authState: Flow<String?> = MutableStateFlow(me.uid)
    override fun pairState(uid: String): Flow<PairState> = MutableStateFlow(PairState.Paired(couple))
    override fun missions(coupleId: String): Flow<List<Mission>> = list
    override fun presence(coupleId: String, uid: String): Flow<Presence?> = partnerPos.map { it }

    /** Called once the first location fix (or fallback) is known, so demo blips land around the player. */
    fun seedAround(lat: Double, lng: Double) {
        if (seeded) return
        seeded = true
        val now = System.currentTimeMillis()
        fun off(m: Double, deg: Double): Pair<Double, Double> {
            val r = Math.toRadians(deg)
            return lat + (m * cos(r)) / 111_320.0 to lng + (m * sin(r)) / (111_320.0 * cos(Math.toRadians(lat)))
        }
        val a = off(350.0, 40.0); val b = off(900.0, 200.0); val c = off(1600.0, 300.0)
        list.value = listOf(
            m("Coffee Run", "Grab my usual from the cafe on the corner and bring it back warm. No witnesses.", RewardCategory.AFFECTION, "Back massage (15 min)", 1, a, 60, true, now - 600_000, partner.uid, me.uid),
            m("The Laundry Job", "Two loads. Fold everything. Socks must be paired. This is not a drill.", RewardCategory.TIME, "Movie night, your pick", 2, null, 0, false, now - 3_600_000, partner.uid, me.uid),
            m("Flower Drop", "Pick up a bouquet at the market and hide it somewhere I'll find it tonight.", RewardCategory.CHORES, "I cook dinner", 3, b, 120, true, now - 7_200_000, partner.uid, me.uid),
            m("Sunset Recon", "Find us a new spot to watch the sunset. Report back with a photo.", RewardCategory.TREAT, "Dessert of your choice", 2, c, 150, false, now - 9_000_000, me.uid, partner.uid),
            m("Trash Duty", "Take the bins out before the truck comes.", RewardCategory.AFFECTION, "10 kisses", 1, null, 0, false, now - 86_400_000, partner.uid, me.uid)
                .copy(status = MissionStatus.DONE, completedMs = now - 80_000_000),
        )
        scope.launch {
            var t = 0.0
            while (true) {
                t += 0.05
                val p = off(500.0 + 120 * sin(t), 120.0 + 25 * cos(t))
                partnerPos.value = Presence(partner.uid, p.first, p.second, ((t * 40) % 360).toFloat(), System.currentTimeMillis())
                delay(2000)
            }
        }
    }

    private fun m(
        title: String, briefing: String, cat: RewardCategory, reward: String, diff: Int, pos: Pair<Double, Double>?,
        radius: Int, must: Boolean, created: Long, creator: String, assignee: String,
    ) = Mission(
        "demo${counter++}", title, briefing, creator, assignee, cat, reward, diff, pos?.first, pos?.second, radius, must,
        null, MissionStatus.ACTIVE, created, null, null, null,
    )

    override suspend fun signIn(email: String, password: String) {}
    override suspend fun signInWithGoogle(idToken: String) {}
    override suspend fun signUp(name: String, email: String, password: String) {}
    override suspend fun sendPasswordReset(email: String) {}
    override fun signOut() {}
    override suspend fun pairWith(me: Profile, partnerEmail: String) {}
    override suspend fun unpair(coupleId: String) {}

    override suspend fun createMission(couple: Couple, m: NewMission) {
        val id = "demo${counter++}"
        val mission = Mission(
            id, m.title, m.briefing, me.uid, partner.uid, m.rewardCategory, m.rewardText, m.difficulty, m.lat, m.lng,
            m.radiusM, m.mustBeThere, m.deadlineMs, MissionStatus.ACTIVE, System.currentTimeMillis(), null, null, null,
        )
        list.update { listOf(mission) + it }
        scope.launch {
            delay(12_000)
            edit(id) { it.copy(status = MissionStatus.DONE, completedMs = System.currentTimeMillis()) }
        }
    }

    private fun edit(id: String, f: (Mission) -> Mission) = list.update { l -> l.map { if (it.id == id) f(it) else it } }

    override suspend fun complete(coupleId: String, missionId: String, lat: Double?, lng: Double?) =
        edit(missionId) { it.copy(status = MissionStatus.DONE, completedMs = System.currentTimeMillis()) }

    override suspend fun cashIn(coupleId: String, missionId: String) = edit(missionId) { it.copy(cashInMs = System.currentTimeMillis()) }
    override suspend fun redeem(coupleId: String, missionId: String) =
        edit(missionId) { it.copy(status = MissionStatus.REDEEMED, redeemedMs = System.currentTimeMillis()) }
    override suspend fun cancel(coupleId: String, missionId: String) = edit(missionId) { it.copy(status = MissionStatus.CANCELLED) }
    override suspend fun publishPresence(coupleId: String, uid: String, lat: Double, lng: Double, heading: Float) {}
    override suspend fun clearPresence(coupleId: String, uid: String) {}
}
