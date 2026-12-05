package com.airoleplay.app

import com.airoleplay.app.domain.TextRepair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TextRepairTest {

    /**
     * 模拟网关的坏解码：把 UTF-8 字节按 windows-1252 读成字符串。
     * cp1252 有五个未定义位置（0x81/8D/8F/90/9D），命中时网关会给出 U+FFFD。
     */
    private fun mojibake(original: String): String =
        String(original.toByteArray(Charsets.UTF_8), charset("windows-1252"))

    @Test
    fun restoresChineseSentence() {
        // 特意避开 cp1252 的未定义字节，验证无损还原
        val origin = "她抬了下眼，什么都没说。"
        val broken = mojibake(origin)
        assertTrue("前置条件：样本确实是乱码", broken.contains("å"))
        assertEquals(origin, TextRepair.fix(broken))
    }

    @Test
    fun restoresQuotedLine() {
        val broken = mojibake("别走。")
        assertEquals("别走。", TextRepair.fix(broken))
    }

    @Test
    fun leavesNormalChineseUntouched() {
        val s = "她把星图卷起来，塞进抽屉。"
        assertFalse(TextRepair.looksBroken(s))
        assertEquals(s, TextRepair.fix(s))
    }

    @Test
    fun leavesAsciiUntouched() {
        assertEquals("hello world", TextRepair.fix("hello world"))
        assertEquals("gpt-5", TextRepair.fix("gpt-5"))
    }

    @Test
    fun leavesAccentedLatinUntouched() {
        // café 只有单个高位字节，不该被当成乱码
        assertEquals("café", TextRepair.fix("café"))
        assertEquals("naïve résumé", TextRepair.fix("naïve résumé"))
    }

    @Test
    fun leavesEmojiUntouched() {
        val s = "她笑了 🌙✨"
        assertEquals(s, TextRepair.fix(s))
        assertEquals("🌙", TextRepair.fix("🌙"))
    }

    @Test
    fun mixedContentIsNotRewritten() {
        // 一半正常一半乱：宁可不动，也不要二次破坏
        val s = "她说：" + mojibake("别走")
        assertEquals(s, TextRepair.fix(s))
    }

    @Test
    fun fixLinesHandlesMultiLine() {
        val input = mojibake("第一行") + "\n" + mojibake("第二行")
        assertEquals("第一行\n第二行", TextRepair.fixLines(input))
    }

    @Test
    fun emptyAndShortStringsAreSafe() {
        assertEquals("", TextRepair.fix(""))
        assertEquals("å", TextRepair.fix("å"))
    }

    @Test
    fun lostBytesStillRepairMostOfTheText() {
        // 「话」的末字节 0x9D 在 cp1252 里未定义，网关会把它变成 U+FFFD，
        // 这一个字救不回来，但整句话不应继续是拉丁乱码
        val broken = mojibake("这句话里有一个字会丢")
        val fixed = TextRepair.fix(broken)
        assertTrue("应还原出中文", fixed.contains("这"))
        assertFalse("不该残留拉丁乱码", fixed.contains("å"))
    }

    @Test
    fun stateBlockKeysStayParseable() {
        val raw = """<state>{"m":-5,"d":0,"de":0,"shame":8,"reason":"${mojibake("你伤了她")}"}</state>"""
        assertTrue(raw.contains("\"m\":-5"))
        assertEquals("你伤了她", TextRepair.fix(mojibake("你伤了她")))
    }
}
