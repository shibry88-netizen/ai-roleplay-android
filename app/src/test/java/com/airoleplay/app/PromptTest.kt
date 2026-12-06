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

    @Test
    fun appearanceSitsBetweenNameAndPersona() {
        val text = Prompt.build(
            name = "莉薇娅",
            desc = "星港引航员",
            persona = "表面冷淡",
            scenario = "观星台",
            greeting = "",
            example = "",
            state = com.airoleplay.app.data.CharState(),
            worlds = emptyList(),
            memories = emptyList(),
            isGroup = false,
            appearance = "金色短发，左眼下方一道浅疤"
        )

        assertTrue(text.contains("外貌：金色短发，左眼下方一道浅疤"))
        // prompt 顺序决定了模型先看到谁：外貌必须在性格之前
        assertTrue(text.indexOf("外貌：") in 1 until text.indexOf("性格："))
        assertTrue(text.contains("发梢"))
    }

    @Test
    fun blankAppearanceOmitsSection() {
        val text = Prompt.build(
            name = "某人", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = com.airoleplay.app.data.CharState(), worlds = emptyList(),
            memories = emptyList(), isGroup = false
        )

        assertFalse(text.contains("外貌："))
    }

    @Test
    fun groupPromptListsEveryMemberAppearance() {
        val text = Prompt.build(
            name = "夜航船",
            desc = "三个人困在船上",
            persona = "",
            scenario = "",
            greeting = "",
            example = "",
            state = com.airoleplay.app.data.CharState(),
            worlds = emptyList(),
            memories = emptyList(),
            isGroup = true,
            memberNames = listOf("沈夜", "阿岚"),
            looks = mapOf("沈夜" to "灰毛衣，手指有薄茧", "阿岚" to "护目镜挂脖子")
        )

        assertTrue(text.contains("【各人外貌】"))
        assertTrue(text.contains("- 沈夜：灰毛衣，手指有薄茧"))
        assertTrue(text.contains("- 阿岚：护目镜挂脖子"))
    }

    @Test
    fun parenthesesAreNarration() {
        val text = Prompt.build(
            name = "朱玉莹", desc = "妹妹", persona = "", scenario = "", greeting = "", example = "",
            state = com.airoleplay.app.data.CharState(), worlds = emptyList(),
            memories = emptyList(), isGroup = false
        )

        assertTrue(text.contains("圆括号（）里的内容一律是旁白"))
        // 这条规则挤在第 1 条之后，后面的编号必须整体顺延，不能出现两个「4.」
        assertTrue(text.contains("2. 圆括号"))
        assertTrue(text.contains("3. 回复 2-5 句"))
        assertTrue(text.contains("5. 玩家的言行"))
        assertEquals(1, Regex("(?m)^4\\. ").findAll(text).count())
    }

    @Test
    fun ruleNumbersStaySequentialWithOptionalRules() {
        val text = Prompt.build(
            name = "夜航船", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = com.airoleplay.app.data.CharState(), worlds = emptyList(),
            memories = emptyList(), isGroup = true, memberNames = listOf("沈夜"),
            appearance = "灰毛衣"
        )

        val numbers = Regex("(?m)^(\\d+)\\. ").findAll(text).map { it.groupValues[1].toInt() }.toList()
        assertEquals("表演要求的编号应从 1 起连续", (1..numbers.size).toList(), numbers)
        assertTrue(text.contains("描写可以落在具体的身体细节上"))
        assertTrue(text.contains("多人场景：只让本次应当回应的人说话"))
    }

    @Test
    fun supplementSitsRightBeforePerformanceRules() {
        val text = Prompt.build(
            name = "朱玉莹", desc = "妹妹", persona = "嘴硬心软", scenario = "家里",
            greeting = "", example = "", state = com.airoleplay.app.data.CharState(),
            worlds = emptyList(), memories = emptyList(), isGroup = false,
            supplement = "她其实怕水，别写她游泳。"
        )

        assertTrue(text.contains("【补充设定】"))
        assertTrue(text.contains("她其实怕水，别写她游泳。"))
        // 用户在补充设定里写的东西要能压过前面的旧设定，位置必须靠后
        assertTrue(text.indexOf("【补充设定】") > text.indexOf("【角色设定】"))
        assertTrue(text.indexOf("【补充设定】") < text.indexOf("【表演要求】"))
        assertTrue(text.contains("优先级高于上面的描述"))
    }

    @Test
    fun blankSupplementAddsNoSection() {
        val text = Prompt.build(
            name = "某人", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = com.airoleplay.app.data.CharState(), worlds = emptyList(),
            memories = emptyList(), isGroup = false
        )
        assertFalse(text.contains("【补充设定】"))
    }

    @Test
    fun groupPromptListsEveryMemberSupplement() {
        val text = Prompt.build(
            name = "夜航船", desc = "三个人困在船上", persona = "", scenario = "",
            greeting = "", example = "", state = com.airoleplay.app.data.CharState(),
            worlds = emptyList(), memories = emptyList(), isGroup = true,
            memberNames = listOf("沈夜", "阿岚"),
            supplements = mapOf("沈夜" to "左手有旧伤", "阿岚" to "一紧张就哼歌")
        )

        assertTrue(text.contains("【各人补充设定】"))
        assertTrue(text.contains("《沈夜》：左手有旧伤"))
        assertTrue(text.contains("《阿岚》：一紧张就哼歌"))
    }
}
