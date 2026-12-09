package com.airoleplay.app

import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.data.StateCard
import com.airoleplay.app.domain.Trend
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 状态趋势：只从消息自带的状态卡里取数，不额外请求、不额外存储。
 *
 * 重点是三件事：窗口取的是最近几条、自定义数值缺快照时不能伪造、老消息
 * 没有 vars 字段也能正常反序列化。
 */
class TrendTest {

    private var turn = 0

    private fun user(text: String = "嗯") = ChatMessage(id = "u${turn++}", role = "user", text = text)

    private fun ai(m: Int, d: Int = 20, de: Int = 10, shame: Int = 40, vars: Map<String, Int> = emptyMap()) =
        ChatMessage(
            id = "a${turn++}", role = "ai", text = "…",
            card = StateCard(m = m, d = d, de = de, shame = shame, dm = 1, dd = 0, dde = 0, dshame = 0, vars = vars)
        )

    private val alert = StatDef(key = "alert", name = "警戒", min = 0, max = 50, start = 10)

    @Test
    fun buildsFourBuiltInsAndCustomSeries() {
        val msgs = listOf(user(), ai(50, vars = mapOf("alert" to 20)), user(), ai(62, vars = mapOf("alert" to 35)))
        val s = Trend.series(msgs, listOf(alert), Trend.WINDOW_ALL)
        assertEquals(5, s.size)
        val m = s.first { it.key == "m" }
        assertEquals(listOf(50f, 62f), m.points)
        assertEquals(12f, m.change)
        val a = s.first { it.key == "alert" }
        assertEquals("警戒", a.name)
        assertTrue(a.custom)
        assertEquals(35, a.current?.toInt())
        assertEquals(15f, a.change)
    }

    @Test
    fun windowKeepsOnlyRecentCards() {
        val msgs = listOf(user(), ai(10), user(), ai(20), user(), ai(30))
        val s = Trend.series(msgs, emptyList(), window = 2)
        val m = s.first { it.key == "m" }
        assertEquals(listOf(20f, 30f), m.points)
        assertEquals(listOf(2, 3), m.turns)
    }

    @Test
    fun missingVarsDoesNotFakeCustomLine() {
        val msgs = listOf(user(), ai(50), user(), ai(55, vars = mapOf("alert" to 40)))
        val s = Trend.series(msgs, listOf(alert), Trend.WINDOW_ALL)
        val a = s.first { it.key == "alert" }
        assertEquals(listOf(null, 40f), a.points)
        // 只有一个真实点时不算变化，不能显示 +40
        assertEquals(0f, a.change)
    }

    @Test
    fun customSeriesHiddenWhenNeverTracked() {
        val msgs = listOf(user(), ai(50), user(), ai(55))
        val s = Trend.series(msgs, listOf(alert), Trend.WINDOW_ALL)
        assertTrue(s.none { it.key == "alert" })
        assertEquals(4, s.size)
    }

    @Test
    fun emptyWhenNoCards() {
        assertTrue(Trend.series(listOf(user(), ChatMessage(id = "x", role = "ai", text = "hi")), emptyList()).isEmpty())
    }

    @Test
    fun normClampsAndHandlesBadRange() {
        val s = Trend.Series("alert", "警戒", true, 0f, 50f, listOf(1), listOf(25f))
        assertEquals(0.5f, Trend.norm(s, 25f))
        assertEquals(1f, Trend.norm(s, 999f))
        val bad = Trend.Series("x", "x", true, 10f, 10f, listOf(1), listOf(10f))
        assertEquals(0f, Trend.norm(bad, 10f))
    }

    @Test
    fun deltaTextUsesSign() {
        assertEquals("+12", Trend.deltaText(12f))
        assertEquals("−8", Trend.deltaText(-8f))
        assertEquals("0", Trend.deltaText(0f))
        assertEquals("", Trend.deltaText(null))
    }

    @Test
    fun oldCardWithoutVarsDeserializes() {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val card = json.decodeFromString<StateCard>("""{"m":50,"d":20,"de":10,"shame":40}""")
        assertTrue(card.vars.isEmpty())
        assertNull(card.vars["alert"])
    }
}
