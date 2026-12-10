package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.domain.DuoMember
import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 双人回合的行为回归。
 *
 * 这个功能唯一要防的是串台：两个人共用一组数值、共用一句心里话、
 * 或者模型把 A 的名字写到 B 那一段。这里把「怎么才算不串」钉成用例。
 */
class DuoTest {

    private val names = listOf("林晚桐", "沈知意")

    private fun turn(name: String, state: String, body: String) =
        "<turn name=\"$name\">\n<state>$state</state>\n$body\n</turn>"

    private val okRaw = turn(
        "林晚桐",
        """{"m":2,"d":0,"de":0,"shame":0,"scene":"客厅","thought":"他怎么还不说话"}""",
        "*她抬头。*「来了？」"
    ) + "\n" + turn(
        "沈知意",
        """{"m":-3,"d":1,"de":0,"shame":2,"scene":"客厅","thought":"又是她先开口"}""",
        "*她没抬头。*「嗯。」"
    )

    @Test
    fun splitsTwoTurns() {
        val turns = Prompt.splitTurns(okRaw)
        assertEquals(2, turns.size)
        assertEquals("林晚桐", turns[0].name)
        assertEquals("沈知意", turns[1].name)
        assertTrue(turns[0].raw.contains("<state>"))
        assertTrue(turns[1].raw.contains("又是她先开口"))
    }

    /** 两个人的数值与心里话必须各归各的 —— 这是「不串台」的核心。 */
    @Test
    fun eachTurnHasOwnState() {
        val turns = Prompt.splitTurns(okRaw)
        val (_, a) = Prompt.splitState(turns[0].raw)
        val (_, b) = Prompt.splitState(turns[1].raw)
        assertEquals(2, a!!.m)
        assertEquals(-3, b!!.m)
        assertEquals("他怎么还不说话", a.thought)
        assertEquals("又是她先开口", b.thought)
    }

    @Test
    fun acceptsWellFormed() {
        assertNull(Prompt.duoProblem(okRaw, names))
    }

    @Test
    fun rejectsMissingTurnMarkers() {
        // 旧的群聊写法：靠「角色名：」前缀。双人模式下这等于没分段。
        assertNotNull(Prompt.duoProblem("林晚桐：来了？\n沈知意：嗯。", names))
    }

    @Test
    fun rejectsUnknownName() {
        val raw = okRaw.replace("沈知意", "林晚桐的妹妹")
        assertTrue(Prompt.duoProblem(raw, names)!!.contains("不存在"))
    }

    @Test
    fun rejectsMissingMember() {
        val raw = turn("林晚桐", "{}", "*她抬头。*「来了？」")
        val p = Prompt.duoProblem(raw, names)
        assertTrue(p!!.contains("沈知意"))
        assertTrue(p.contains("没有开口"))
    }

    @Test
    fun rejectsDuplicateTurn() {
        val raw = turn("林晚桐", "{}", "甲") + "\n" +
            turn("林晚桐", "{}", "乙") + "\n" +
            turn("沈知意", "{}", "丙")
        assertTrue(Prompt.duoProblem(raw, names)!!.contains("两段"))
    }

    /** 模型不会把标记写得太规整：不加引号、用中文引号都得认。 */
    @Test
    fun toleratesLooseMarkup() {
        val raw = "<turn name=林晚桐><state>{}</state>甲</turn>\n" +
            "<turn name=“沈知意”><state>{}</state>乙</turn>"
        assertEquals(2, Prompt.splitTurns(raw).size)
        assertNull(Prompt.duoProblem(raw, names))
    }

    /** 模型漏写 </turn> 很常见，不能因为少一个闭合标签就整轮作废。 */
    @Test
    fun toleratesMissingClosingTag() {
        val raw = "<turn name=\"林晚桐\">\n<state>{}</state>\n甲\n" +
            "<turn name=\"沈知意\">\n<state>{}</state>\n乙"
        val turns = Prompt.splitTurns(raw)
        assertEquals(2, turns.size)
        assertEquals("林晚桐", turns[0].name)
        assertEquals("沈知意", turns[1].name)
        // 第一段不能把第二段的内容吃掉
        assertTrue(turns[0].raw.contains("甲"))
        assertFalse(turns[0].raw.contains("乙"))
        assertTrue(turns[1].raw.contains("乙"))
        assertNull(Prompt.duoProblem(raw, names))
    }

    @Test
    fun notDuoWhenNotTwoMembers() {
        assertNull(Prompt.duoProblem("随便什么", listOf("只有一个人")))
        assertNull(Prompt.duoProblem("随便什么", emptyList()))
    }

    private fun buildDuo(): String = Prompt.build(
        name = "两人", desc = "客厅", persona = "", scenario = "", greeting = "", example = "",
        state = CharState(),
        worlds = emptyList(), memories = emptyList(), isGroup = true,
        memberNames = names,
        duo = listOf(
            DuoMember("林晚桐", CharState(m = 71, d = 33, de = 12, shame = 40, thought = "他怎么还不说话")),
            DuoMember("沈知意", CharState(m = 22, d = 51, de = 30, shame = 15, thought = "又是她先开口"))
        )
    )

    @Test
    fun promptCarriesBothStatesSeparately() {
        val s = buildDuo()
        assertTrue(s.contains("【本轮安排】"))
        assertTrue(s.contains("《林晚桐》[m] 心情 71"))
        assertTrue(s.contains("《沈知意》[m] 心情 22"))
        assertTrue(s.contains("《林晚桐》上一轮没说完的心里话：他怎么还不说话"))
        assertTrue(s.contains("《沈知意》上一轮没说完的心里话：又是她先开口"))
        // 不能再出现那份没人认领的默认状态，否则模型看到两套互相矛盾的数值
        assertFalse(s.contains("[m] 心情 50"))
    }

    @Test
    fun promptShowsTurnFormatWithRealNames() {
        val s = buildDuo()
        assertTrue(s.contains("<turn name=\"林晚桐\">"))
        assertTrue(s.contains("<turn name=\"沈知意\">"))
        assertTrue(s.contains("顺序固定：先 林晚桐，再 沈知意"))
    }

    @Test
    fun duoRulesComeBeforePerformanceRules() {
        val s = buildDuo()
        assertTrue(s.indexOf("【本轮安排】") < s.indexOf("【表演要求】"))
    }

    /** 非双人时不出现任何双人内容，避免普通群聊被误伤。 */
    @Test
    fun noDuoContentWhenNotDuo() {
        val s = Prompt.build(
            name = "群", desc = "d", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = true,
            memberNames = listOf("甲", "乙", "丙")
        )
        assertFalse(s.contains("【本轮安排】"))
        assertFalse(s.contains("<turn"))
    }
}
