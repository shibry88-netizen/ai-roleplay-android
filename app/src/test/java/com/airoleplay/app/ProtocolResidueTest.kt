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

    // ---- 3.15.4：线上 API 站（Gemini 防断续代理）的实际形态 ----

    /** 真机截图 1：标记夹在句子中间，而且右括号只有一个。 */
    private val singleBracket = """
        <<<AT_END>
        她后背紧紧贴在冰凉的门板上，屏住呼吸，耳根处的热度久久不散。
        她抬起纤细的手指轻轻碰了碰发白的下唇，低声恼怒地骂了一句「……偷窥狂……」
        屋子里静悄悄的，她转过身，把包扔在<<<AT_BEG>
        沙发上，坐下。
    """.trimIndent()

    @Test
    fun `单右括号的 AT 标记也要剥掉`() {
        val clean = Prompt.stripResidue(singleBracket)

        assertFalse("单括号的 <<<AT_END> 是最常见的那种", clean.contains("AT_END", true))
        assertFalse("夹在句子中间也要认出来", clean.contains("AT_BEG", true))
        assertFalse("不该留下尖括号", clean.contains("<<"))
        // 标记两边的正文必须接上，不能整段吞掉
        assertTrue(clean.contains("她后背紧紧贴在冰凉的门板上"))
        assertTrue(clean.contains("把包扔在"))
        assertTrue(clean.contains("沙发上，坐下"))
    }

    @Test
    fun `被切断的裸状态 JSON 不会漏进正文`() {
        // 真机截图 3 的样子：流在半路断了，没有 </state>，也没有大括号
        val raw = "耳根处的滚烫久久不散，连带着耳朵尖都红了。\n{\"m\":0,\"d\":0,\"de"
        val clean = Prompt.stripResidue(raw)

        assertFalse("半截 JSON 一个字符都不该留", clean.contains("\"m\""))
        assertFalse(clean.contains("\"de"))
        assertTrue("前面的正文要留住", clean.contains("耳朵尖都红了"))
    }

    @Test
    fun `没有 state 标签的完整 JSON 也剥掉`() {
        val clean = Prompt.stripResidue("她点了下头。\n{\"m\":1,\"d\":0,\"de\":0,\"shame\":0,\"reason\":\"她松了口气\"}\n然后把灯关了。")

        assertFalse(clean.contains("\"shame\""))
        assertFalse(clean.contains("\"reason\""))
        assertTrue(clean.contains("她点了下头"))
        assertTrue(clean.contains("然后把灯关了"))
    }

    @Test
    fun `流式半截标记先压住不显示`() {
        assertEquals("她笑了。", Prompt.hidePartialTail("她笑了。<<<AT_BE"))
        assertEquals("她笑了。", Prompt.hidePartialTail("她笑了。<<<AT_BEG"))
        assertEquals("她笑了。", Prompt.hidePartialTail("她笑了。<<"))
        assertEquals("她笑了。", Prompt.hidePartialTail("她笑了。<sta"))
        // 正文本身不能被压掉
        assertEquals("她笑了。", Prompt.hidePartialTail("她笑了。"))
        assertEquals("她说<div>", Prompt.hidePartialTail("她说<div>"))
    }

    @Test
    fun `方括号那支 RESPONSE 标记也认`() {
        val clean = Prompt.stripResidue("[RESPONSE_BEGIN]她点头。[RESPONSE_FINISHED]")

        assertFalse(clean.contains("RESPONSE", true))
        assertEquals("她点头。", clean)
    }

    @Test
    fun `英文里的 at end 不会被误删`() {
        val text = "At end of the day, 她把窗帘拉上了。"
        assertEquals(text, Prompt.stripResidue(text))
    }
}
