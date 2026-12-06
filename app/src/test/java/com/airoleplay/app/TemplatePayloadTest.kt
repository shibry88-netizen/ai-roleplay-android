package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模板上传只带人物详情，不带本机存档。
 *
 * 这条约束靠 `Character.forTemplate()` 保证，写测试是为了防止以后有人图省事
 * 改回 `copy(builtIn = false)` —— 那样又会把游玩进度和内心独白公开出去。
 */
class TemplatePayloadTest {

    private val played = Character(
        id = "c_1",
        name = "九条雪乃",
        emoji = "🌙",
        tagline = "京都学府的冰山校花",
        desc = "【基本身份】\n姓名：九条雪乃",
        appearance = "身高168cm",
        persona = "外冷内热的傲娇",
        scenario = "故事发生在日本京都。",
        greeting = "（傍晚，京都，住宅小区。）",
        example = "【场景一：日常拌嘴】",
        supplement = "【角色扮演规则】\n1. 始终保持人设。",
        accent = 2,
        avatar = "/data/user/0/com.airoleplay.app/files/avatars/a_1796538493799.jpg",
        // 玩了一会儿之后的状态：进度拉满，还留着上一轮的剧情与内心独白
        state = CharState(
            m = 100, d = 100, de = 100, shame = 100,
            scene = "超市调料区",
            thought = "明明在超市这种地方……这种下流的话，他怎么能说得这么自然……"
        ),
        worldRefs = listOf("w_7030412659e0"),
        quickReplies = listOf("继续"),
        builtIn = false,
        createdAt = 1796538330103L
    )

    @Test
    fun playProgressIsStripped() {
        val t = played.forTemplate()
        assertEquals("进度必须回到初始值", CharState(), t.state)
        assertEquals("", t.state.scene)
        assertEquals("", t.state.thought)
    }

    @Test
    fun innerMonologueNeverLeaks() {
        val t = played.forTemplate()
        assertTrue("内心独白不该出现在模板里", !t.state.thought.contains("超市"))
        assertTrue("场景不该出现在模板里", !t.state.scene.contains("调料"))
    }

    @Test
    fun localOnlyFieldsAreDropped() {
        val t = played.forTemplate()
        assertNull("本机头像路径对方设备上不存在", t.avatar)
        assertTrue("本机世界书引用会悬空", t.worldRefs.isEmpty())
        assertTrue("模板不该标成内置角色", !t.builtIn)
    }

    @Test
    fun characterDetailsAreKept() {
        val t = played.forTemplate()
        assertEquals("九条雪乃", t.name)
        assertEquals("🌙", t.emoji)
        assertEquals("京都学府的冰山校花", t.tagline)
        assertEquals(played.desc, t.desc)
        assertEquals(played.appearance, t.appearance)
        assertEquals(played.persona, t.persona)
        assertEquals(played.scenario, t.scenario)
        assertEquals(played.greeting, t.greeting)
        assertEquals(played.example, t.example)
        assertEquals(played.supplement, t.supplement)
        assertEquals(2, t.accent)
        assertEquals(listOf("继续"), t.quickReplies)
    }

    @Test
    fun originalIsNotMutated() {
        // forTemplate 是 copy，不能把本机角色的进度也一起重置掉
        played.forTemplate()
        assertEquals(100, played.state.m)
        assertEquals("超市调料区", played.state.scene)
        assertTrue(played.worldRefs.isNotEmpty())
    }
}
