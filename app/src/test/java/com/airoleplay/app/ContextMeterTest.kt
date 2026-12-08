package com.airoleplay.app

import com.airoleplay.app.domain.ContextMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 预算面板的算法：切段、合并、估算。
 *
 * 这里不测界面，只测「面板上的数字和实际发出去的对得上」——这是这个功能唯一的承诺。
 */
class ContextMeterTest {

    private val system = buildString {
        appendLine("你正在参与一场沉浸式中文角色扮演。")
        appendLine("【角色描述】")
        appendLine("她住在海边，话不多。")
        appendLine("【角色设定】")
        appendLine("姓名：莉薇娅")
        appendLine("【玩家设定】")
        appendLine("称呼：阿澈")
        appendLine("【当前状态值】")
        appendLine("[m] 心情 60")
        appendLine("【对话记忆】")
        appendLine("- 她答应过陪我去看海")
        appendLine("【表演要求】")
        appendLine("1. 用动作代替抒情。")
        appendLine("【输出格式】")
        appendLine("第一行必须是状态块。")
    }

    @Test
    fun `切段之后各段相加等于原文总长`() {
        val sections = ContextMeter.split(system)
        assertEquals("不能丢字也不能重复计", system.length, sections.sumOf { it.chars })
        assertTrue(sections.any { it.name == "角色描述" })
        assertTrue(sections.any { it.name == "基础指令" })
        assertTrue(sections.any { it.name == "对话记忆" })
    }

    @Test
    fun `人设类的小段合并成一块`() {
        val bucket = ContextMeter.bucket(ContextMeter.split(system))
        val names = bucket.map { it.name }
        assertEquals(listOf("基础指令", "人设与设定", "状态与日程", "对话记忆", "规则与格式"), names)
        val human = bucket.first { it.name == "人设与设定" }.chars
        val raw = ContextMeter.split(system)
            .filter { it.name in setOf("角色描述", "角色设定", "玩家设定") }
            .sumOf { it.chars }
        assertEquals(raw, human)
    }

    @Test
    fun `token 估算和核心记忆预算用同一个系数`() {
        // coreBudgetChars 是 tokens / 1.5，这里反过来必须得到同一个数
        assertEquals(1000, ContextMeter.estimateTokens(1500))
        // 每条消息还要加上角色标记的开销
        assertEquals(1008, ContextMeter.estimateTokens(1500, messages = 2))
    }

    @Test
    fun `量出来的总数等于各段之和 且包含历史与注释`() {
        val report = ContextMeter.measure(
            chatId = "c1",
            model = "gpt-4o",
            contextTokens = 8192,
            system = system,
            history = listOf("user" to "在吗", "assistant" to "在。"),
            historyDropped = 3,
            userText = "今天去海边吗",
            noteText = "这几轮不要推进剧情",
            memoryCount = 5,
            pinnedCount = 2,
            coreChars = 900,
            coreBudget = 1600
        )
        assertEquals(report.parts.sumOf { it.chars }, report.totalChars)
        val history = report.parts.first { it.name == "历史对话" }
        assertTrue("被挤掉几条要写在括号里", history.note.contains("3 条"))
        assertTrue(report.parts.any { it.name == "作者注释" })
        assertTrue(report.parts.any { it.name == "本条消息" })
        assertEquals(5, report.memoryCount)
        assertEquals(2, report.pinnedCount)
    }

    @Test
    fun `占比到了八十就提醒接近上限`() {
        val big = "字".repeat(20_000)
        val report = ContextMeter.measure(
            chatId = "c1",
            model = "small",
            contextTokens = 8192,
            system = big,
            history = emptyList(),
            historyDropped = 0,
            userText = "",
            noteText = "",
            memoryCount = 0,
            pinnedCount = 0,
            coreChars = 0,
            coreBudget = 0
        )
        assertTrue(report.nearLimit)
        assertTrue("比例不能超过四位数", report.percent <= 999)
    }

    @Test
    fun `核心记忆顶到预算时要标出来`() {
        fun report(core: Int, budget: Int) = ContextMeter.measure(
            chatId = "c1", model = "m", contextTokens = 8192, system = "【核心记忆】\n短",
            history = emptyList(), historyDropped = 0, userText = "", noteText = "",
            memoryCount = 0, pinnedCount = 0, coreChars = core, coreBudget = budget
        )
        assertTrue("用到 95% 就算顶格", report(980, 1000).coreCapped)
        assertFalse("还差得远就不提示", report(400, 1000).coreCapped)
        assertFalse("关掉自动裁剪（MAX_VALUE）永远不算顶格", report(99999, Int.MAX_VALUE).coreCapped)
    }

    @Test
    fun `小比例不能显示成零`() {
        val report = ContextMeter.measure(
            chatId = "c1", model = "big-ctx", contextTokens = 128_000,
            system = "字".repeat(1500), history = emptyList(), historyDropped = 0,
            userText = "", noteText = "", memoryCount = 0, pinnedCount = 0,
            coreChars = 0, coreBudget = 0
        )
        // 1000 / 128000 = 0.78%，整数算会变成 0%——那看着像坏了
        assertEquals(0, report.percent)
        assertEquals("0.8%", report.percentText())
    }

    @Test
    fun `空系统提示不会切出空段`() {
        assertTrue(ContextMeter.split("").isEmpty())
        val onlyHead = ContextMeter.split("你正在参与。")
        assertEquals(1, onlyHead.size)
        assertEquals("系统提示", onlyHead.first().name)
    }
}
