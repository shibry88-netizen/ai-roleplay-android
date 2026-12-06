package com.airoleplay.app

import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.Summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 剧情摘要。
 *
 * 思路取自 RisuAI 的 SuperMemory：把旧摘要和新记忆反复折叠成一段主线，
 * 而不是指望「一条记忆记住六轮」。所以这里测的是「什么时候压」「压什么」「怎么洗」。
 */
class SummaryTest {

    private fun mem(text: String, ts: Long = 0) =
        MemoryNode(id = "m$ts", ownerId = "o", chatId = "c", text = text, ts = ts)

    @Test
    fun needsSummaryOnlyAfterEnoughNewMemories() {
        assertTrue(Summary.needsSummary(totalMemories = 4, summarizedCount = 0, every = 4))
        assertFalse(Summary.needsSummary(totalMemories = 3, summarizedCount = 0, every = 4))
        // 已经压过 4 条，总数 6，只多了 2 条，还不够
        assertFalse(Summary.needsSummary(totalMemories = 6, summarizedCount = 4, every = 4))
        assertTrue(Summary.needsSummary(totalMemories = 8, summarizedCount = 4, every = 4))
    }

    @Test
    fun everyZeroDisablesSummary() {
        assertFalse(Summary.needsSummary(totalMemories = 100, summarizedCount = 0, every = 0))
    }

    @Test
    fun emptyHistoryNeverTriggers() {
        assertFalse(Summary.needsSummary(totalMemories = 0, summarizedCount = 0, every = 1))
    }

    @Test
    fun systemPromptCarriesLengthLimit() {
        val text = Summary.system(600)

        assertTrue(text.contains("600 字"))
        assertTrue(text.contains("约定与承诺"))
        assertTrue(text.contains("不要标题"))
    }

    @Test
    fun userPromptIncludesOldSummaryAndNewMemories() {
        val text = Summary.user(
            "她答应了周末去看海。",
            listOf(mem("第 6 轮：你说「早点睡」；她回应「知道了」。", 1))
        )

        assertTrue(text.contains("【已有摘要】"))
        assertTrue(text.contains("她答应了周末去看海。"))
        assertTrue(text.contains("【新增记忆】"))
        assertTrue(text.contains("早点睡"))
    }

    @Test
    fun firstSummaryHasNoOldPart() {
        val text = Summary.user("", listOf(mem("第 6 轮：你说「在吗」", 1)))

        assertTrue(text.contains("第一次整理"))
        assertFalse(text.contains("【已有摘要】\n\n\n"))
    }

    @Test
    fun cleanStripsCodeFenceAndPrefix() {
        val raw = "```text\n摘要：她答应周末去看海。\n```"

        val out = Summary.clean(raw, 600)

        assertEquals("她答应周末去看海。", out)
    }

    @Test
    fun cleanDropsSelfIntroduction() {
        val raw = "好的，我为你整理如下。\n她答应周末去看海。"

        val out = Summary.clean(raw, 600)

        assertFalse(out.contains("我为你整理"))
        assertTrue(out.contains("她答应周末去看海"))
    }

    @Test
    fun cleanKeepsNormalText() {
        val raw = "她答应周末去看海。\n后来下起了雨。"

        assertEquals(raw, Summary.clean(raw, 600))
    }

    @Test
    fun cleanCutsRunawayOutput() {
        // 模型不听话写了三千字，绝不能整段灌进 system prompt
        val raw = "她说了很多话。".repeat(600)

        val out = Summary.clean(raw, 300)

        assertTrue(out.length < 600)
        assertTrue(out.endsWith("。"))
    }

    @Test
    fun cleanHandlesBlank() {
        assertEquals("", Summary.clean("   ", 600))
    }
}
