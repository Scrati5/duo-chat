package com.scrat.partnersincrime.ui

import android.app.Application
import android.content.Context
import android.location.Location
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scrat.partnersincrime.data.Couple
import com.scrat.partnersincrime.data.DemoRepo
import com.scrat.partnersincrime.data.FirebaseSetup
import com.scrat.partnersincrime.data.FirestoreRepo
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.data.NewMission
import com.scrat.partnersincrime.data.PairState
import com.scrat.partnersincrime.data.Presence
import com.scrat.partnersincrime.data.Repo
import com.scrat.partnersincrime.location.Geo
import com.scrat.partnersincrime.location.LocationTracker
import com.scrat.partnersincrime.location.Routing
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BannerKind { NEW, PASSED, PARTNER_DONE, CASH_IN, DELIVERED, FAILED }
data class Banner(val kind: BannerKind, val title: String, val subtitle: String, val points: Int = 0)

data class Waypoint(val missionId: String, val points: List<Pair<Double, Double>>)

enum class MapStyle(val label: String) { NIGHT("Night"), DUSK("Dusk"), DAY("Day") }

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("pic", Context.MODE_PRIVATE)

    private val _repo = MutableStateFlow<Repo?>(null)
    val repo: StateFlow<Repo?> = _repo.asStateFlow()

    val uid: StateFlow<String?> = _repo.flatMapLatest { it?.authState ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val pair: StateFlow<PairState> = combineLatest(_repo, uid) { r, u -> if (r == null || u == null) null else r to u }
        .flatMapLatest { p ->
            p?.let { (r, u) -> r.pairState(u).catch { e -> setError(e); emit(PairState.Loading) } } ?: flowOf(PairState.Loading)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PairState.Loading)

    val couple: StateFlow<Couple?> = pair.map { (it as? PairState.Paired)?.couple }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val missions: StateFlow<List<Mission>> = combineLatest(_repo, couple) { r, c -> if (r == null || c == null) null else r to c }
        .flatMapLatest { p ->
            p?.let { (r, c) -> r.missions(c.id).catch { e -> setError(e); emit(emptyList()) } } ?: flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val partnerPresence: StateFlow<Presence?> = combineLatest(_repo, couple) { r, c -> if (r == null || c == null) null else r to c }
        .flatMapLatest { p -> p?.let { (r, c) -> r.presence(c.id, c.partner.uid).catch { emit(null) } } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location.asStateFlow()
    private val _heading = MutableStateFlow(0f)
    val heading: StateFlow<Float> = _heading.asStateFlow()

    val banners = MutableSharedFlow<Banner>(extraBufferCapacity = 8)
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _waypoint = MutableStateFlow<Waypoint?>(null)
    val waypoint: StateFlow<Waypoint?> = _waypoint.asStateFlow()

    private val _mapStyle = MutableStateFlow(MapStyle.entries[prefs.getInt("mapStyle", 0).coerceIn(0, 2)])
    val mapStyle: StateFlow<MapStyle> = _mapStyle.asStateFlow()
    private val _sharing = MutableStateFlow(prefs.getBoolean("sharing", false))
    val sharing: StateFlow<Boolean> = _sharing.asStateFlow()

    private var locJob: Job? = null
    private var headJob: Job? = null

    init {
        when {
            prefs.getBoolean("demo", false) -> _repo.value = DemoRepo()
            FirebaseSetup.isReady(app) -> _repo.value = FirestoreRepo()
        }
        watchTransitions()
        viewModelScope.launch {
            // Live location for the partner, every ~20 s while the app is open and sharing is on.
            while (true) {
                val r = _repo.value; val c = couple.value; val l = _location.value
                if (r != null && c != null && l != null && _sharing.value && !r.isDemo) {
                    runCatching { r.publishPresence(c.id, c.me.uid, l.latitude, l.longitude, _heading.value) }
                }
                delay(20_000)
            }
        }
    }

    fun startDemo() {
        prefs.edit().putBoolean("demo", true).apply()
        _repo.value = DemoRepo()
    }

    fun exitDemo() {
        prefs.edit().putBoolean("demo", false).apply()
        _repo.value = if (FirebaseSetup.isReady(getApplication())) FirestoreRepo() else null
    }

    /** Back to the setup screen (only reachable when no config is baked into the build). */
    fun resetSetup() {
        prefs.edit().putBoolean("demo", false).apply()
        getApplication<Application>().getSharedPreferences("firebase_setup", Context.MODE_PRIVATE).edit().clear().apply()
        _repo.value = null
    }

    fun applySetup(code: String): String? {
        val err = FirebaseSetup.apply(getApplication(), code)
        if (err == null) { prefs.edit().putBoolean("demo", false).apply(); _repo.value = FirestoreRepo() }
        return err
    }

    fun startLocation() {
        val ctx = getApplication<Application>()
        if (locJob == null) locJob = viewModelScope.launch {
            LocationTracker.updates(ctx).catch { }.collect { l ->
                _location.value = l
                (_repo.value as? DemoRepo)?.seedAround(l.latitude, l.longitude)
                if (!_headingFromSensor && l.hasBearing() && l.speed > 1f) _heading.value = l.bearing
            }
        }
        if (headJob == null) headJob = viewModelScope.launch {
            LocationTracker.heading(ctx).catch { }.collect { _headingFromSensor = true; _heading.value = it }
        }
        // No fix after a while (emulator, indoors): demo mode still needs a spot to put blips around.
        viewModelScope.launch {
            delay(6000)
            if (_location.value == null && _repo.value is DemoRepo) {
                _location.value = Location("demo").apply { latitude = 43.6532; longitude = -79.3832; accuracy = 10f }
                (_repo.value as DemoRepo).seedAround(43.6532, -79.3832)
            }
        }
    }
    private var _headingFromSensor = false

    fun setMapStyle(s: MapStyle) { _mapStyle.value = s; prefs.edit().putInt("mapStyle", s.ordinal).apply() }

    fun setSharing(on: Boolean) {
        _sharing.value = on
        prefs.edit().putBoolean("sharing", on).apply()
        val r = _repo.value; val c = couple.value ?: return
        if (r == null || r.isDemo) return
        viewModelScope.launch {
            runCatching {
                if (on) _location.value?.let { r.publishPresence(c.id, c.me.uid, it.latitude, it.longitude, _heading.value) }
                else r.clearPresence(c.id, c.me.uid)
            }
        }
    }

    fun clearError() { _error.value = null }

    fun setError(e: Throwable) {
        Log.w("PIC", "error", e)
        val msg = e.message ?: e.toString()
        _error.value = if (msg.contains("PERMISSION_DENIED", true) || msg.contains("insufficient permissions", true))
            "Firestore refused the request. Publish the rules from Menu > Copy Firestore rules in the Firebase console."
        else msg
    }

    fun run(block: suspend Repo.() -> Unit, onDone: () -> Unit = {}) {
        val r = _repo.value ?: return
        viewModelScope.launch {
            try { r.block(); onDone() } catch (e: Exception) { setError(e) }
        }
    }

    fun createMission(m: NewMission, onDone: () -> Unit) {
        val c = couple.value ?: return
        run({ createMission(c, m) }, onDone)
    }

    fun complete(m: Mission) {
        val c = couple.value ?: return
        val l = _location.value
        run({ complete(c.id, m.id, l?.latitude, l?.longitude) })
        if (_waypoint.value?.missionId == m.id) _waypoint.value = null
    }

    fun cashIn(m: Mission) { val c = couple.value ?: return; run({ cashIn(c.id, m.id) }) }
    fun redeem(m: Mission) { val c = couple.value ?: return; run({ redeem(c.id, m.id) }) }
    fun cancel(m: Mission) { val c = couple.value ?: return; run({ cancel(c.id, m.id) }) }

    fun setWaypoint(m: Mission?) {
        if (m == null || !m.hasLocation) { _waypoint.value = null; return }
        val l = _location.value
        _waypoint.value = Waypoint(m.id, listOfNotNull(l?.let { it.latitude to it.longitude }, m.lat!! to m.lng!!))
        if (l != null) viewModelScope.launch {
            val pts = Routing.route(l.latitude, l.longitude, m.lat, m.lng!!)
            if (_waypoint.value?.missionId == m.id) _waypoint.value = Waypoint(m.id, pts)
        }
    }

    fun distanceTo(m: Mission): Double? {
        val l = _location.value ?: return null
        if (!m.hasLocation) return null
        return Geo.distanceM(l.latitude, l.longitude, m.lat!!, m.lng!!)
    }

    /** Within the mission radius, with some slack for GPS accuracy. */
    fun canComplete(m: Mission): Boolean {
        if (!m.hasLocation || !m.mustBeThere) return true
        val d = distanceTo(m) ?: return false
        return d <= m.radiusM + (_location.value?.accuracy ?: 0f).coerceAtMost(50f)
    }

    fun demoBanner(kind: BannerKind) {
        banners.tryEmit(
            when (kind) {
                BannerKind.PASSED -> Banner(kind, "Mission complete", "Reward: Back massage (15 min)", 250)
                else -> Banner(kind, "New mission", "Coffee Run")
            },
        )
    }

    /** Turns list changes into banners: new mission for me, I/partner completed, cash-in, delivered. */
    private fun watchTransitions() {
        viewModelScope.launch {
            var prev: Map<String, Mission>? = null
            var prevCouple: String? = null
            missions.collect { list ->
                val c = couple.value
                val me = c?.me?.uid
                if (c == null || me == null) { prev = null; return@collect }
                if (prevCouple != c.id) { prevCouple = c.id; prev = list.associateBy { it.id }; return@collect }
                val old = prev ?: emptyMap()
                for (m in list) {
                    val o = old[m.id]
                    when {
                        o == null && m.isActive && m.assigneeUid == me ->
                            banners.tryEmit(Banner(BannerKind.NEW, "New mission", m.title))
                        o != null && o.isActive && m.status == MissionStatus.DONE && m.assigneeUid == me ->
                            banners.tryEmit(Banner(BannerKind.PASSED, "Mission complete", "Reward: ${m.rewardText}", m.points))
                        o != null && o.isActive && m.status == MissionStatus.DONE && m.creatorUid == me ->
                            banners.tryEmit(Banner(BannerKind.PARTNER_DONE, "${c.partner.name} pulled it off", "${m.title}  •  You owe: ${m.rewardText}"))
                        o != null && o.cashInMs == null && m.cashInMs != null && m.creatorUid == me ->
                            banners.tryEmit(Banner(BannerKind.CASH_IN, "Payday", "${c.partner.name} is cashing in: ${m.rewardText}"))
                        o != null && o.status == MissionStatus.DONE && m.status == MissionStatus.REDEEMED && m.assigneeUid == me ->
                            banners.tryEmit(Banner(BannerKind.DELIVERED, "Reward delivered", m.rewardText))
                        o != null && o.isActive && m.status == MissionStatus.CANCELLED && m.assigneeUid == me ->
                            banners.tryEmit(Banner(BannerKind.FAILED, "Mission called off", m.title))
                    }
                }
                prev = list.associateBy { it.id }
            }
        }
    }
}

private fun <A, B, R> combineLatest(a: StateFlow<A>, b: StateFlow<B>, f: (A, B) -> R) =
    kotlinx.coroutines.flow.combine(a, b, f)

