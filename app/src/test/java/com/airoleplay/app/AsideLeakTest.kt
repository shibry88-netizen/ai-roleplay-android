package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 旁白泄露。
 *
 * 用户报的现象：发「（乘着她没发现，我订了两张电影票）」，角色回复里却知道他订了票。
 * 根因有三层，缺一层都堵不住：
 *  1. 模型把整条 user 消息当成「玩家告诉它的信息」，旁白也被当成事实；
 *  2. 记忆生成时把用户原话（含旁白）写进【记忆】，下一轮它从记忆里读到；
 *  3. 光在 system 里写「（）是旁白」，没有说「她不知道」，模型没有知情边界可依据。
 */
class AsideLeakTest {

    // ---------- annotateUser ----------

    @Test
    fun secretAsideIsMarkedAsUnknowable() {
        val out = Prompt.annotateUser("（乘着她没发现，我快速的用手机订了两张电影票）")

        assertTrue(out.contains("她无从得知"))
        assertTrue(out.contains("订了两张电影票"))
    }

    @Test
    fun whisperingAsideIsAlsoUnknowable() {
        // 「悄悄」「背着」这类词同样是「她不知道」的信号
        assertTrue(Prompt.annotateUser("（悄悄把信塞进抽屉）").contains("她无从得知"))
        assertTrue(Prompt.annotateUser("（背着她联系了她姐姐）").contains("她无从得知"))
    }

    @Test
    fun plainAsideIsMarkedButNotHidden() {
        // 「推门走进来」是换场动作，归到场外事实——但绝不是「她无从得知」
        val out = Prompt.annotateUser("（我推开门走进来）")

        assertTrue(out, out.contains("旁白·场外事实"))
        assertFalse(out.contains("她无从得知"))
    }

    @Test
    fun textWithoutAsideIsUntouched() {
        val src = "今天想吃什么？"

        assertEquals(src, Prompt.annotateUser(src))
    }

    @Test
    fun halfWidthParenthesesAreHandled() {
        val out = Prompt.annotateUser("(偷偷看了眼手机)")

        assertTrue(out.contains("她无从得知"))
        // 统一输出全角，避免模型看到两种括号以为是两种语义
        assertTrue(out.startsWith("（"))
    }

    @Test
    fun emptyParenthesesStayAsIs() {
        val src = "（）"
        assertEquals(src, Prompt.annotateUser(src))
    }

    @Test
    fun dialogueOutsideAsideIsUntouched() {
        val out = Prompt.annotateUser("「你回来了」我笑着说。（心里松了一口气）")

        assertTrue(out.contains("「你回来了」"))
        // 「心里」是内心活动，她同样无从得知
        assertTrue(out.contains("她无从得知：心里松了一口气"))
    }

    // ---------- perceivedUserText：记忆入库前的过滤 ----------

    @Test
    fun secretAsideIsStrippedFromMemory() {
        val out = Prompt.perceivedUserText("「今天好累」（乘着她没发现，我订了两张电影票）")

        assertFalse(out.contains("电影票"))
        assertTrue(out.contains("今天好累"))
    }

    @Test
    fun visibleAsideIsKeptInMemory() {
        val out = Prompt.perceivedUserText("（我推开门走进来）「我回来了」")

        assertTrue(out.contains("推开门"))
        assertTrue(out.contains("我回来了"))
    }

    @Test
    fun onlySecretAsideYieldsBlank() {
        // 玩家整句都在偷偷做事，记忆里就不该留下任何内容
        assertEquals("", Prompt.perceivedUserText("（偷偷看了她的手机）"))
    }

    @Test
    fun perceivedTextWithoutAsideIsUntouched() {
        val src = "你今天怎么回来这么晚？"
        assertEquals(src, Prompt.perceivedUserText(src))
    }

    // ---------- system prompt 里的知情边界 ----------

    private fun build(): String = Prompt.build(
        name = "朱玉莹",
        desc = "妹妹",
        persona = "嘴硬心软",
        scenario = "家里",
        greeting = "",
        example = "",
        state = CharState(),
        worlds = emptyList(),
        memories = emptyList(),
        isGroup = false
    )

    @Test
    fun promptStatesTheBoundaryExplicitly() {
        val text = build()

        // 四条缺一不可：旁白是什么、哪些是既成事实、哪些她不知道、知道之后的禁令
        assertTrue(text.contains("圆括号（）里是旁白"))
        assertTrue(text.contains("场外事实"))
        assertTrue(text.contains("她一律不知道"))
        assertTrue(text.contains("不得提起、暗示"))
    }

    // ---------- 摘要段与记忆段的顺序 ----------

    @Test
    fun summaryRendersBeforeMemories() {
        val text = Prompt.build(
            name = "朱玉莹", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(),
            memories = listOf(MemoryNode(id = "m1", ownerId = "o", chatId = "c", text = "第 6 轮：你说「早点睡」")),
            isGroup = false,
            summary = "她答应了周末去看海。"
        )

        val summaryAt = text.indexOf("【核心记忆】")
        val memoryAt = text.indexOf("【对话记忆】")
        assertTrue(summaryAt > 0)
        assertTrue(memoryAt > summaryAt)
        assertTrue(text.contains("她答应了周末去看海"))
    }

    @Test
    fun blankSummaryAddsNoSection() {
        assertFalse(build().contains("【核心记忆】"))
    }

    // ---------- 前置文档 ----------

    @Test
    fun preDocGoesBeforeEverything() {
        val text = Prompt.build(
            name = "朱玉莹", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = false,
            preDoc = "回答时始终保持第二人称。"
        )

        val docAt = text.indexOf("【前置文档】")
        assertTrue(docAt >= 0)
        // 用户要的就是「排在所有 prompt 之前」
        assertTrue(docAt < text.indexOf("你正在参与"))
        assertTrue(text.contains("回答时始终保持第二人称。"))
    }

    @Test
    fun blankPreDocAddsNoSection() {
        assertFalse(build().contains("【前置文档】"))
    }
}
