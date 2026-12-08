package com.airoleplay.app

import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.Summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 核心记忆。
 *
 * 思路取自 RisuAI 的 SuperMemory：把旧核心记忆和新记忆反复折叠成一条主线，
 * 而不是指望「一条记忆记住六轮」。所以这里测的是「什么时候压」「压什么」「怎么洗」，
 * 外加 3.11.0 新增的两件事：长记忆分节、超上下文时怎么裁。
 */
class SummaryTest {

    private fun mem(text: String, ts: Long = 0) =
        MemoryNode(id = "m$ts", ownerId = "o", chatId = "c", text = text, ts = ts)

    // ── 触发 ──────────────────────────────────────────

    @Test
    fun needsSummaryOnlyAfterEnoughNewMemories() {
        assertTrue(Summary.needsSummary(totalMemories = 6, summarizedCount = 0, every = 6))
        assertFalse(Summary.needsSummary(totalMemories = 5, summarizedCount = 0, every = 6))
        // 已经压过 6 条，总数 10，只多了 4 条，还不够
        assertFalse(Summary.needsSummary(totalMemories = 10, summarizedCount = 6, every = 6))
        assertTrue(Summary.needsSummary(totalMemories = 12, summarizedCount = 6, every = 6))
    }

    @Test
    fun everyZeroDisablesSummary() {
        assertFalse(Summary.needsSummary(totalMemories = 100, summarizedCount = 0, every = 0))
    }

    @Test
    fun emptyHistoryNeverTriggers() {
        assertFalse(Summary.needsSummary(totalMemories = 0, summarizedCount = 0, every = 1))
    }

    // ── 提示词 ────────────────────────────────────────

    @Test
    fun shortCoreStaysNarrative() {
        val text = Summary.system(600)

        assertTrue(text.contains("600 字"))
        // 短记忆不拆四节（分节反而浪费 token），但事件簿必须单独成节：
        // 它不参与正文裁剪，混在叙述里会被 fit 掉
        assertFalse("短记忆不该要求四节正文", text.contains("## 人物与关系"))
        assertTrue("短记忆也要输出事件簿", text.contains("## 关键事件"))
    }

    @Test
    fun longCoreRequiresFourSections() {
        val text = Summary.system(8000)

        assertTrue(text.contains("8000 字"))
        Summary.SECTIONS.forEach { assertTrue("缺小节：$it", text.contains("## $it")) }
        // 8000 字必须同时给出占比，否则模型会把四节写成一样长
        assertTrue(text.contains("55%"))
    }

    @Test
    fun userPromptIncludesOldCoreAndNewMemories() {
        val text = Summary.user(
            "她答应了周末去看海。",
            listOf(mem("第 6 轮：你说「早点睡」；她回应「知道了」。", 1))
        )

        assertTrue(text.contains("【已有核心记忆】"))
        assertTrue(text.contains("她答应了周末去看海。"))
        assertTrue(text.contains("【新增记忆】"))
        assertTrue(text.contains("早点睡"))
    }

    @Test
    fun firstCoreHasNoOldPart() {
        val text = Summary.user("", listOf(mem("第 6 轮：你说「在吗」", 1)))

        assertTrue(text.contains("第一次整理"))
    }

    @Test
    fun tinyIncrementTellsModelToPatchNotRewrite() {
        val text = Summary.user("很长的旧核心记忆", listOf(mem("她今天换了工作", 1)))
        assertTrue("新增很少时应要求局部修改", text.contains("不要重写全文"))
    }

    // ── 清洗 ──────────────────────────────────────────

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
    fun cleanKeepsLongCoreIntact() {
        // 8000 字的正文不能被 2000 字的老上限砍掉
        val body = "那天下午她在码头等了很久，直到潮水退去才离开。".repeat(300)

        val out = Summary.clean("核心记忆：\n$body", 8000)

        assertEquals(body.trim(), out)
    }

    @Test
    fun cleanHandlesBlank() {
        assertEquals("", Summary.clean("   ", 600))
    }

    // ── 分节与裁剪 ────────────────────────────────────

    @Test
    fun splitSectionsFindsFourParts() {
        val core = "## 人物与关系\n甲\n\n## 已发生的事\n乙\n\n## 约定与承诺\n丙\n\n## 未解悬念\n丁"

        val parts = Summary.splitSections(core)

        assertEquals(4, parts.size)
        assertEquals("人物与关系", parts[0].first)
        assertEquals("乙", parts[1].second)
    }

    @Test
    fun fitKeepsAllSectionsAndDropsOldestEvents() {
        val head = "人物介绍。".repeat(60)
        val events = (1..120).joinToString("\n") { "事件$it。" } + "\n最后一件事发生了。"
        val core = "## 人物与关系\n$head\n\n## 已发生的事\n$events\n\n" +
            "## 约定与承诺\n${"约定内容。".repeat(40)}\n\n## 未解悬念\n${"悬念。".repeat(20)}"

        val out = Summary.fit(core, 900)

        assertTrue("裁完超预算太多：" + out.length, out.length < 1300)
        Summary.SECTIONS.forEach { assertTrue("裁完缺了 $it", out.contains("## $it")) }
        assertFalse("最早的事应被丢掉", out.contains("事件1。"))
        assertTrue("最近的事必须留下", out.contains("最后一件事"))
        assertTrue("保留的应是尾部", out.contains("事件120。"))
    }

    @Test
    fun fitReturnsShortCoreUnchanged() {
        val core = "## 人物与关系\n甲"
        assertEquals(core, Summary.fit(core, 8000))
    }

    @Test
    fun fitKeepsTailOfLegacyNarrative() {
        // 3.10 及以前的摘要没有小节，只有一段话
        val old = "第一段。".repeat(200) + "最后一段特别重要。"

        val out = Summary.fit(old, 300)

        assertTrue(out.contains("最后一段特别重要"))
        assertTrue(out.startsWith("（早期内容已省略）"))
    }

    @Test
    fun estimateTokensUsesChineseOnePointFive() {
        assertEquals(15, Summary.estimateTokens("十个汉字一二三四五六"))
    }
}
