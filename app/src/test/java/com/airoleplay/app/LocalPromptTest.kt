package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.domain.ImagePrompt
import com.airoleplay.app.domain.TagDict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地出图提示词。
 *
 * 硬约束只有一条：**整串必须 ≤ 60 token 且不含汉字**。NPU 路径 77 之后直接截断，
 * 而这段串是拼出来的、不是模型写的，一旦超长就是静默丢内容，没有任何报错。
 */
class LocalPromptTest {

    private val han = Regex("[\\u4e00-\\u9fff]")

    private fun girl(tags: String = "黑长直，红瞳，纤细") = Character(
        id = "c_test", name = "测试", appearanceTags = tags
    )

    @Test
    fun `卧室夜谈`() {
        val p = ImagePrompt.buildLocal(
            girl(),
            CharState(m = 70, d = 60, de = 40, shame = 62, scene = "卧室，夜里，只开了床头灯", outfit = "white pajamas"),
            frame = "sitting on bed knees drawn up"
        )
        assertEquals(
            "best quality, anime, 1girl, long black hair, red eyes, slim, " +
                "bedroom night warm lamp light, white pajamas, blush, sitting on bed knees drawn up, medium shot",
            p
        )
        assertFalse(han.containsMatchIn(p))
        assertTrue("超预算：${TagDict.estimateTokens(p)} -> $p", TagDict.estimateTokens(p) <= 50)
    }

    @Test
    fun `雨夜街头`() {
        val p = ImagePrompt.buildLocal(
            girl("银灰短发，灰绿瞳，高挑"),
            CharState(m = 20, d = 25, de = 20, shame = 30, scene = "雨夜街头，霓虹倒影", outfit = "wet trench coat"),
            frame = "standing arms crossed"
        )
        assertTrue(p, p.contains("street"))
        assertTrue(p, p.contains("night"))
        assertTrue(p, p.contains("rainy"))
        assertTrue(p, p.contains("sad"))
        assertTrue(p, p.contains("arms crossed"))
        assertFalse(han.containsMatchIn(p))
    }

    @Test
    fun `没给穿着时按场景兜底`() {
        val p = ImagePrompt.buildLocal(girl(), CharState(scene = "浴室，热气弥漫"))
        assertTrue(p, p.contains("towel"))
        // 害羞度 40 只到 faint blush 的下限，这里默认 40 应当不触发 blush 以上
        assertFalse(p.contains("heavy blush"))
    }

    @Test
    fun `模型没给 frame 也能出图`() {
        val p = ImagePrompt.buildLocal(girl(), CharState(scene = "厨房，清晨"), frame = "")
        assertTrue(p, p.contains("kitchen"))
        assertTrue(p, p.contains("morning"))
        assertTrue(p, p.endsWith("medium shot"))
    }

    @Test
    fun `场景词典抽三类`() {
        assertEquals("bathroom", TagDict.sceneTags("浴室，热气弥漫"))
        assertEquals("bedroom night warm lamp light", TagDict.sceneTags("卧室，夜里，只开了床头灯"))
        assertEquals("street night rainy", TagDict.sceneTags("雨夜街头"))
        assertEquals("", TagDict.sceneTags(""))
    }

    @Test
    fun `数值映射单调`() {
        val low = ImagePrompt.emotionTags(CharState(shame = 10))
        val mid = ImagePrompt.emotionTags(CharState(shame = 55))
        val high = ImagePrompt.emotionTags(CharState(shame = 90))
        assertFalse(low.contains("blush"))
        assertTrue(mid.contains("blush"))
        assertTrue(high.contains("heavy blush"))
        assertTrue(high.contains("averted eyes"))
    }

    @Test
    fun `中文 frame 不能进提示词`() {
        val p = ImagePrompt.buildLocal(
            girl(),
            CharState(scene = "卧室，夜里"),
            frame = "坐在床边，抱着膝盖，抬头看他"
        )
        assertFalse("汉字漏进 CLIP：$p", han.containsMatchIn(p))
        assertTrue(p, p.endsWith("medium shot"))
    }

    @Test
    fun `中文穿着回退成场景兜底`() {
        val p = ImagePrompt.buildLocal(
            girl(),
            CharState(scene = "卧室，夜里", outfit = "白色蕾丝睡衣"),
            frame = "sitting on bed"
        )
        assertFalse("汉字漏进 CLIP：$p", han.containsMatchIn(p))
        assertTrue("应按卧室兜底成 pajamas：$p", p.contains("pajamas"))
    }

    @Test
    fun `翻译结果替换 frame`() {
        val p = ImagePrompt.buildLocal(
            girl(),
            CharState(scene = "卧室，夜里"),
            frame = "坐在床边，抱着膝盖",
            translated = "sitting on the edge of the bed, knees drawn up, looking up at him"
        )
        assertTrue(p, p.contains("sitting on the edge of the bed"))
        assertFalse("中文 frame 不该同时存在：$p", han.containsMatchIn(p))
    }
}
