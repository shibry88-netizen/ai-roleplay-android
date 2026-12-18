package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.TemplateKinds
import com.airoleplay.app.net.TemplateItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模板四种分类口径：单 / 双 / 玩法 / 群聊。
 *
 * 重点防的是老数据里双人模板 kind 还是 single 时又混回单人列表，
 * 以及玩法任务写进提示词后单聊和其它模式不被误伤。
 */
class TemplateKindsTest {

    private val charJson = """{"id":"c1","name":"甲","desc":"设定"}"""
    private val duoJson = """{"duo":[$charJson,${charJson.replace("c1", "c2").replace("甲", "乙")}],"relation":"旧识"}"""
    private val groupJson = """{"members":[$charJson,${charJson.replace("c1", "c2")},${charJson.replace("c1", "c3")}],"desc":"一栋楼的人"}"""
    private val gameplayJson = """{"character":$charJson,"gameplay":{"title":"找到钥匙","goal":"在三天内找到钥匙","rules":"不能问保安"}}"""

    private fun item(kind: String, payload: String = "") = TemplateItem(
        id = 1, title = "t", payload = payload, kind = kind
    )

    @Test
    fun declaredKindsAreKept() {
        assertEquals(TemplateKinds.SINGLE, TemplateKinds.kindOf(item("single")))
        assertEquals(TemplateKinds.DUO, TemplateKinds.kindOf(item("duo")))
        assertEquals(TemplateKinds.GAMEPLAY, TemplateKinds.kindOf(item("gameplay")))
        assertEquals(TemplateKinds.GROUP, TemplateKinds.kindOf(item("group")))
        assertEquals("单人", TemplateKinds.label("single"))
        assertEquals("双人", TemplateKinds.label("duo"))
        assertEquals("玩法", TemplateKinds.label("gameplay"))
        assertEquals("群聊", TemplateKinds.label("group"))
    }

    @Test
    fun legacyDuoPayloadSavedAsSingleIsStillDuo() {
        // 列表接口可能没带 payload，这里用详情/旧响应的 payload 兜底
        assertEquals(TemplateKinds.DUO, TemplateKinds.kindOf(item("single", duoJson)))
        assertEquals(TemplateKinds.DUO, TemplateKinds.inferFromPayload(duoJson))
        assertFalse(TemplateKinds.label(TemplateKinds.kindOf(item("single", duoJson))) == "单人")
    }

    @Test
    fun groupAndGameplayPayloadsInferCorrectly() {
        assertEquals(TemplateKinds.GROUP, TemplateKinds.inferFromPayload(groupJson))
        assertEquals(TemplateKinds.GAMEPLAY, TemplateKinds.inferFromPayload(gameplayJson))
        assertEquals(TemplateKinds.SINGLE, TemplateKinds.inferFromPayload(charJson) ?: TemplateKinds.SINGLE)
        assertEquals(TemplateKinds.SINGLE, TemplateKinds.kindOf(item("", charJson)))
    }

    @Test
    fun gameplayTaskIsInjectedIntoPrompt() {
        val g = Gameplay(title = "找到钥匙", goal = "在三天内找到钥匙", rules = "不能问保安", intro = "她从抽屉里摸出一把旧钥匙")
        val s = Prompt.build(
            name = "甲", desc = "设定", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = false,
            gameplay = g
        )
        assertTrue(s.contains("【任务玩法】"))
        assertTrue(s.contains("任务：找到钥匙"))
        assertTrue(s.contains("目标：在三天内找到钥匙"))
        assertTrue(s.contains("规则：不能问保安"))
        assertTrue(s.contains("开局提示：她从抽屉里摸出一把旧钥匙"))
        // 放在表演要求之前，才能每轮被模型看到
        assertTrue(s.indexOf("【任务玩法】") < s.indexOf("【表演要求】"))
    }

    @Test
    fun gameplayWithoutGoalIsIgnored() {
        val s = Prompt.build(
            name = "甲", desc = "设定", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = false,
            gameplay = Gameplay(title = "只有标题")
        )
        assertFalse(s.contains("【任务玩法】"))
    }
}
