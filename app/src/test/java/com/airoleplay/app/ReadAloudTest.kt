package com.airoleplay.app

import com.airoleplay.app.domain.ReadAloud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 朗读前的文本清洗。读错标点可以忍，把状态块和星号念出来不行。
 */
class ReadAloudTest {

    @Test
    fun removesActionAsterisks() {
        assertEquals("她低下头，声音很轻。", ReadAloud.speakable("*她低下头*，声音很轻。"))
        assertEquals("她笑了。", ReadAloud.speakable("**她笑了。**"))
    }

    @Test
    fun keepsSpokenContent() {
        val out = ReadAloud.speakable("「你回来了。」她把门推开。")
        assertTrue(out.contains("你回来了"))
        assertTrue(out.contains("她把门推开"))
    }

    @Test
    fun stripsStateBlock() {
        val raw = "「今天不想出门。」\n<state>{\"m\":50,\"d\":20}</state>"
        val out = ReadAloud.speakable(raw)
        assertFalse(out.contains("state"))
        assertFalse(out.contains("{"))
        assertTrue(out.startsWith("「今天不想出门"))
    }

    @Test
    fun stripsMarkdownHeadingsAndBullets() {
        val out = ReadAloud.speakable("### 晚上\n- 先吃饭\n- 再看电影")
        assertFalse(out.contains("#"))
        assertFalse(out.contains("- "))
        assertTrue(out.contains("晚上"))
    }

    @Test
    fun capsAtSentenceBoundary() {
        val raw = "这是一句很长的话。".repeat(300)
        val out = ReadAloud.speakable(raw)
        assertTrue(out.length <= ReadAloud.MAX)
        assertTrue(out.endsWith("。") || out.endsWith("…"))
    }

    @Test
    fun punctuationOnlyIsSilent() {
        assertEquals("", ReadAloud.speakable("……？！"))
        assertEquals("", ReadAloud.speakable("   "))
    }
}
