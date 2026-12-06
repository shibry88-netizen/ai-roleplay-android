package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.PlayerProfile
import com.airoleplay.app.domain.Prompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 玩家画像注入 prompt 的行为。
 *
 * 画像是全局设定：换角色、换存档都不变，所以它必须出现在**每一轮**的 system prompt 里，
 * 而且位置要稳定 —— 紧跟【角色设定】，在状态值之前。
 */
class PlayerProfileTest {

    private fun build(
        player: PlayerProfile = PlayerProfile(),
        isGroup: Boolean = false,
        appearance: String = ""
    ): String = Prompt.build(
        name = "朱玉莹",
        desc = "妹妹",
        persona = "嘴硬心软",
        scenario = "家里",
        greeting = "",
        example = "",
        state = CharState(),
        worlds = emptyList(),
        memories = emptyList(),
        isGroup = isGroup,
        memberNames = if (isGroup) listOf("朱玉莹", "柳如烟") else emptyList(),
        appearance = appearance,
        player = player
    )

    @Test
    fun blankProfileAddsNothing() {
        val text = build()

        assertFalse(text.contains("【玩家设定】"))
        // 空画像不该多出一条表演要求，编号也不会被撑大
        assertFalse(text.contains("玩家就是【玩家设定】"))
    }

    @Test
    fun whitespaceOnlyProfileCountsAsBlank() {
        val text = build(PlayerProfile(name = "  ", appearance = "\n", persona = "\u3000", note = " "))

        assertFalse(text.contains("【玩家设定】"))
    }

    @Test
    fun everyFieldIsRendered() {
        val text = build(
            PlayerProfile(
                name = "阿澈",
                appearance = "黑发，细框眼镜",
                persona = "慢热，说话简短",
                note = "刚下夜班"
            )
        )

        assertTrue(text.contains("【玩家设定】"))
        assertTrue(text.contains("称呼：阿澈"))
        assertTrue(text.contains("外貌：黑发，细框眼镜"))
        assertTrue(text.contains("性格与身份：慢热，说话简短"))
        assertTrue(text.contains("补充：刚下夜班"))
    }

    @Test
    fun onlyFilledFieldsAppear() {
        val text = build(PlayerProfile(name = "阿澈"))

        assertTrue(text.contains("称呼：阿澈"))
        assertFalse(text.contains("外貌："))
        assertFalse(text.contains("性格与身份："))
        assertFalse(text.contains("补充："))
    }

    @Test
    fun profileSitsRightAfterCharacterSetup() {
        val text = build(PlayerProfile(name = "阿澈"))

        // 她是谁 → 我是谁 → 数值，顺序不能乱
        assertTrue(text.indexOf("【玩家设定】") > text.indexOf("【角色设定】"))
        assertTrue(text.indexOf("【玩家设定】") < text.indexOf("【当前状态值】"))
    }

    @Test
    fun profileAddsOnePerformanceRule() {
        val text = build(PlayerProfile(name = "阿澈"))

        assertTrue(text.contains("玩家就是【玩家设定】里那个人"))
        assertTrue(text.contains("没写明的不要替玩家编造"))
    }

    @Test
    fun ruleNumbersStaySequentialWithProfile() {
        // 三个可选规则同时在场：外貌、群聊、画像
        val text = build(PlayerProfile(name = "阿澈"), isGroup = true, appearance = "灰毛衣")

        val numbers = Regex("(?m)^(\\d+)\\. ").findAll(text).map { it.groupValues[1].toInt() }.toList()
        assertEquals("表演要求的编号应从 1 起连续", (1..numbers.size).toList(), numbers)
        assertTrue(text.contains("描写可以落在具体的身体细节上"))
        assertTrue(text.contains("多人场景：只让本次应当回应的人说话"))
        assertTrue(text.contains("玩家就是【玩家设定】里那个人"))
    }

    @Test
    fun overlongFieldsAreTruncated() {
        val text = build(
            PlayerProfile(
                name = "名".repeat(80),
                appearance = "貌".repeat(900),
                persona = "性".repeat(900),
                note = "补".repeat(900)
            )
        )

        // 画像每轮都发，不截断就是每轮白烧 token
        assertTrue(text.contains("称呼：" + "名".repeat(24)))
        assertTrue(text.contains("外貌：" + "貌".repeat(300)))
        assertTrue(text.contains("性格与身份：" + "性".repeat(300)))
        assertTrue(text.contains("补充：" + "补".repeat(300)))
    }

    @Test
    fun profileDoesNotTouchOutputFormat() {
        val text = build(PlayerProfile(name = "阿澈"))

        assertTrue(text.contains("【输出格式】"))
        assertTrue(text.contains("第一行必须是状态块"))
    }

    @Test
    fun defaultParameterKeepsOldCallSitesWorking() {
        // 不传 player 的旧调用方式必须原样编译、且输出里没有画像段
        val legacy = Prompt.build(
            name = "某人", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = false
        )

        assertFalse(legacy.contains("【玩家设定】"))
    }
}
