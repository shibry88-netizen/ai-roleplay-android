package com.airoleplay.app

import com.airoleplay.app.domain.ImageTranslate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 翻译层的输出清洗。
 *
 * 对话模型不会老实只吐 tag：代码块、编号、「Tags:」前缀、中英对照都很常见。
 * 清洗的目标只有一个——交给 CLIP 的串里**不能有汉字**，也不能有整句英文。
 */
class ImageTranslateTest {

    @Test
    fun `干净的 tag 原样保留`() {
        val out = ImageTranslate.clean("sitting on the bed, knees drawn up, looking away, faint smile")
        assertEquals("sitting on the bed, knees drawn up, looking away, faint smile", out)
    }

    @Test
    fun `去掉代码块围栏`() {
        val raw = "```\nsitting on bed, looking away\n```"
        assertEquals("sitting on bed, looking away", ImageTranslate.clean(raw))
    }

    @Test
    fun `去掉编号与前缀`() {
        val raw = "Tags: 1. sitting on the bed\n2. knees drawn up\n3. faint smile"
        val out = ImageTranslate.clean(raw)
        assertEquals("sitting on the bed, knees drawn up, faint smile", out)
    }

    @Test
    fun `带中文的整段丢掉`() {
        val raw = "sitting on the bed, knees drawn up（抱着膝盖）, faint smile"
        assertEquals("sitting on the bed, faint smile", ImageTranslate.clean(raw))
    }

    @Test
    fun `整句英文丢掉`() {
        val raw = "sitting on bed, she is sitting on the edge of the bed and looking at him with a faint smile, looking away"
        assertEquals("sitting on bed, looking away", ImageTranslate.clean(raw))
    }

    @Test
    fun `最多保留十二个`() {
        val raw = (1..20).joinToString(", ") { "tag number $it" }
        assertEquals(12, ImageTranslate.clean(raw).split(", ").size)
    }

    @Test
    fun `空输入与纯中文`() {
        assertEquals("", ImageTranslate.clean(""))
        assertEquals("", ImageTranslate.clean("她坐在床边，抱着膝盖"))
    }

    @Test
    fun `中文检测`() {
        assertTrue(ImageTranslate.hasChinese("坐在床边"))
        assertTrue(ImageTranslate.hasChinese("sitting on bed，抱着膝盖"))
        assertFalse(ImageTranslate.hasChinese("sitting on bed, faint smile"))
        assertFalse(ImageTranslate.hasChinese("1girl, long black hair"))
    }

    @Test
    fun `解析 action 与 outfit 两段`() {
        val raw = """
            action: sitting on the edge of the bed, knees drawn up, looking up
            outfit: white cotton pajamas, bare feet
        """.trimIndent()
        val t = ImageTranslate.parse(raw)
        assertEquals("sitting on the edge of the bed, knees drawn up, looking up", t.action)
        assertEquals("white cotton pajamas, bare feet", t.outfit)
    }

    @Test
    fun `没有前缀时整段当动作`() {
        val t = ImageTranslate.parse("sitting on bed, looking away, faint smile")
        assertEquals("sitting on bed, looking away, faint smile", t.action)
        assertEquals("", t.outfit)
    }

    @Test
    fun `outfit 里的中文与多余 tag 会被丢掉`() {
        val t = ImageTranslate.parse(
            "action: sitting on bed\noutfit: 白色睡衣, white cotton pajamas, 光脚, bare feet, long sleeves, loose collar"
        )
        assertEquals("sitting on bed", t.action)
        assertEquals("white cotton pajamas, bare feet, long sleeves, loose collar", t.outfit)
    }

    @Test
    fun `穿着为空时不影响动作`() {
        val t = ImageTranslate.parse("action: standing by the window\noutfit:")
        assertEquals("standing by the window", t.action)
        assertEquals("", t.outfit)
    }
}
