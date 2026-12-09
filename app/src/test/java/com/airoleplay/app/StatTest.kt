package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.domain.ContextMeter
import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自定义数值：定义、提示词、解析、夹紧。
 *
 * 这个功能的风险不在界面，在「模型回写的数字能不能被安全地吃下去」——
 * 编造的键、离谱的步长、越界的值，任何一条漏掉都会在存档里留下脏数据。
 */
class StatTest {

    private val affinity = StatDef(
        key = "affinity",
        name = "好感",
        min = 0, max = 100, start = 20, pace = 4,
        bands = listOf("她只答必要的话", "她会搭话", "她愿意靠近", "她主动挽住你"),
        hint = "越高越愿意让你靠近"
    )

    @Test
    fun bandFollowsQuarterSplit() {
        assertEquals(0, affinity.bandIndex(0))
        assertEquals(0, affinity.bandIndex(24))
        assertEquals(1, affinity.bandIndex(25))
        assertEquals(2, affinity.bandIndex(50))
        assertEquals(3, affinity.bandIndex(75))
        assertEquals(3, affinity.bandIndex(100))
        assertEquals("她愿意靠近", affinity.bandOf(50))
    }

    @Test
    fun bandSurvivesDirtyRange() {
        // 手填成 min == max 时不能除零，也不能抛
        val broken = affinity.copy(min = 10, max = 10)
        assertEquals(0, broken.bandIndex(10))
        // 退化成第一段，不抛也不出现空指针
        assertEquals("她只答必要的话", broken.bandOf(10))
    }

    @Test
    fun missingVarFallsBackToStart() {
        assertEquals(20, affinity.valueOf(emptyMap()))
        assertEquals(55, affinity.valueOf(mapOf("affinity" to 55)))
        // 越界的存档值读出来也要夹回去
        assertEquals(100, affinity.valueOf(mapOf("affinity" to 400)))
    }

    @Test
    fun applyClampsStepAndRange() {
        val state = CharState(vars = mapOf("affinity" to 20))
        // 模型给了 +30，pace 是 4，只能走 4
        val up = Prompt.apply(state, com.airoleplay.app.data.StateDelta(vars = mapOf("affinity" to 30)), listOf(affinity))
        assertEquals(24, up.vars["affinity"])

        // 到顶之后不再涨
        val nearTop = CharState(vars = mapOf("affinity" to 99))
        val capped = Prompt.apply(nearTop, com.airoleplay.app.data.StateDelta(vars = mapOf("affinity" to 7)), listOf(affinity))
        assertEquals(100, capped.vars["affinity"])
    }

    @Test
    fun applyIgnoresUnknownKeys() {
        val state = CharState(vars = mapOf("affinity" to 20))
        val delta = com.airoleplay.app.data.StateDelta(
            vars = mapOf("trust" to 5, "好感" to 5)
        )
        val next = Prompt.apply(state, delta, listOf(affinity))
        // 没定义过的键一个都不许落库，否则存档会攒一堆没主的数字
        assertEquals(setOf("affinity"), next.vars.keys)
        assertEquals(20, next.vars["affinity"])
    }

    @Test
    fun applyKeepsVarsWhenNoStats() {
        val state = CharState(vars = mapOf("affinity" to 20))
        val next = Prompt.apply(state, com.airoleplay.app.data.StateDelta(m = 3))
        assertEquals(20, next.vars["affinity"])
        assertEquals(53, next.m)
    }

    @Test
    fun parseReadsVObject() {
        val raw = """<state>{"m":1,"d":0,"de":0,"shame":0,"v":{"affinity":3,"bogus":-2}}</state>正文"""
        val (text, delta) = Prompt.splitState(raw)
        assertEquals("正文", text)
        assertEquals(3, delta?.vars?.get("affinity"))
        assertEquals(-2, delta?.vars?.get("bogus"))
    }

    @Test
    fun parseSurvivesBrokenV() {
        val raw = """<state>{"m":1,"v":"oops"}</state>正文"""
        val (text, delta) = Prompt.splitState(raw)
        assertEquals("正文", text)
        // v 不是对象时整轮照常，不因为一个字段把正文丢了
        assertEquals(1, delta?.m)
        assertTrue(delta?.vars.isNullOrEmpty())
    }

    @Test
    fun promptCarriesDefinitionAndKey() {
        val system = Prompt.build(
            name = "莉薇娅", desc = "引航员", persona = "", scenario = "", greeting = "",
            example = "", state = CharState(), worlds = emptyList(), memories = emptyList(),
            isGroup = false, stats = listOf(affinity)
        )
        assertTrue(system.contains("【自定义数值】"))
        assertTrue(system.contains("- 好感（affinity）：20 / 100"))
        assertTrue(system.contains("此刻「她只答必要的话」"))
        assertTrue(system.contains("单轮最多 ±4"))
        assertTrue(system.contains("越高越愿意让你靠近"))
        // 示例里必须带上 v：只写在说明里，模型经常整轮都不带这个键
        assertTrue(system.contains("\"v\":{\"affinity\":0}"))
    }

    @Test
    fun promptOmitsSectionWhenNoStats() {
        val system = Prompt.build(
            name = "莉薇娅", desc = "", persona = "", scenario = "", greeting = "",
            example = "", state = CharState(), worlds = emptyList(), memories = emptyList(),
            isGroup = false
        )
        assertFalse(system.contains("【自定义数值】"))
        assertFalse(system.contains("\"v\":{"))
    }

    @Test
    fun budgetBucketsCustomStatsIntoState() {
        val system = "【当前状态值】\n[m] 50\n【自定义数值】\n- 好感：20\n【表演要求】\n1."
        val buckets = ContextMeter.bucket(ContextMeter.split(system))
        // 面板里不该为了一个两百字的段落多出一行
        assertEquals(2, buckets.size)
        assertEquals("状态与日程", buckets[0].name)
    }
}
