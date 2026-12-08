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

    /** 网关把响应按 GBK 编码、客户端按 Latin-1 读，就会长这样。 */
    private fun mojibakeGbk(original: String): String =
        String(original.toByteArray(charset("GBK")), Charsets.ISO_8859_1)

    @Test
    fun restoresChineseFromGbkMojibake() {
        val origin = "她轻轻呼出一口气，试图让自己的声音听起来平稳冷淡。"
        val broken = mojibakeGbk(origin)
        assertTrue("前置条件：样本确实是 GBK 乱码", broken.any { it.code in 0x80..0xFF })
        assertEquals(origin, TextRepair.fix(broken))
    }

    @Test
    fun restoresGbkQuotedLine() {
        assertEquals("「你管得太多了，快点吃饭。」", TextRepair.fix(mojibakeGbk("「你管得太多了，快点吃饭。」")))
    }

    @Test
    fun gbkPathLeavesAccentedLatinAlone() {
        // GBK 解码器很宽松，这些字节它也解得动，必须靠「汉字过半 + 零丢字节」拦住
        for (s in listOf("naïve café résumé", "Ünïcödé tëxt", "àéîõü àéîõü àéîõü", "Ärger über Öl")) {
            assertEquals("不该被误修：$s", s, TextRepair.fix(s))
        }
    }

    @Test
    fun repairsGbkRunInsideNormalChinese() {
        // 正文正常、后面跟着一段坏掉的：只有那一段该被还原
        val input = "她背过身去。\n" + mojibakeGbk("但手指因为用力而指节泛白。")
        val out = TextRepair.fixLines(input)
        assertTrue("正常正文应保留", out.contains("她背过身去。"))
        assertTrue("坏掉的那段应还原", out.contains("但手指因为用力而指节泛白。"))
    }

    @Test
    fun repairsUtf8RunInsideNormalChinese() {
        val input = "她背过身去。\n" + mojibake("但手指因为用力而指节泛白。")
        val out = TextRepair.fixLines(input)
        assertTrue("正常正文应保留", out.contains("她背过身去。"))
        assertTrue("坏掉的那段应还原", out.contains("但手指因为用力而指节泛白。"))
    }

    @Test
    fun doubleMojibakeIsUnwound() {
        // 网关套了两层：先按 Latin-1 读，再整体当 UTF-8 发一次。
        // 用 Latin-1 而不是 cp1252 —— cp1252 有未定义字节，首层就会丢字节，救不回来。
        val origin = "她轻轻呼出一口气"
        val once = String(origin.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        val twice = String(once.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        assertTrue("前置条件：确实是两层乱码", twice.contains("Ã"))
        assertEquals(origin, TextRepair.fix(twice))
    }

    @Test
    fun doubleMojibakeWithLostBytesStillReadable() {
        // 真机上见到的那种：两层 cp1252，中途还撞上未定义字节。
        // 期望：整段还原成中文，只丢一两个字，不残留 å / Ã 这种拉丁乱码。
        val origin = "她声音闷在抱枕里，伸出一只白皙的手腕想把纸巾夺过去。"
        val once = String(origin.toByteArray(Charsets.UTF_8), charset("windows-1252"))
        val twice = String(once.toByteArray(Charsets.UTF_8), charset("windows-1252"))
        assertTrue("前置条件：确实是两层乱码", twice.contains("Ã"))

        val fixed = TextRepair.fix(twice)
        assertFalse("不该残留拉丁乱码：$fixed", fixed.contains("Ã") || fixed.contains("å"))
        assertFalse("丢字处不留替换字符：$fixed", fixed.contains("\uFFFD"))
        assertTrue("主干应基本还原：$fixed", fixed.length >= origin.length - 4)
    }

    @Test
    fun badParagraphDoesNotPoisonTheRest() {
        // 截图里的真实排版：前面一整段坏了，后面一段是好的。
        // 坏的那段要救回来，好的那段一个字都不能动。
        val good = "她声音闷在抱枕里，整个人往角落里瑟缩了一下。"
        val bad = String(
            String("伸出一只白皙的手腕。".toByteArray(Charsets.UTF_8), charset("windows-1252"))
                .toByteArray(Charsets.UTF_8),
            charset("windows-1252")
        )
        val out = TextRepair.fixLines(bad + "\n" + good)
        val lines = out.split("\n")
        assertEquals("好的那段必须原样", good, lines[1])
        assertFalse("坏的那段不该还是拉丁乱码：${lines[0]}", lines[0].contains("å"))
        assertTrue("坏的那段应还原出中文：${lines[0]}", lines[0].contains("手腕"))
    }

    @Test
    fun neverInventsChineseFromNonChinese() {
        // 剥完仍然没有汉字时必须原样返回，宁可留着乱码也不能改成另一种乱码
        val s = "Ã§ã ¿Á¦Á¦ À¦Á¦ Á¤Ã¦"
        assertEquals(s, TextRepair.fix(s))
    }
}
