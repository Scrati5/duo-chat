package com.scrat.partnersincrime.ui

import android.app.Application
import android.content.Context
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scrat.partnersincrime.data.Couple
import com.scrat.partnersincrime.data.Crew
import com.scrat.partnersincrime.data.CrewData
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.data.NewMission
import com.scrat.partnersincrime.data.Presence
import com.scrat.partnersincrime.data.Profile
import com.scrat.partnersincrime.data.Role
import com.scrat.partnersincrime.location.Geo
import com.scrat.partnersincrime.location.LocationTracker
import com.scrat.partnersincrime.location.Routing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BannerKind { NEW, PASSED, PARTNER_DONE, CASH_IN, DELIVERED, FAILED, METER_FULL, JACKPOT_CLAIM, JACKPOT_DELIVERED }
data class Banner(val kind: BannerKind, val title: String, val subtitle: String, val points: Int = 0)

data class Waypoint(val missionId: String, val points: List<Pair<Double, Double>>)

enum class MapStyle(val label: String) { NIGHT("Night"), DUSK("Dusk"), DAY("Day") }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("pic", Context.MODE_PRIVATE)

    init { Crew.init(app) }

    val role: StateFlow<Role?> = Crew.role
    val code: StateFlow<String?> = Crew.code
    val data: StateFlow<CrewData> = Crew.data
    val online: StateFlow<Boolean> = Crew.online
    val partnerSeen: StateFlow<Boolean> = Crew.partnerSeen

    val couple: StateFlow<Couple?> = combine(Crew.role, Crew.code, Crew.data) { r, c, d ->
        if (r == null || c == null) null else {
            val myName = Crew.myName.ifBlank { if (r == Role.DOER) "Agent" else "Boss" }
            val pn = (if (r == Role.DOER) d.shared.giverName else d.shared.doerName).ifBlank { "Partner" }
            Couple(c, Profile(r.key, myName), Profile(r.other.key, pn), r)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val missions: StateFlow<List<Mission>> = Crew.data.map { d -> d.missions.values.sortedByDescending { it.createdMs } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val partnerPresence: StateFlow<Presence?> = MutableStateFlow(null)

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

    private var locJob: Job? = null
    private var headJob: Job? = null
    private var headingFromSensor = false

    init { watchTransitions() }

    val isDemo get() = Crew.isDemo
    fun choose(role: Role, name: String) = Crew.choose(role, name)
    fun createCrew() = Crew.createCrew()
    fun join(code: String) = Crew.join(code)
    fun startDemo(role: Role, name: String) = Crew.startDemo(role, name)
    fun leave() { _waypoint.value = null; Crew.leave() }

    fun startLocation() {
        val ctx = getApplication<Application>()
        if (locJob == null) locJob = viewModelScope.launch {
            LocationTracker.updates(ctx).catch { }.collect { l ->
                _location.value = l
                Crew.demoSeed(l.latitude, l.longitude)
                if (!headingFromSensor && l.hasBearing() && l.speed > 1f) _heading.value = l.bearing
            }
        }
        if (headJob == null) headJob = viewModelScope.launch {
            LocationTracker.heading(ctx).catch { }.collect { headingFromSensor = true; _heading.value = it }
        }
        viewModelScope.launch {
            delay(6000)
            if (_location.value == null && Crew.isDemo) {
                _location.value = Location("demo").apply { latitude = 43.6532; longitude = -79.3832; accuracy = 10f }
                Crew.demoSeed(43.6532, -79.3832)
            }
        }
    }

    fun setMapStyle(s: MapStyle) { _mapStyle.value = s; prefs.edit().putInt("mapStyle", s.ordinal).apply() }
    fun clearError() { _error.value = null }

    fun createMission(m: NewMission, onDone: () -> Unit) { Crew.createMission(m); onDone() }

    fun complete(m: Mission) {
        Crew.complete(m.id)
        if (_waypoint.value?.missionId == m.id) _waypoint.value = null
    }
    fun cashIn(m: Mission) { Crew.cashIn(m.id) }
    fun redeem(m: Mission) { Crew.redeem(m.id) }
    fun cancel(m: Mission) { Crew.cancel(m.id) }
    fun setJackpotReward(t: String) { Crew.setJackpotReward(t) }
    fun claimJackpot() { Crew.claimJackpot() }
    fun deliverJackpot() { Crew.deliverJackpot() }

    fun setWaypoint(m: Mission?) {
        if (m == null || !m.hasLocation) { _waypoint.value = null; return }
        val l = _location.value
        val lat = m.lat!!; val lng = m.lng!!
        _waypoint.value = Waypoint(m.id, listOfNotNull(l?.let { it.latitude to it.longitude }, lat to lng))
        if (l != null) viewModelScope.launch {
            val pts = Routing.route(l.latitude, l.longitude, lat, lng)
            if (_waypoint.value?.missionId == m.id) _waypoint.value = Waypoint(m.id, pts)
        }
    }

    fun distanceTo(m: Mission): Double? {
        val l = _location.value ?: return null
        if (!m.hasLocation) return null
        return Geo.distanceM(l.latitude, l.longitude, m.lat!!, m.lng!!)
    }

    fun canComplete(m: Mission): Boolean {
        if (!m.hasLocation || !m.mustBeThere) return true
        val d = distanceTo(m) ?: return false
        return d <= m.radiusM + (_location.value?.accuracy ?: 0f).coerceAtMost(50f)
    }

    fun demoBanner(kind: BannerKind) {
        banners.tryEmit(
            when (kind) {
                BannerKind.PASSED -> Banner(kind, "Mission complete", "Reward: Back massage (15 min)", 25)
                BannerKind.METER_FULL -> Banner(kind, "Love meter full", "Big reward: Weekend getaway")
                else -> Banner(kind, "New mission", "Coffee Run")
            },
        )
    }

    /** Turns state changes (local or from the partner's phone) into banners. */
    private fun watchTransitions() {
        viewModelScope.launch {
            var prev: CrewData? = null
            var prevCode: String? = null
            Crew.data.collect { d ->
                val c = couple.value
                val code = Crew.code.value
                if (c == null || code == null) { prev = null; return@collect }
                if (code != prevCode || prev == null) { prevCode = code; prev = d; return@collect }
                val old = prev!!
                val doer = c.role == Role.DOER
                val pn = c.partner.name
                val fresh = d.missions.values.filter { it.isActive && old.missions[it.id] == null }
                if (doer && fresh.size > 1) banners.tryEmit(Banner(BannerKind.NEW, "${fresh.size} new missions", "From $pn. Check your map."))
                for (m in d.missions.values) {
                    val o = old.missions[m.id]
                    if (o == null && fresh.size > 1) continue
                    val reward = if (m.rewardText.isNotBlank()) "  •  Reward: ${m.rewardText}" else ""
                    when {
                        o == null && m.isActive && doer -> banners.tryEmit(Banner(BannerKind.NEW, "New mission", "${m.title}  •  +${m.love} love"))
                        o != null && o.isActive && m.status == MissionStatus.DONE && doer ->
                            banners.tryEmit(Banner(BannerKind.PASSED, "Mission complete", m.title + reward, m.love))
                        o != null && o.isActive && m.status == MissionStatus.DONE ->
                            banners.tryEmit(Banner(BannerKind.PARTNER_DONE, "$pn pulled it off", m.title + (if (m.rewardText.isNotBlank()) "  •  You owe: ${m.rewardText}" else ""), m.love))
                        o != null && o.cashInMs == null && m.cashInMs != null && !doer ->
                            banners.tryEmit(Banner(BannerKind.CASH_IN, "Payday", "$pn is cashing in: ${m.rewardText}"))
                        o != null && o.status == MissionStatus.DONE && m.status == MissionStatus.REDEEMED && doer ->
                            banners.tryEmit(Banner(BannerKind.DELIVERED, "Reward delivered", m.rewardText))
                        o != null && o.isActive && m.status == MissionStatus.CANCELLED && doer ->
                            banners.tryEmit(Banner(BannerKind.FAILED, "Mission called off", m.title))
                    }
                }
                val big = d.shared.jackpotReward.ifBlank { "Ask ${if (doer) pn else "yourself"} to pick one!" }
                if (d.pendingJackpots > old.pendingJackpots) {
                    banners.tryEmit(Banner(BannerKind.METER_FULL, "Love meter full", if (doer) "Big reward: $big" else "You owe the big reward: $big"))
                }
                val oj = old.currentJackpot; val nj = d.jackpots[old.delivered]
                if (oj?.claimedMs == null && nj?.claimedMs != null && !doer) banners.tryEmit(Banner(BannerKind.JACKPOT_CLAIM, "Big payday", "$pn is claiming: $big"))
                if (d.delivered > old.delivered && doer) banners.tryEmit(Banner(BannerKind.JACKPOT_DELIVERED, "Big reward delivered", nj?.reward ?: big))
                prev = d
            }
        }
    }
}
