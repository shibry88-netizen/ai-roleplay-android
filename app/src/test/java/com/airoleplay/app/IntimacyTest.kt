package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.domain.Intimacy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 亲密程度：从现有状态值派生，不新增一条要模型维护的数字。
 *
 * 钉住三件事：
 *  - 默认状态（d=20, de=10）落在「疏离」档，关系推进后自然升级；
 *  - 角色卡自定义了亲密度/好感度数值时优先用它，并按 min..max 归一到 0..100；
 *  - 五档边界与分数夹紧，提示词里带阶段名与行为边界。
 */
class IntimacyTest {

    @Test
    fun defaultStateStartsAtDistance() {
        val s = CharState()
        assertEquals(16, Intimacy.score(s))
        assertEquals(0, Intimacy.tier(s).index)
        assertEquals("疏离", Intimacy.tier(s).name)
        assertEquals("Lv.0 疏离 16/100", Intimacy.label(16))
    }

    @Test
    fun scoreUsesDependencyAndDevelopment() {
        // d * 0.6 + de * 0.4
        assertEquals(60, Intimacy.score(CharState(d = 80, de = 30)))
        assertEquals(0, Intimacy.score(CharState(d = 0, de = 0)))
        assertEquals(100, Intimacy.score(CharState(d = 140, de = 140)))
    }

    @Test
    fun customAffectionStatTakesPriorityAndIsNormalized() {
        val stats = listOf(StatDef(key = "affection", name = "好感度", min = 0, max = 100, start = 20))
        assertEquals(75, Intimacy.score(CharState(d = 0, de = 0, vars = mapOf("affection" to 75)), stats))
        // 非 0..100 区间按 min..max 线性归一
        val ranged = listOf(StatDef(key = "love", name = "爱意", min = -50, max = 50, start = 0))
        assertEquals(100, Intimacy.score(CharState(vars = mapOf("love" to 50)), ranged))
        assertEquals(0, Intimacy.score(CharState(vars = mapOf("love" to -50)), ranged))
        assertEquals(50, Intimacy.score(CharState(vars = mapOf("love" to 0)), ranged))
        // 没写过该键时回落到定义里的起始值
        assertEquals(20, Intimacy.score(CharState(), stats))
        // 中文名包含「亲密」也算
        val named = listOf(StatDef(key = "x", name = "亲密指数", min = 0, max = 10, start = 0))
        assertEquals(60, Intimacy.score(CharState(vars = mapOf("x" to 6)), named))
    }

    @Test
    fun unrelatedCustomStatIsIgnored() {
        val stats = listOf(StatDef(key = "suspicion", name = "怀疑", min = 0, max = 100, start = 90))
        // 怀疑值再高也不该影响亲密度，仍按 d/de 算
        assertEquals(16, Intimacy.score(CharState(vars = mapOf("suspicion" to 90)), stats))
    }

    @Test
    fun tierBoundariesAreInclusive() {
        assertEquals(0, Intimacy.tierOf(0).index)
        assertEquals(0, Intimacy.tierOf(19).index)
        assertEquals(1, Intimacy.tierOf(20).index)
        assertEquals(1, Intimacy.tierOf(39).index)
        assertEquals(2, Intimacy.tierOf(40).index)
        assertEquals(2, Intimacy.tierOf(59).index)
        assertEquals(3, Intimacy.tierOf(60).index)
        assertEquals(3, Intimacy.tierOf(79).index)
        assertEquals(4, Intimacy.tierOf(80).index)
        assertEquals(4, Intimacy.tierOf(100).index)
        // 越界夹紧
        assertEquals(0, Intimacy.tierOf(-10).index)
        assertEquals(4, Intimacy.tierOf(200).index)
        assertEquals("Lv.4 挚爱 100/100", Intimacy.label(200))
    }

    @Test
    fun everyTierHasNonEmptyHintAndPromptLines() {
        Intimacy.TIERS.forEach { t ->
            assertTrue(t.name.isNotBlank())
            assertTrue(t.hint.isNotBlank())
            val lines = Intimacy.promptLines((t.min + t.max) / 2)
            assertTrue(lines.first().contains(t.name))
            assertTrue(lines.first().contains(t.hint))
            assertTrue(lines.last().contains("不会因为一句话突然跳级"))
        }
    }
}
