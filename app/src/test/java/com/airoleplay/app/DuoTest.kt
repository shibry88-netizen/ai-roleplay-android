package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Fact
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
            DuoMember(
                "林晚桐", CharState(m = 71, d = 33, de = 12, shame = 40, thought = "他怎么还不说话"),
                desc = "住你对门的邻居人妻，丈夫出差两周。",
                persona = "表面端庄，私下完全是另一副样子；被拆穿会笑着转移话题。",
                scenario = "她的公寓客厅，傍晚。",
                greeting = "「进来吧，站门口像什么样子。」",
                example = "你：今天怎么样？\n她：还行。",
                supplement = "她不许提她丈夫的工作。",
                facts = listOf(Fact("称呼", "阿澈"))
            ),
            DuoMember(
                "沈知意", CharState(m = 22, d = 51, de = 30, shame = 15, thought = "又是她先开口"),
                desc = "林晚桐的表妹，魔都大学大一。",
                persona = "嘴上不饶人，最爱拆表姐的台。",
                scenario = "同一个客厅。",
                greeting = "「哟，表姐又在装贤惠。」",
                supplement = "她说话带点上海口音。",
                facts = listOf(Fact("称呼", "表哥"))
            )
        )
    )

    /**
     * 两个人的人设必须各写一份。
     *
     * 3.30.0 的真 bug：群聊的 ownerId 是群 id，取不到角色，desc/persona/scenario/
     * greeting/example/supplement/facts 全是空串 —— 提示词里只剩「你同时扮演 A、B」。
     * 玩家在角色卡里写的性格、口吻、禁忌全部失效，所以怎么聊都「怪怪的」。
     */
    @Test
    fun promptCarriesBothPersonas() {
        val s = buildDuo()
        // 各自的人设都在，且挂着名字
        assertTrue("林晚桐的性格要进提示词", s.contains("《林晚桐》"))
        assertTrue(s.contains("表面端庄，私下完全是另一副样子"))
        assertTrue(s.contains("《沈知意》"))
        assertTrue(s.contains("嘴上不饶人，最爱拆表姐的台"))
        // 场景、开场白、对话示例也要在
        assertTrue(s.contains("她的公寓客厅，傍晚。"))
        assertTrue(s.contains("「进来吧，站门口像什么样子。」"))
        assertTrue(s.contains("「哟，表姐又在装贤惠。」"))
        // 要写明两份设定互不通用
        assertTrue(s.contains("上面两份设定互不通用"))
        assertTrue(s.contains("不要把两个人的性格揉成一个"))
    }

    /** 补充设定与事实卡必须挂名字，否则「她不许提丈夫」会被当成两个人的共同约束。 */
    @Test
    fun supplementsAndFactsArePerPerson() {
        val s = buildDuo()
        assertTrue("补充设定要按人分开", s.contains("只约束本人，不要套到另一个人身上"))
        assertTrue(s.contains("《林晚桐》她不许提她丈夫的工作。"))
        assertTrue(s.contains("《沈知意》她说话带点上海口音。"))
        // 事实卡也要挂名字
        assertTrue(s.contains("每个人各自已经确立的事实"))
        assertTrue(s.contains("称呼：阿澈"))
        assertTrue(s.contains("称呼：表哥"))
        // 群聊简介不该再被当成「角色描述」塞进去
        assertFalse("双人时不该出现单人版的【角色描述】", s.contains("【角色描述】"))
    }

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

    /** 非双人时不出现双人专属规则；三人以上自己用 <turn> 分段，但不能带上「本轮安排」。 */
    @Test
    fun noDuoContentWhenNotDuo() {
        val s = Prompt.build(
            name = "群", desc = "d", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = true,
            memberNames = listOf("甲", "乙", "丙")
        )
        assertFalse(s.contains("【本轮安排】"))
        assertFalse(s.contains("本轮输出两段"))
        assertFalse(s.contains("顺序固定：先"))
    }
}
