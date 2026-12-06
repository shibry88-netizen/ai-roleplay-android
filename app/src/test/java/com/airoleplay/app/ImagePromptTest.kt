package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage
import com.airoleplay.app.domain.ImagePrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 出图提示词的行为回归。
 *
 * 重点不是「话术好不好听」，而是三件会真的画错的事：
 * 1. 外貌必须原样出现在提示词里，且排在性格/场景之前；
 * 2. 数值要变成表情和距离，不能把 [m] 这种代号丢给模型；
 * 3. 必须明确禁止文字，否则 gpt-image 会在画面里写中文。
 */
class ImagePromptTest {

    private val livia = Character(
        id = "c_livia",
        name = "莉薇娅",
        tagline = "星港引航员 · 冷静克制",
        desc = "星港最年轻的引航员",
        appearance = "金色短发剪到下颌线，左眼下有一道浅疤，深蓝色长风衣",
        scenario = "星港观星台的夜班"
    )

    private fun build(
        state: CharState = CharState(m = 60, d = 40, de = 20, shame = 50),
        recent: List<ChatMessage> = emptyList(),
        appearance: Boolean = true,
        suffix: String = "",
        moment: String = ""
    ): String {
        val c = if (appearance) livia else livia.copy(appearance = "")
        return ImagePrompt.build(c, state, recent, "cinematic", suffix, moment)
    }

    @Test
    fun appearanceComesBeforeSetting() {
        val p = build()
        assertTrue(p.contains("金色短发剪到下颌线"))
        assertTrue(p.indexOf("Appearance") < p.indexOf("Setting"))
        assertTrue(p.contains("cinematic film still"))
    }

    @Test
    fun blankAppearanceFallsBackToDesc() {
        val p = build(appearance = false)
        assertTrue(p.contains("星港最年轻的引航员"))
        // 没填就退到描述，而不是编一个长相出来
        assertFalse(p.contains("Appearance (must match exactly)"))
    }

    @Test
    fun noAppearanceAndNoDescStillAsksForAPerson() {
        val c = livia.copy(appearance = "", desc = "", scenario = "")
        val p = ImagePrompt.build(c, CharState(), emptyList(), "cinematic")
        assertTrue(p.contains("a young adult"))
        assertTrue(p.contains("a dim room"))
    }

    @Test
    fun stateBecomesVisibleBodyLanguage() {
        val cold = build(CharState(m = 12, d = 10, de = 5, shame = 20))
        assertTrue(cold.contains("guarded"))
        assertTrue(cold.contains("arms loosely folded"))

        val warm = build(CharState(m = 88, d = 82, de = 70, shame = 70))
        assertTrue(warm.contains("soft, unguarded"))
        assertTrue(warm.contains("leaning toward the viewer"))
        assertTrue(warm.contains("flush"))
    }

    @Test
    fun numericCodesNeverLeakIntoPrompt() {
        val p = build()
        for (code in listOf("[m]", "[d]", "[de]", "[shame]")) {
            assertFalse("提示词里不应出现 $code", p.contains(code))
        }
    }

    @Test
    fun forbidsTextRendering() {
        val p = build()
        assertTrue(p.contains("no text"))
        assertTrue(p.contains("no watermark"))
    }

    @Test
    fun recentDialogueBecomesTheMomentToDepict() {
        val recent = listOf(
            ChatMessage(id = "1", role = "user", text = "外面雨更大了"),
            ChatMessage(id = "2", role = "ai", text = "「那就多留一会儿。」"),
            ChatMessage(id = "3", role = "ai", text = "", image = "/tmp/x.jpg")
        )
        val p = build(recent = recent)
        assertTrue(p.contains("外面雨更大了"))
        // 剧情要当画面内容，不能再降权成「仅作气氛、不要画出来」
        assertTrue(p.contains("This frame"))
        assertFalse(p.contains("for atmosphere only"))
        assertFalse(p.contains("never render as text"))
        // 画面消息不该被当成台词
        assertFalse(p.contains("/tmp/x.jpg"))
    }

    @Test
    fun controlRepliesAreNotScenery() {
        // 「继续」这种按钮词不是剧情，不能占掉画面描述的位置
        val recent = listOf(
            ChatMessage(id = "1", role = "ai", text = "她把湿外套挂到炉边，回头看你一眼。"),
            ChatMessage(id = "2", role = "ai", text = "继续")
        )
        val p = build(recent = recent)
        assertTrue(p.contains("湿外套"))
        assertFalse(p.contains("继续 /"))
        assertFalse(p.contains("This frame — the moment to depict: 继续"))
    }

    @Test
    fun singleShotIsNotHardCappedToOnePerson() {
        val p = build()
        // 默认单人，但不能再写 One person only——那句会让双人剧情永远画不出来
        assertTrue(p.contains("single subject"))
        assertFalse(p.contains("One person only"))
    }

    @Test
    fun storyMomentDrivesTheFrame() {
        // 消息只有一句对白，真正的地点与动作写在状态卡的 reason 里
        val recent = listOf(
            ChatMessage(id = "1", role = "ai", text = "「……刚才，谢谢你。」")
        )
        val p = build(recent = recent, moment = "两人在超市牵手结账，表现得很亲密")

        assertTrue(p.contains("超市"))
        assertTrue(p.contains("two figures in frame"))
        assertFalse(p.contains("single subject"))
    }

    @Test
    fun twoShotTurnsHerTowardHim() {
        // 双人画面里她还朝着镜头看很怪
        val p = build(CharState(m = 90, d = 80, de = 70, shame = 20), moment = "他牵住她的手")
        assertTrue(p.contains("her partner"))
        assertFalse(p.contains("the viewer"))
    }

    @Test
    fun momentAloneIsEnoughToDrawTwoPeople() {
        val p = build(moment = "他在雨里抱住她")
        assertTrue(p.contains("two figures in frame"))
    }

    @Test
    fun twoPersonActionSwitchesToTwoShot() {
        val recent = listOf(
            ChatMessage(id = "1", role = "user", text = "我伸手牵住她，十指扣在一起。")
        )
        val p = build(recent = recent)
        assertTrue(p.contains("two figures in frame"))
        assertFalse(p.contains("single subject"))
    }

    @Test
    fun daylightSceneIsNotLitLikeNight() {
        // Setting 写的是白天，灯就不能再写死 night interior
        val day = build(CharState(scene = "午后的咖啡馆，窗边"))
        assertTrue(day.contains("soft directional daylight"))
        assertFalse(day.contains("night interior"))

        val night = build(CharState(scene = "深夜的旧书店，只亮着一盏台灯"))
        assertTrue(night.contains("warm tungsten"))
    }

    @Test
    fun stateSceneOverridesCharacterScenario() {
        val p = build(CharState(scene = "雾港的旧码头，雨"))
        assertTrue(p.contains("Setting: 雾港的旧码头，雨"))
        assertFalse(p.contains("星港观星台的夜班"))
    }

    @Test
    fun suffixGoesInAsExtraDirection() {
        val p = build(suffix = "同一张脸，同一套衣服")
        assertTrue(p.contains("Extra direction: 同一张脸，同一套衣服"))
    }

    @Test
    fun unknownStyleFallsBackToCinematic() {
        val p = ImagePrompt.build(livia, CharState(), emptyList(), "no-such-style")
        assertTrue(p.contains("cinematic film still"))
    }

    @Test
    fun styleCatalogIsSelectable() {
        assertEquals(5, ImagePrompt.styles.size)
        val ink = ImagePrompt.styleOf("ink")
        assertEquals("水墨", ink.label)
        assertTrue(ink.tags.contains("ink painting"))
    }
}
