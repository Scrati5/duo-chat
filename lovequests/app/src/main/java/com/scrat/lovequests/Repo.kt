package com.scrat.lovequests

import android.content.Context
import android.util.Log
import com.scrat.lovequests.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

object Repo {
    private lateinit var file: File
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> get() = _state
    var builtIn: List<Quest> = emptyList(); private set
    @Volatile var demo = false
    /** Bumped when notes arrive from the linked phone, so open text fields reload. */
    val remoteRev = MutableStateFlow(0)
    private var inited = false

    fun init(ctx: Context) {
        if (inited) return
        inited = true
        builtIn = ctx.assets.open("quests.txt").bufferedReader().use { QuestLibrary.parse(it.readText()) }
        file = File(ctx.filesDir, "state.json")
        Sync.init(ctx)
        val loaded = runCatching { if (file.exists()) Codec.decode(file.readText()) else null }
            .onFailure { Log.e("LoveQuests", "load failed", it) }.getOrNull()
        _state.value = loaded ?: AppState(installDay = today())
        Log.i("LQTEST", "library loaded ${builtIn.size} quests")
    }

    fun today(): Long = LocalDate.now().toEpochDay()

    fun all(): List<Quest> = builtIn + _state.value.custom
    fun byId(): Map<String, Quest> = all().associateBy { it.id }

    @Synchronized
    fun update(f: (AppState) -> AppState) {
        _state.value = f(_state.value)
        if (!demo) { save(); Sync.localChanged() }
    }

    /** For changes that came from the linked phone: saved, but not echoed back. */
    @Synchronized
    fun updateRemote(f: (AppState) -> AppState) {
        val before = _state.value.notes
        _state.value = f(_state.value)
        if (_state.value.notes != before) remoteRev.value++
        if (!demo) save()
    }

    fun replaceForDemo(s: AppState) { demo = true; _state.value = s }

    private fun save() {
        runCatching {
            val tmp = File(file.parentFile, "state.json.tmp")
            tmp.writeText(Codec.encode(_state.value))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }.onFailure { Log.e("LoveQuests", "save failed", it) }
    }

    private fun weekend(day: Long) = LocalDate.ofEpochDay(day).dayOfWeek.let {
        it == DayOfWeek.FRIDAY || it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY
    }

    /** Makes sure today has quests; returns today's plan. */
    fun ensureToday(): DayPlan {
        val t = today()
        _state.value.days[t]?.let { if (it.items.isNotEmpty()) return it }
        update { s ->
            if (s.days[t]?.items?.isNotEmpty() == true) s
            else {
                val items = Planner.plan(all(), s, t, s.cycle(t)?.phase, weekend(t))
                s.copy(days = s.days + (t to DayPlan(t, items)))
            }
        }
        return _state.value.days[t]!!
    }

    fun toggleDone(questId: String) {
        val t = today()
        update { s ->
            val p = s.days[t] ?: return@update s
            s.copy(days = s.days + (t to p.copy(items = p.items.map {
                if (it.questId == questId) it.copy(done = !it.done, doneAt = if (!it.done) System.currentTimeMillis() else 0) else it
            })))
        }
    }

    fun swap(questId: String, salt: Int) {
        val t = today()
        update { s ->
            val p = s.days[t] ?: return@update s
            val q = Planner.another(all(), s, t, s.cycle(t)?.phase, p.items.map { it.questId }.toSet() + questId, salt)
                ?: return@update s
            s.copy(days = s.days + (t to p.copy(items = p.items.map { if (it.questId == questId) Assigned(q.id, bonus = it.bonus) else it })))
        }
    }

    fun addBonus(salt: Int) {
        val t = today()
        ensureToday()
        update { s ->
            val p = s.days[t]!!
            val q = Planner.another(all(), s, t, s.cycle(t)?.phase, p.items.map { it.questId }.toSet(), salt + 1000)
                ?: return@update s
            s.copy(days = s.days + (t to p.copy(items = p.items + Assigned(q.id, bonus = true))))
        }
    }

    fun addToToday(questId: String) {
        val t = today()
        ensureToday()
        update { s ->
            val p = s.days[t]!!
            if (p.items.any { it.questId == questId }) s
            else s.copy(days = s.days + (t to p.copy(items = p.items + Assigned(questId, bonus = true))))
        }
    }

    fun removeFromToday(questId: String) {
        val t = today()
        update { s ->
            val p = s.days[t] ?: return@update s
            s.copy(days = s.days + (t to p.copy(items = p.items.filterNot { it.questId == questId && it.bonus })))
        }
    }

    fun toggleFavorite(id: String) = update { s ->
        s.copy(favorites = if (id in s.favorites) s.favorites - id else s.favorites + id)
    }

    fun addCustom(cat: Category, title: String, tip: String) = update { s ->
        val q = Quest("c" + System.currentTimeMillis().toString(36), cat, 1, emptySet(), title.trim(), tip.trim(), custom = true)
        s.copy(custom = s.custom + q)
    }

    fun deleteCustom(id: String) = update { s -> s.copy(custom = s.custom.filterNot { it.id == id }, favorites = s.favorites - id) }

    fun logPeriod(day: Long) = update { s -> s.copy(periodStarts = (s.periodStarts + day).distinct().sorted()) }
    fun removePeriod(day: Long) = update { s -> s.copy(periodStarts = s.periodStarts - day) }

    fun settings(f: (Settings) -> Settings) = update { s -> s.copy(settings = f(s.settings)) }
    fun note(key: String, value: String) {
        update { s -> s.copy(notes = s.notes + (key to value), notesU = s.notesU + (key to System.currentTimeMillis())) }
        if (!demo) Sync.noteChanged(key)
    }

    /** After changing quests-per-day, top up today if it now has fewer than wanted. */
    fun topUpToday() {
        val t = today()
        val p = ensureToday()
        val want = _state.value.settings.questsPerDay
        var missing = want - p.core.size
        var salt = 50
        while (missing > 0) {
            update { s ->
                val cur = s.days[t]!!
                val q = Planner.another(all(), s, t, s.cycle(t)?.phase, cur.items.map { it.questId }.toSet(), salt++)
                    ?: return@update s
                s.copy(days = s.days + (t to cur.copy(items = cur.items + Assigned(q.id))))
            }
            missing--
        }
    }

    fun resetAll() {
        val keepLink = _state.value.settings.linkCode
        update { AppState(installDay = today(), settings = Settings(linkCode = keepLink)) }
    }
}
