package com.airoleplay.app

import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.domain.Impersonate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 替玩家写：指令要带上人设，输出要洗成「能直接填进输入框」的一句话。
 *
 * 这里全是纯函数测试，不调模型。真正会坏的是清洗：引号、前缀、角色抢写，
 * 三种都会让输入框里出现一段明显不是用户会发的东西。
 */
class ImpersonateTest {

    @Test
    fun taskNamesPlayerAndForbidsCharacterLines() {
        val t = Impersonate.task("阿澈")
        assertTrue(t.contains("「阿澈」"))
        assertTrue(t.contains("不要写角色的台词"))
        assertTrue(t.contains("不要加引号"))
    }

    @Test
    fun taskWithoutNameStillReadable() {
        val t = Impersonate.task("")
        assertTrue(t.contains("玩家的口吻"))
        assertFalse(t.contains("「」"))
    }

    @Test
    fun instructionCarriesPersonaAndNote() {
        val s = Impersonate.instruction(
            PlayerProfile(name = "阿澈", persona = "嘴硬心软，说话短", note = "不喜欢道歉")
        )
        assertTrue(s.contains("阿澈"))
        assertTrue(s.contains("嘴硬心软"))
        assertTrue(s.contains("不喜欢道歉"))
    }

    @Test
    fun stripsWrappingQuotes() {
        assertEquals("今晚不回去了。", Impersonate.clean("“今晚不回去了。”", "莉娅", "阿澈"))
        assertEquals("我等你", Impersonate.clean("「我等你」", "莉娅", "阿澈"))
    }

    @Test
    fun stripsSpeakerPrefix() {
        assertEquals("走吧。", Impersonate.clean("我说：走吧。", "莉娅", "阿澈"))
        assertEquals("好。", Impersonate.clean("阿澈：好。", "莉娅", "阿澈"))
    }

    @Test
    fun cutsWhenCharacterStartsReplying() {
        val raw = "那我们一起回去吧。\n莉娅：你终于肯说了。"
        assertEquals("那我们一起回去吧。", Impersonate.clean(raw, "莉娅", "阿澈"))
    }

    @Test
    fun takesFirstParagraphOnly() {
        assertEquals("先吃饭吧。", Impersonate.clean("先吃饭吧。\n\n备选：要不点外卖？", "莉娅", "阿澈"))
    }

    @Test
    fun longTextCutAtSentenceBoundary() {
        val raw = "嗯。".repeat(200)
        val out = Impersonate.clean(raw, "莉娅", "阿澈")
        assertTrue(out.length <= Impersonate.MAX + 1)
        assertTrue(out.endsWith("。") || out.endsWith("…"))
    }

    @Test
    fun stripsStateBlockThatModelAppended() {
        val raw = "「我陪你。」\n<state>{\"m\":50,\"d\":20}</state>"
        assertEquals("我陪你。", Impersonate.clean(raw, "莉娅", "阿澈"))
    }

    @Test
    fun blankStaysBlank() {
        assertEquals("", Impersonate.clean("   ", "莉娅", "阿澈"))
        assertEquals("", Impersonate.clean("“”", "莉娅", "阿澈"))
    }
}
