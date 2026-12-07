package com.airoleplay.app

import com.airoleplay.app.domain.TagDict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 出图标签翻译。
 *
 * 这套断言的意义在于：CLIP 词表对汉字命中率为零，任何漏网的中文都会变成
 * `<|endoftext|>` 占位符，白吃 77 token 的预算。所以「输出里不能有汉字」
 * 是硬约束，不是风格偏好。
 */
class TagDictTest {

    private val han = Regex("[\\u4e00-\\u9fff]")

    @Test
    fun `内置角色翻出的标签没有汉字`() {
        val looks = listOf(
            "二十六岁，金色短发剪到下颌线，左眼下方一道浅疤。灰绿色眼睛，眉骨略高。常年穿深蓝色引航员长风衣，袖口磨白，内搭黑色高领。身形偏瘦，站姿笔直，右手食指有一圈旧茧。",
            "三十岁上下，身形清瘦高挑。黑色半长头发随手别在耳后，眼窝略深，眼神温和。旧灰色粗针织毛衣，袖口起球，深色长裤。左手拇指和食指有翻书磨出的薄茧。",
            "二十四岁，栗色短发被汗黏在额角，琥珀色眼睛。脖子上挂着黄铜框护目镜，灰色工装背心，手臂有细小的烫伤疤。笑起来露虎牙。",
            "二十二岁，乌黑长发盘成戏髻，卸妆后皮肤很白。台下只穿月白色中衣，肩上披一件旧披风。颈侧有一颗小痣。"
        )
        for (l in looks) {
            val tags = TagDict.autoTags(l)
            assertFalse("翻译结果混进了汉字：$tags", han.containsMatchIn(tags))
            assertTrue("必须以 1girl 开头：$tags", tags.startsWith("1girl"))
            assertTrue("估长超标：${TagDict.estimateTokens(tags)} -> $tags", TagDict.estimateTokens(tags) <= 40)
        }
    }

    @Test
    fun `发色和发型合并成一个 tag`() {
        // 「long hair」+「black hair」应合成「long black hair」，而不是两个 hair 各占一个位置
        val tags = TagDict.autoTags("黑色长发，红色眼睛，身形纤细")
        assertTrue(tags, tags.contains("long black hair"))
        assertFalse("不该出现两个 hair 尾词", tags.contains("long hair black hair"))
        assertTrue(tags.contains("red eyes"))
        assertTrue(tags.contains("slim"))
    }

    @Test
    fun `造型类发型单独成 tag`() {
        val tags = TagDict.autoTags("乌黑长发盘成髻")
        assertTrue(tags, tags.contains("updo"))
        assertTrue(tags, tags.contains("long black hair"))
    }

    @Test
    fun `黑长直不会重复发色`() {
        val tags = TagDict.autoTags("黑长直，白衬衫")
        assertEquals("1girl, long black hair, white shirt", tags)
    }

    @Test
    fun `手填英文原样保序`() {
        val input = "long black hair, red eyes, white shirt"
        assertEquals("1girl, long black hair, red eyes, white shirt", TagDict.normalizeManual(input))
    }

    @Test
    fun `手填中文就地翻译`() {
        assertEquals(
            "1girl, long black hair, red eyes, white shirt",
            TagDict.normalizeManual("黑长直, 红瞳, 白衬衫")
        )
    }

    @Test
    fun `手填中英混写都能过`() {
        val tags = TagDict.normalizeManual("long black hair, 白衬衫, blush")
        assertEquals("1girl, long black hair, white shirt, blush", tags)
        assertFalse(han.containsMatchIn(tags))
    }

    @Test
    fun `已经写了 1girl 就不重复加`() {
        assertEquals("1girl, solo", TagDict.normalizeManual("1girl, solo"))
    }

    @Test
    fun `空输入不产生垃圾`() {
        assertEquals("1girl", TagDict.autoTags(""))
        assertEquals("", TagDict.normalizeManual(""))
    }

    @Test
    fun `场景兜底穿着按优先级命中`() {
        assertEquals("towel bare shoulders", TagDict.outfitFor("浴室，热气弥漫"))
        assertEquals("pajamas", TagDict.outfitFor("卧室，夜里，台灯"))
        assertEquals("apron over shirt", TagDict.outfitFor("厨房，清晨"))
        assertEquals("school uniform", TagDict.outfitFor("教室，午后"))
        assertEquals("", TagDict.outfitFor("一片虚无"))
    }
}
