package com.airoleplay.app

import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 状态块解析的行为回归。
 *
 * 背景：Android 的 java.util.regex 走 ICU，未转义的 `}` 会抛
 * "Syntax error in regexp pattern near index N"，而 OpenJDK 对此宽容。
 * 这里覆盖各种模型输出形态，确保剥离逻辑在改造后仍然正确，
 * 并且遇到畸形 JSON 时不会把整轮对话打断。
 */
class PromptTest {

    @Test
    fun parsesTaggedBlock() {
        val raw = """
            <state>{"m":4,"d":3,"de":1,"shame":2,"reason":"她放松了一点"}</state>
            *她把杯子往你那边推了推。*
            「坐吧。」
        """.trimIndent()

        val (text, delta) = Prompt.splitState(raw)

        assertEquals(4, delta!!.m)
        assertEquals(3, delta.d)
        assertEquals(1, delta.de)
        assertEquals(2, delta.shame)
        assertEquals("她放松了一点", delta.reason)
        assertTrue(text.startsWith("*她把杯子"))
        assertFalse(text.contains("state"))
    }

    @Test
    fun parsesBlockWithLineBreaksInsideJson() {
        val raw = "<state>{\n  \"m\": -2,\n  \"d\": -1,\n  \"de\": 0,\n  \"shame\": 1,\n  \"reason\": \"你迟到了\"\n}</state>\n她把表摘下来放在桌上。"

        val (text, delta) = Prompt.splitState(raw)

        assertEquals(-2, delta!!.m)
        assertEquals(-1, delta.d)
        assertTrue(text.startsWith("她把表摘下来"))
    }

    @Test
    fun parsesLooseJsonWithoutTag() {
        val raw = "{\"m\":1,\"d\":1,\"de\":0,\"shame\":0,\"reason\":\"闲聊\"}\n「嗯。」"

        val (text, delta) = Prompt.splitState(raw)

        assertEquals(1, delta!!.m)
        assertEquals("「嗯。」", text)
    }

    @Test
    fun stripsCodeFence() {
        val raw = "```json\n<state>{\"m\":0,\"d\":2,\"de\":0,\"shame\":0}</state>\n```\n她没说话，只是把灯调暗了。"

        val (text, delta) = Prompt.splitState(raw)

        assertEquals(2, delta!!.d)
        assertFalse(text.contains("```"))
        assertTrue(text.startsWith("她没说话"))
    }

    @Test
    fun bracesInDialogueSurvive() {
        val raw = "<state>{\"m\":1,\"d\":0,\"de\":0,\"shame\":0}</state>\n「{这个} 是暗号，别记错。」"

        val (text, delta) = Prompt.splitState(raw)

        assertEquals(1, delta!!.m)
        assertTrue(text.contains("{这个}"))
    }

    @Test
    fun malformedJsonDoesNotThrow() {
        val raw = "<state>{\"m\": 4, </state>\n她抬了下眼。"

        val (text, delta) = Prompt.splitState(raw)

        assertNull(delta)
        assertTrue(text.startsWith("她抬了下眼"))
    }

    @Test
    fun noStateBlockLeavesTextUntouched() {
        val raw = "「你回来了。」\n*她把门让开。*"

        val (text, delta) = Prompt.splitState(raw)

        assertNull(delta)
        assertEquals(raw, text)
    }

    @Test
    fun clampsOutOfRangeDelta() {
        val raw = "<state>{\"m\":99,\"d\":-40,\"de\":0,\"shame\":0}</state>\n台词"

        val (_, delta) = Prompt.splitState(raw)

        assertEquals(8, delta!!.m)
        assertEquals(-8, delta.d)
    }
}
