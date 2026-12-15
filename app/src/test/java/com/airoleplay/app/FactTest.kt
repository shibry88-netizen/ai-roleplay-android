package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Fact
import com.airoleplay.app.data.MemoryNode
import com.airoleplay.app.domain.ContextMeter
import com.airoleplay.app.domain.Prompt
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 事实卡：清洗、注入位置、隐私。
 *
 * 这个功能的风险在三处：① 脏数据（空键、重复键、超长、换行）进了提示词；
 * ② 段落位置放错，被过时的记忆摘要盖掉——那等于功能没做；
 * ③ 随模板上传，把「称呼：阿澈」泄露给所有取用者。
 */
class FactTest {

    private fun system(facts: List<Fact>, memories: List<MemoryNode> = emptyList()) = Prompt.build(
        name = "莉薇娅", desc = "引航员", persona = "", scenario = "", greeting = "",
        example = "", state = CharState(), worlds = emptyList(), memories = memories,
        isGroup = false, facts = facts
    )

    @Test
    fun promptRendersOneLinePerFact() {
        val s = system(
            listOf(
                Fact("称呼", "阿澈"),
                Fact("喜好", "雨天、黑咖啡"),
                Fact("禁忌", "不要提她母亲")
            )
        )
        assertTrue(s.contains("【事实】"))
        assertTrue(s.contains("称呼：阿澈"))
        assertTrue(s.contains("喜好：雨天、黑咖啡"))
        assertTrue(s.contains("禁忌：不要提她母亲"))
        // 必须写明「不得改写」——这是它区别于记忆的核心约束，漏了模型会当普通设定
        assertTrue(s.contains("不得改写"))
    }

    @Test
    fun promptOmitsSectionWhenNoFacts() {
        val s = system(emptyList())
        assertFalse(s.contains("【事实】"))
    }

    /**
     * 位置是算过的：提示词越靠后优先级越高，事实卡必须在记忆之后，
     * 否则一句过时的摘要就能把「称呼：阿澈」盖掉。
     */
    @Test
    fun factSectionComesAfterMemories() {
        val s = system(
            facts = listOf(Fact("称呼", "阿澈")),
            memories = listOf(MemoryNode(id = "m1", ownerId = "c1", chatId = "ch1", text = "她问起你的名字"))
        )
        val factAt = s.indexOf("【事实】")
        val memoryAt = s.indexOf("【对话记忆】")
        assertTrue("两段都要出现", factAt > 0 && memoryAt > 0)
        assertTrue("事实卡必须排在记忆之后", factAt > memoryAt)
        // 补充设定仍留在最后：用户的临时规则照旧压得过事实卡
        assertTrue(s.indexOf("【补充设定】") < 0 || s.indexOf("【补充设定】") > factAt)
    }

    @Test
    fun cleanAllDropsBlankEntries() {
        val out = Fact.cleanAll(
            listOf(
                Fact("", "有值没键"),
                Fact("有键没值", ""),
                Fact("   ", "   "),
                Fact("称呼", "阿澈")
            )
        )
        assertEquals(1, out.size)
        assertEquals("称呼", out[0].key)
        assertEquals("阿澈", out[0].value)
    }

    @Test
    fun cleanAllKeepsFirstOfDuplicateKeys() {
        val out = Fact.cleanAll(
            listOf(
                Fact("称呼", "阿澈"),
                Fact("称呼", "李先生")
            )
        )
        assertEquals(1, out.size)
        // 先出现的那条赢：编辑时改的是原位，不会多出一条
        assertEquals("阿澈", out[0].value)
    }

    @Test
    fun cleanAllFlattensLineBreaks() {
        val out = Fact.cleanAll(listOf(Fact("喜好", "雨天\n黑咖啡\n\n讨厌香菜")))
        // 换行必须压掉：混进换行会让模型以为下面半截是另一条事实
        assertEquals("雨天 黑咖啡 讨厌香菜", out[0].value)
        assertFalse(out[0].value.contains("\n"))
    }

    @Test
    fun cleanAllTruncatesOverlongText() {
        val out = Fact.cleanAll(
            listOf(Fact("键".repeat(50), "值".repeat(500)))
        )
        assertEquals(Fact.KEY_MAX, out[0].key.length)
        assertEquals(Fact.VALUE_MAX, out[0].value.length)
    }

    @Test
    fun cleanAllCapsAtMax() {
        val many = (1..20).map { Fact("键$it", "值$it") }
        val out = Fact.cleanAll(many)
        assertEquals(Fact.MAX, out.size)
        assertEquals("键1", out.first().key)
    }

    /**
     * 隐私硬约束：模板是给陌生人用的，「称呼：阿澈」和共同经历不能跟着传上去。
     * 这条测试是防止有人加字段时顺手漏掉抹除。
     */
    @Test
    fun forTemplateStripsFacts() {
        val c = Character(
            id = "c1", name = "莉薇娅", desc = "引航员", persona = "话少，手很稳",
            facts = listOf(Fact("称呼", "阿澈"), Fact("约定", "下周去看海"))
        )
        val t = c.forTemplate()
        assertTrue("模板里不该带事实卡", t.facts.isEmpty())
        // 角色本身的设定照旧保留——事实卡抹掉不等于人设也被抹掉
        assertEquals("莉薇娅", t.name)
        assertEquals("引航员", t.desc)
        assertEquals("话少，手很稳", t.persona)
    }

    /**
     * 向后兼容：老存档和老云端模板的 JSON 里没有 facts 字段，
     * 反序列化必须靠默认值补上，不能抛异常。
     */
    @Test
    fun oldJsonWithoutFactsStillLoads() {
        val json = Json { ignoreUnknownKeys = true }
        val old = """{"id":"c1","name":"莉薇娅","desc":"引航员"}"""
        val c = json.decodeFromString(Character.serializer(), old)
        assertTrue(c.facts.isEmpty())
        assertEquals("莉薇娅", c.name)
    }

    @Test
    fun budgetPanelShowsFactAsItsOwnBucket() {
        val s = "【核心记忆】\n主线\n【对话记忆】\n- 一条\n【事实】\n称呼：阿澈\n【表演要求】\n1."
        val buckets = ContextMeter.bucket(ContextMeter.split(s))
        // 不并进「人设与设定」：只有 8 条的东西，用户要能一眼看出它占了多少预算
        assertTrue(buckets.any { it.name == "事实" })
        assertEquals("核心记忆", buckets.first().name)
    }

    @Test
    fun cleanAllIsIdempotent() {
        val raw = listOf(Fact(" 称呼 ", "阿澈\n"), Fact("", "x"), Fact("称呼", "重复"))
        val once = Fact.cleanAll(raw)
        assertEquals(once, Fact.cleanAll(once))
    }

    @Test
    fun groupPromptRendersEachMembersFacts() {
        val s = Prompt.build(
            name = "群聊", desc = "", persona = "", scenario = "", greeting = "", example = "",
            state = CharState(), worlds = emptyList(), memories = emptyList(), isGroup = true,
            memberNames = listOf("莉薇娅", "阿澈", "凯尔"),
            memberFacts = mapOf(
                "莉薇娅" to listOf(com.airoleplay.app.data.Fact("称呼", "船长")),
                "凯尔" to listOf(com.airoleplay.app.data.Fact("禁忌", "不要提海"))
            )
        )
        assertTrue(s.contains("【事实】"))
        assertTrue(s.contains("《莉薇娅》"))
        assertTrue(s.contains("称呼：船长"))
        assertTrue(s.contains("《凯尔》"))
        assertTrue(s.contains("禁忌：不要提海"))
        assertFalse("没写事实的成员不该出现空块", s.contains("《阿澈》"))
    }
}
