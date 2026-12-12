package com.scrat.lovequests

import com.scrat.lovequests.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LogicTest {
    private val lib: List<Quest> by lazy {
        val f = listOf("src/main/assets/quests.txt", "app/src/main/assets/quests.txt").map(::File).first { it.exists() }
        QuestLibrary.parse(f.readText())
    }

    @Test fun libraryIsBigAndCoversEveryCategory() {
        println("LQTEST library ${lib.size} quests")
        assertTrue("expected hundreds of quests, got ${lib.size}", lib.size >= 300)
        for (c in Category.entries) assertTrue("no quests for $c", lib.count { it.category == c } >= 10)
        for (p in Phase.entries) assertTrue("no cycle quests for $p", lib.count { p in it.phases } >= 4)
        assertEquals(lib.size, lib.map { it.id }.toSet().size)
    }

    @Test fun planPicksDistinctCategoriesAndOneCycleQuest() {
        val s = AppState(settings = Settings(questsPerDay = 4, onboarded = true), installDay = 100)
        val plan = Planner.plan(lib, s, 120, Phase.LUTEAL, false)
        assertEquals(4, plan.size)
        val qs = plan.map { a -> lib.first { it.id == a.questId } }
        assertEquals(Category.CYCLE, qs.first().category)
        assertTrue(Phase.LUTEAL in qs.first().phases)
        assertEquals(4, qs.map { it.category }.toSet().size)
        // no cycle quest when tracking off
        assertTrue(Planner.plan(lib, s, 120, null, false).none { a -> lib.first { it.id == a.questId }.category == Category.CYCLE })
    }

    @Test fun planAvoidsRecentRepeats() {
        var s = AppState(settings = Settings(questsPerDay = 3), installDay = 0)
        val seen = HashSet<String>()
        for (d in 1L..14L) {
            val p = Planner.plan(lib, s, d, null, false)
            p.forEach { assertTrue("repeat ${it.questId} on day $d", seen.add(it.questId)) }
            s = s.copy(days = s.days + (d to DayPlan(d, p)))
        }
    }

    @Test fun cyclePhases() {
        val starts = listOf(1000L, 1028L)
        val c = CycleCalc.info(starts, 1028L + 2, 30, 5)!!
        assertEquals(28, c.cycleLength)
        assertEquals(3, c.cycleDay)
        assertEquals(Phase.MENSTRUAL, c.phase)
        assertEquals(Phase.FOLLICULAR, CycleCalc.info(starts, 1028L + 8, 30, 5)!!.phase)
        assertEquals(Phase.OVULATION, CycleCalc.info(starts, 1028L + 13, 30, 5)!!.phase)
        val late = CycleCalc.info(starts, 1028L + 24, 30, 5)!!
        assertEquals(Phase.LUTEAL, late.phase)
        assertTrue(late.pms)
        assertEquals(1056L, late.nextStart)
        assertTrue(CycleCalc.info(starts, 1028L + 31, 30, 5)!!.overdue)
        assertNull(CycleCalc.info(emptyList(), 5, 28, 5))
    }

    @Test fun flowerRespondsToCompletion() {
        fun stateWith(ratio: Double): AppState {
            val days = (1L..10L).associateWith { d ->
                DayPlan(d, (0 until 3).map { Assigned("x$it", done = it < (3 * ratio).toInt()) })
            }
            return AppState(installDay = 0, days = days)
        }
        val good = Flower.health(stateWith(1.0), 11)
        val bad = Flower.health(stateWith(0.0), 11)
        val mid = Flower.health(stateWith(0.67), 11)
        assertTrue(good > 0.95f); assertTrue(bad < 0.05f); assertTrue(mid in 0.3f..0.8f)
        // new user starts neutral, and finishing today helps
        val fresh = AppState(installDay = 50, days = mapOf(50L to DayPlan(50, listOf(Assigned("a", true), Assigned("b")))))
        assertTrue(Flower.health(fresh, 50) > 0.6f)
    }

    @Test fun codecRoundTrip() {
        val s = AppState(
            settings = Settings(herName = "Emma", questsPerDay = 4, disabledCats = setOf("GIFTS"), onboarded = true),
            installDay = 7, days = mapOf(8L to DayPlan(8, listOf(Assigned("q1", true, false, 99), Assigned("q2", bonus = true)))),
            periodStarts = listOf(3, 30), favorites = setOf("q1"),
            custom = listOf(Quest("c1", Category.FUN, 1, emptySet(), "Mine", "tip", custom = true)),
            notes = mapOf("coffee" to "latte"),
        )
        assertEquals(s, Codec.decode(Codec.encode(s)))
    }

    @Test fun streaks() {
        val days = mapOf(
            5L to DayPlan(5, listOf(Assigned("a", true))),
            6L to DayPlan(6, listOf(Assigned("a", true))),
            7L to DayPlan(7, listOf(Assigned("a", false))),
            8L to DayPlan(8, listOf(Assigned("a", true))),
        )
        val s = AppState(days = days)
        assertEquals(1, Stats.streak(s, 9))
        assertEquals(2, Stats.bestStreak(s))
    }
}
