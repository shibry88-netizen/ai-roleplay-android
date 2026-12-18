package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.StateDelta
import com.airoleplay.app.data.StateMachine
import com.airoleplay.app.data.StateStage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.domain.MachineSlot
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.StateMachineFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 角色状态机：校验、阶段判定、防跳级、提示词只注入当前阶段、序列化兼容。
 *
 * 这个功能的核心承诺是「数值定义人物、模型只负责表现人物」：阶段永远由存档里的
 * 数值算出，提示词里只出现当前阶段的行为方式；未来阶段的行为提前泄露，模型就会
 * 在陌生人阶段直接演恋人。
 */
class StateMachineTest {

    private fun machine() = StateMachine(
        name = "好感阶段",
        stat = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 20, pace = 4),
        stages = listOf(
            StateStage(name = "戒备", min = 0, behavior = "只答必要的话，保持距离"),
            StateStage(name = "熟悉", min = 40, behavior = "愿意分享日常，语气自然", trigger = "一起经历过一件事"),
            StateStage(name = "信任", min = 70, behavior = "主动照顾你，允许靠近")
        )
    )

    private fun slot(m: StateMachine = machine(), owner: String = ""): MachineSlot =
        StateMachineFlow.slots(listOf(Triple("c1", owner, m))).first()

    private fun build(slots: List<MachineSlot>, vars: Map<String, Int>): String = Prompt.build(
        name = "林晚",
        desc = "住在楼上的邻居",
        persona = "慢热",
        scenario = "雨夜",
        greeting = "「进来躲雨吧。」",
        example = "",
        state = CharState(vars = vars),
        worlds = emptyList(),
        memories = emptyList(),
        isGroup = false,
        machines = slots
    )

    @Test
    fun validatesStagesAndThresholds() {
        assertTrue(machine().valid())
        assertEquals(0, machine().clean().stages.first().min)

        // 行为方式必填：只写名字的「状态」等于没有行为切换
        assertFalse(machine().copy(stages = machine().stages.mapIndexed { i, s -> if (i == 1) s.copy(behavior = " ") else s }).valid())
        // 门槛必须依次提高
        assertFalse(machine().copy(stages = machine().stages.mapIndexed { i, s -> if (i == 2) s.copy(min = 30) else s }).valid())
        // 至少两个状态
        assertFalse(machine().copy(stages = machine().stages.take(1)).valid())
        // 范围非法
        assertFalse(machine().copy(stat = machine().stat.copy(max = 0)).valid())
        // 起始值必须在范围内
        assertFalse(machine().copy(stat = machine().stat.copy(start = 120)).valid())
        // 第一个状态的门槛总是跟随数值下限
        assertEquals(10, machine().copy(stat = machine().stat.copy(min = 10)).clean().stages.first().min)
    }

    @Test
    fun stageFollowsValueAndClamps() {
        val m = machine().clean()
        assertEquals(0, m.stageIndex(0))
        assertEquals(0, m.stageIndex(39))
        assertEquals(1, m.stageIndex(40))
        assertEquals(1, m.stageIndex(69))
        assertEquals(2, m.stageIndex(70))
        assertEquals(2, m.stageIndex(100))
        assertEquals(2, m.stageIndex(999))
        assertEquals(20, m.valueOf(emptyMap()))
        assertEquals(100, m.valueOf(mapOf("bond" to 400)))
        assertEquals("熟悉", m.activeStage(50)?.name)
    }

    @Test
    fun multipleMachinesGetStableUniqueKeys() {
        val a = machine()
        val b = machine().copy(stages = listOf(
            StateStage(name = "冷淡", min = 0, behavior = "不主动"),
            StateStage(name = "缓和", min = 30, behavior = "会回应")
        ))
        val slots = StateMachineFlow.slots(
            listOf(
                Triple("a", "阿澄", a),
                Triple("b", "柏舟", b)
            )
        )
        assertEquals(listOf("bond_1", "bond_2"), slots.map { it.varKey })
        val views = StateMachineFlow.views(slots, mapOf("bond_1" to 45, "bond_2" to 10))
        assertEquals("熟悉", views[0].stage.name)
        assertEquals("冷淡", views[1].stage.name)
        assertEquals("阿澄", views[0].ownerName)

        // 只有一个状态机时不加序号，键就是作者定义的键
        assertEquals(listOf("bond"), StateMachineFlow.slots(listOf(Triple("a", "阿澄", a))).map { it.varKey })
    }

    @Test
    fun atMostOneStagePerRound() {
        val m = StateMachine(
            stat = StatDef(key = "bond", name = "好感", min = 0, max = 100, start = 20, pace = 7),
            stages = listOf(
                StateStage(name = "一", min = 0, behavior = "a"),
                StateStage(name = "二", min = 25, behavior = "b"),
                StateStage(name = "三", min = 30, behavior = "c")
            )
        )
        val s = slot(m)
        // 20 -> 80 想一次越过两个门槛：夹回下一阶段的门口 25
        assertEquals(25, StateMachineFlow.settledValue(s, before = 20, after = 80))
        // 80 -> 5 一次掉两段：夹回上一阶段的上沿 29（仍在「二」的阶段内）
        assertEquals(29, StateMachineFlow.settledValue(s, before = 80, after = 5))
        // 正常跨一段或不动，不改数值
        assertEquals(30, StateMachineFlow.settledValue(s, before = 25, after = 30))
        assertEquals(21, StateMachineFlow.settledValue(s, before = 20, after = 21))
    }

    @Test
    fun promptShowsOnlyCurrentBehaviorAndNextThreshold() {
        val m = machine()
        val s = slot(m)
        val first = build(listOf(s), mapOf("bond" to 45))
        assertTrue(first.contains("【状态机】"))
        assertTrue(first.contains("当前阶段：熟悉"))
        assertTrue(first.contains("愿意分享日常，语气自然"))
        assertTrue(first.contains("下一阶段：信任"))
        assertTrue(first.contains("达到 70"))
        assertFalse(first.contains("一起经历过一件事"))
        assertTrue(first.contains("[bond]"))
        assertTrue(first.contains("\"v\":{\"bond\":0}"))
        // 旧阶段、未来阶段的行为或进入条件都不出现
        assertFalse(first.contains("只答必要的话"))
        assertFalse(first.contains("主动照顾你"))

        val finalStage = build(listOf(s), mapOf("bond" to 80))
        assertTrue(finalStage.contains("当前阶段：信任"))
        assertTrue(finalStage.contains("主动照顾你"))
        assertTrue(finalStage.contains("已是最终阶段"))
        assertFalse(finalStage.contains("愿意分享日常"))
        assertFalse(finalStage.contains("只答必要的话"))
    }

    @Test
    fun promptIncludesTriggerOfNextStageAndOwnerForMultiple() {
        val m = machine().copy(
            stages = listOf(
                StateStage(name = "戒备", min = 0, behavior = "保持距离"),
                StateStage(name = "熟悉", min = 40, behavior = "愿意搭话", trigger = "一起经历过一件事")
            )
        )
        val a = machine().copy(
            stages = listOf(
                StateStage(name = "冷淡", min = 0, behavior = "不主动"),
                StateStage(name = "缓和", min = 30, behavior = "会回应")
            )
        )
        val slots = StateMachineFlow.slots(listOf(Triple("a", "阿澄", m), Triple("b", "柏舟", a)))
        val text = build(slots, mapOf("bond_1" to 10, "bond_2" to 35))
        assertTrue(text.contains("《阿澄》"))
        assertTrue(text.contains("《柏舟》"))
        assertTrue(text.contains("一起经历过一件事"))
        assertTrue(text.contains("保持距离"))
        assertTrue(text.contains("会回应"))
        assertFalse(text.contains("愿意搭话"))
        assertTrue(text.contains("\"bond_1\""))
        assertTrue(text.contains("\"bond_2\""))
    }

    @Test
    fun applyRespectsPaceAndRangeForMachineStat() {
        val m = machine()
        val s = slot(m)
        val stat = s.statDef
        val state = CharState(vars = mapOf(s.varKey to 20))
        val next = Prompt.apply(state, StateDelta(vars = mapOf(s.varKey to 30)), listOf(stat))
        assertEquals(24, next.vars[s.varKey])
        val capped = Prompt.apply(CharState(vars = mapOf(s.varKey to 99)), StateDelta(vars = mapOf(s.varKey to 5)), listOf(stat))
        assertEquals(100, capped.vars[s.varKey])
        val unknown = Prompt.apply(state, StateDelta(vars = mapOf("nope" to 5)), listOf(stat))
        assertEquals(mapOf(s.varKey to 20), unknown.vars)
    }

    @Test
    fun serializesAndOldPayloadWithoutFieldStillReads() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val c = Character(id = "c1", name = "林晚", stateMachine = machine())
        val raw = json.encodeToString(Character.serializer(), c)
        val back = json.decodeFromString(Character.serializer(), raw)
        assertEquals("好感阶段", back.stateMachine?.name)
        assertEquals(3, back.stateMachine?.stages?.size)
        assertEquals("戒备", back.stateMachine?.stages?.first()?.name)
        // 发布模板时状态机是设定的一部分，必须保留
        assertNotNull(c.forTemplate().stateMachine)
        // 老模板 payload 没有 stateMachine 字段，反序列化回 null
        val old = json.decodeFromString(Character.serializer(), """{"id":"c1","name":"老角色"}""")
        assertNull(old.stateMachine)
    }
}
