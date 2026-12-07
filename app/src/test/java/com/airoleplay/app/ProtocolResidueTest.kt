package com.airoleplay.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 协议残片清理。
 *
 * 真机上出现过这样一条回复：模型先写完整一段，用 `<<<AT_END>>>` 收尾，又开了一个
 * `<<<AT_BEG>>>` 把状态块塞在中间再写一段。`<<<AT_BEG>>>` 这套标记不属于境的协议，
 * 解析器当时只认 `<state>`，于是尖括号和状态块一起显示在了气泡里。
 *
 * 这组用例就是照那条真机文本写的，防止再漏。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ProtocolResidueTest {

    private val realWorld = """
        客厅里只剩下阳光洒在地板上的静谧，她翻过一页书，动作比平时慢了半拍。

        「……」

        她没有再抬头看你，但紧绷的侧脸线条已经出卖了她此时并不是真的在专心看书。
        <<<AT_END>>><<<AT_BEG>>>
        <state>{"m":0,"d":0,"de":0,"shame":0,"scene":"apartment living room, afternoon light, sitting on the sofa","thought":"……","outfit":null,"frame":"sitting on sofa turning page","reason":"继续维持当前场景的安静状态","plan":null}</state>
        她将最后一页翻过，合上书本发出一声轻响。

        她坐在沙发边缘，把细框眼镜摘下来放在一旁，纤细的手指轻轻揉了揉发酸的眉心。

        「……」

        她转过头朝你飞快地扫了一眼，随即将视线移开，低声丢下一句：「我去房间了。」
        <<<AT_END>>>
    """.trimIndent()

    @Test
    fun `真机那条回复清洗后只剩正文`() {
        val clean = Prompt.stripResidue(realWorld)

        assertFalse("不该再有分段标记", clean.contains("AT_BEG") || clean.contains("AT_END"))
        assertFalse("不该再有状态块", clean.contains("<state>") || clean.contains("</state>"))
        assertFalse("不该漏出 JSON 字段", clean.contains("\"shame\":0"))
        // 状态块前后的两段正文都要保住，不能被整段吞掉
        assertTrue(clean.contains("客厅里只剩下阳光洒在地板上"))
        assertTrue(clean.contains("她将最后一页翻过，合上书本发出一声轻响"))
        assertTrue(clean.contains("我去房间了"))
    }

    @Test
    fun `splitState 仍能解析出增量且正文干净`() {
        val (visible, delta) = Prompt.splitState(realWorld)

        assertNotNull("状态块在正文中间也要能解析", delta)
        assertEquals("继续维持当前场景的安静状态", delta!!.reason)
        assertEquals("sitting on sofa turning page", delta.frame)
        assertFalse(visible.contains("<state>"))
        assertFalse(visible.contains("AT_"))
        assertTrue(visible.contains("她将最后一页翻过"))
    }

    @Test
    fun `多个状态块全部剥掉`() {
        val text = """
            第一段。
            <state>{"m":1,"d":0,"de":0,"shame":0,"reason":"第一次"}</state>
            第二段。
            <state>{"m":2,"d":0,"de":0,"shame":0,"reason":"第二次"}</state>
            第三段。
        """.trimIndent()

        val clean = Prompt.stripResidue(text)

        assertFalse(clean.contains("<state>"))
        assertTrue(clean.contains("第一段"))
        assertTrue(clean.contains("第二段"))
        assertTrue(clean.contains("第三段"))
    }

    @Test
    fun `未闭合状态块不会吞掉后面的正文`() {
        val text = """
            她说了一半。
            <state>{"m":1,"d":0,"de":0,"shame":0,"reason":"半截
            后面的话还得留着。
        """.trimIndent()

        val clean = Prompt.stripResidue(text)

        assertFalse(clean.contains("<state>"))
        assertTrue("闭合到 JSON 结束就停，后文必须保留", clean.contains("后面的话还得留着"))
    }

    @Test
    fun `正常正文一个字都不改`() {
        val text = "她把书合上，看了你一眼。\n\n「走吧。」"
        assertEquals(text, Prompt.stripResidue(text))
    }

    @Test
    fun `分段标记大小写和空格都认`() {
        val clean = Prompt.stripResidue("她笑了。 <<< AT_END >>>\n<<<at_beg>>> 然后转身。")
        assertFalse(clean.contains("AT_END", true))
        assertFalse(clean.contains("at_beg", true))
        assertTrue(clean.contains("然后转身"))
    }

    @Test
    fun `清洗是幂等的`() {
        val once = Prompt.stripResidue(realWorld)
        assertEquals(once, Prompt.stripResidue(once))
    }
}
