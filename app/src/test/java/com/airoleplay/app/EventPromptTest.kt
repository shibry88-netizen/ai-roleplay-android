package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 概率事件注入的行为回归。
 *
 * 三条必须成立的不变量：
 *  1. 没有事件时整段不出现 —— 每轮都塞一句「本轮没有事件」纯属白烧 token。
 *  2. 命中时必须写清「怎么反应由她的性格决定」，否则一条环境事件就能盖掉人设。
 *  3. 事件段必须在【表演要求】之前：提示词越靠后权重越高，放前面压不住默认倾向。
 */
class EventPromptTest {

    private fun build(event: String?): String = Prompt.build(
        name = "林晚桐",
        desc = "安静，话少",
        persona = "",
        scenario = "",
        greeting = "",
        example = "",
        state = CharState(),
        worlds = emptyList(),
        memories = emptyList(),
        isGroup = false,
        event = event
    )

    @Test
    fun noEventMeansNoSection() {
        assertFalse(build(null).contains("【突发】"))
    }

    @Test
    fun blankEventMeansNoSection() {
        assertFalse(build("   ").contains("【突发】"))
    }

    @Test
    fun eventAppearsWithGuardrail() {
        val s = build("门外传来敲门声")
        assertTrue(s.contains("【突发】"))
        assertTrue(s.contains("门外传来敲门声"))
        // 这句是防出戏的关键：只规定事情发生，不规定她怎么表现
        assertTrue(s.contains("她怎么反应由她的性格决定"))
        assertTrue(s.contains("不要生硬宣布"))
    }

    @Test
    fun eventSitsBeforePerformanceRules() {
        val s = build("窗外开始下雨")
        val eventAt = s.indexOf("【突发】")
        val rulesAt = s.indexOf("【表演要求】")
        assertTrue("事件段应当存在", eventAt >= 0)
        assertTrue("事件段应当排在表演要求之前", eventAt < rulesAt)
    }

    @Test
    fun eventSitsAfterSupplement() {
        // 补充设定是用户手写的最高优先级设定，事件不能压过它
        val s = Prompt.build(
            name = "林晚桐",
            desc = "安静",
            persona = "",
            scenario = "",
            greeting = "",
            example = "",
            state = CharState(),
            worlds = emptyList(),
            memories = emptyList(),
            isGroup = false,
            supplement = "她其实不会做饭",
            event = "厨房传来糊味"
        )
        assertTrue(s.indexOf("【补充设定】") < s.indexOf("【突发】"))
    }
}
