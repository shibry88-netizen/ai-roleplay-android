package com.airoleplay.app

import com.airoleplay.app.data.IncidentState
import com.airoleplay.app.domain.Incident
import com.airoleplay.app.domain.Intimacy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 亲密驱动的突发事件。
 *
 * 纯规则、不调模型，所以必须钉死这些边界：
 *  - 概率随亲密阶段递增，冷却与每日上限、近期去重都生效；
 *  - 同轮重试结果一致（种子只由存档 / 会话 / 轮次决定），不能靠重试刷事件；
 *  - 事件池的时段与阶段过滤正确，不会在深夜冒出白天专属事件或早期冒出挚爱事件。
 */
class IncidentTest {

    @Test
    fun poolIsWellFormed() {
        assertEquals(30, Incident.POOL.size)
        assertEquals(30, Incident.POOL.map { it.id }.distinct().size)
        Incident.POOL.forEach { d ->
            assertTrue(d.id.isNotBlank())
            assertTrue(d.text.isNotBlank())
            assertTrue(d.kind.isNotBlank())
            assertTrue(d.minTier in 0..4)
            assertTrue(d.maxTier in d.minTier..4)
            assertTrue(d.weight > 0)
            assertTrue(d.slots.all { it in 0..4 })
            // 每个事件至少在某一个阶段的某个时段能被抽到
            val reachable = (0..4).any { tier ->
                (0..4).any { slot ->
                    Incident.candidates((tier * 20 + 10).coerceAtMost(100), slotMinute(slot), emptyList())
                        .any { it.id == d.id }
                }
            }
            assertTrue("${d.id} 应当能被抽到", reachable)
        }
    }

    /** 取一个落在指定时段槽内的分钟数。 */
    private fun slotMinute(slot: Int): Int = when (slot) {
        0 -> 6 * 60
        1 -> 12 * 60
        2 -> 15 * 60
        3 -> 20 * 60
        else -> 2 * 60
    }

    @Test
    fun chanceGrowsWithTierAndClamps() {
        var prev = -1.0
        for (t in 0..4) {
            val c = Incident.chanceFor(t)
            assertTrue(c > prev)
            prev = c
        }
        assertEquals(Incident.chanceFor(0), Incident.chanceFor(-3), 0.0)
        assertEquals(Incident.chanceFor(4), Incident.chanceFor(99), 0.0)
    }

    @Test
    fun slotsFollowStoryClockHours() {
        assertEquals(0, Incident.slotOf(5 * 60))
        assertEquals(0, Incident.slotOf(10 * 60 + 59))
        assertEquals(1, Incident.slotOf(11 * 60))
        assertEquals(1, Incident.slotOf(13 * 60 + 59))
        assertEquals(2, Incident.slotOf(14 * 60))
        assertEquals(2, Incident.slotOf(17 * 60 + 59))
        assertEquals(3, Incident.slotOf(18 * 60))
        assertEquals(3, Incident.slotOf(22 * 60 + 59))
        assertEquals(4, Incident.slotOf(23 * 60))
        assertEquals(4, Incident.slotOf(0))
        assertEquals(4, Incident.slotOf(4 * 60 + 59))
    }

    @Test
    fun candidatesRespectTierSlotAndRecent() {
        val earlyNight = Incident.candidates(score = 10, minuteOfDay = 2 * 60, recent = emptyList())
        assertTrue(earlyNight.isNotEmpty())
        assertTrue(earlyNight.all { it.minTier == 0 || it.minTier == 1 || it.minTier == 2 })
        assertFalse(earlyNight.any { it.id == "ev_stay" })
        assertFalse(earlyNight.any { it.id == "ev_key" })
        assertFalse(earlyNight.any { it.id == "ev_rain" })

        val deepMorning = Incident.candidates(score = 100, minuteOfDay = 2 * 60, recent = emptyList())
        assertTrue(deepMorning.any { it.id == "ev_stay" })
        assertTrue(deepMorning.any { it.id == "ev_key" })
        assertEquals(deepMorning, Incident.candidates(score = 100, minuteOfDay = 2 * 60, recent = emptyList()))

        val deduped = Incident.candidates(score = 100, minuteOfDay = 2 * 60, recent = listOf("ev_stay"))
        assertFalse(deduped.any { it.id == "ev_stay" })

        // 白天不会出现深夜或晚餐时段专属事件
        val noon = Incident.candidates(score = 100, minuteOfDay = 12 * 60, recent = emptyList())
        assertFalse(noon.any { it.id == "ev_stay" })
        assertFalse(noon.any { it.id == "ev_night" })
        assertTrue(noon.any { it.id == "ev_meal" })
    }

    @Test
    fun decideChecksProbabilityCooldownAndDailyCap() {
        val fresh = IncidentState()
        // 低阶段概率 0.04：roll=0.039 命中，0.04 不命中
        assertNotNull(Incident.decide(fresh, 10, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.039, pick = 0.0))
        assertNull(Incident.decide(fresh, 10, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.04, pick = 0.0))
        assertNull(Incident.decide(fresh, 10, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = -0.1, pick = 0.0))
        // 高阶段概率 0.18
        assertNotNull(Incident.decide(fresh, 100, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.17, pick = 0.0))
        assertNull(Incident.decide(fresh, 100, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.18, pick = 0.0))

        // 冷却：6 轮内不触发，满 6 轮后恢复
        val cooling = IncidentState(lastTurn = 10, lastDay = 1, dayCount = 1)
        assertNull(Incident.decide(cooling, 100, day = 1, minuteOfDay = 12 * 60, turn = 15, roll = 0.0, pick = 0.0))
        assertNotNull(Incident.decide(cooling, 100, day = 1, minuteOfDay = 12 * 60, turn = 16, roll = 0.0, pick = 0.0))

        // 同一天最多两次
        val capped = IncidentState(lastTurn = 0, lastDay = 3, dayCount = Incident.MAX_PER_DAY)
        assertNull(Incident.decide(capped, 100, day = 3, minuteOfDay = 12 * 60, turn = 50, roll = 0.0, pick = 0.0))
        // 换一天次数清零
        assertNotNull(Incident.decide(capped, 100, day = 4, minuteOfDay = 12 * 60, turn = 50, roll = 0.0, pick = 0.0))
    }

    @Test
    fun pickIsWeightedAndDeterministic() {
        val state = IncidentState()
        val first = Incident.decide(state, 10, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.0, pick = 0.0)
        assertNotNull(first)
        // 第一个候选是 ev_store（权重 2）
        assertEquals("ev_store", first!!.id)
        val last = Incident.decide(state, 10, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.0, pick = 0.999999)
        assertNotNull(last)
        assertEquals(Incident.candidates(10, 12 * 60, emptyList()).last().id, last!!.id)
        // 不同 pick 会落到不同事件
        val mid = Incident.decide(state, 10, day = 1, minuteOfDay = 12 * 60, turn = 1, roll = 0.0, pick = 0.5)
        assertNotNull(mid)
    }

    @Test
    fun retrySameTurnGivesSameResult() {
        // 找一对能触发的参数
        var hitTurn = -1
        var hitDef: Incident.Def? = null
        for (t in 1..200) {
            val d = Incident.maybeTrigger(IncidentState(), 100, day = 5, minuteOfDay = 20 * 60, turn = t, saveId = "save-1", chatId = "chat-1")
            if (d != null) {
                hitTurn = t
                hitDef = d
                break
            }
        }
        assertTrue("200 轮内应当至少触发一次", hitTurn > 0)
        repeat(5) {
            val again = Incident.maybeTrigger(IncidentState(), 100, day = 5, minuteOfDay = 20 * 60, turn = hitTurn, saveId = "save-1", chatId = "chat-1")
            assertEquals(hitDef, again)
        }
        // 种子随轮次 / 存档 / 会话变化
        assertTrue(Incident.seedOf("a", "b", 1) != Incident.seedOf("a", "b", 2))
        assertTrue(Incident.seedOf("a", "b", 1) != Incident.seedOf("a2", "b", 1))
        assertTrue(Incident.seedOf("a", "b", 1) != Incident.seedOf("a", "b2", 1))
    }

    @Test
    fun triggeredUpdatesCooldownCountersAndRecent() {
        val def = Incident.POOL.first()
        val s0 = IncidentState(lastTurn = 0, lastDay = 2, dayCount = 1, recent = listOf("a", "b", "c", "d", "e", "f"), total = 3)
        val s1 = Incident.triggered(s0, def, turn = 7, day = 2)
        assertEquals(7, s1.lastTurn)
        assertEquals(2, s1.lastDay)
        assertEquals(2, s1.dayCount)
        assertEquals(4, s1.total)
        assertEquals(6, s1.recent.size)
        assertEquals(def.id, s1.recent.first())
        assertFalse(s1.recent.count { it == def.id } > 1)

        // 换天：次数从 1 重新计
        val s2 = Incident.triggered(s1, Incident.POOL[1], turn = 9, day = 3)
        assertEquals(1, s2.dayCount)
        assertEquals(3, s2.lastDay)

        // 重复触发同一事件不会在 recent 里出现两次
        val s3 = Incident.triggered(s2, Incident.POOL[1], turn = 15, day = 4)
        assertEquals(1, s3.recent.count { it == Incident.POOL[1].id })
    }

    @Test
    fun describeAndCandidateBoundsHoldForAllTiers() {
        Incident.POOL.forEach { d ->
            val text = Incident.describe(d)
            assertTrue(text.contains(d.kind))
            assertTrue(text.contains(d.text))
        }
        for (tier in 0..4) {
            val score = (Intimacy.TIERS[tier].min + Intimacy.TIERS[tier].max) / 2
            val c = Incident.candidates(score, 12 * 60, emptyList())
            // 每个阶段都至少有几个候选，不会出现「阶段越高反而没事件」
            assertTrue("tier $tier 候选过少: ${c.size}", c.size >= 3)
            assertTrue(c.all { tier in it.minTier..it.maxTier })
        }
    }
}
