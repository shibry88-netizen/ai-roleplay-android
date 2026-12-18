package com.airoleplay.app.domain

import com.airoleplay.app.data.StateMachine
import com.airoleplay.app.data.StateStage
import com.airoleplay.app.data.StatDef

/**
 * 运行时的一条状态机：挂在哪个角色身上、用状态块里哪个键、状态机本体。
 *
 * [varKey] 与 [StateMachine.stat].key 分开存：单聊直接用作者定义的键；
 * 一局里有多条状态机（例如渐进玩法多个角色各自一条）时统一补序号，
 * 否则它们共用同一个状态块的 vars，会互相覆盖。
 */
data class MachineSlot(
    val ownerId: String,
    val ownerName: String,
    val machine: StateMachine,
    val varKey: String
) {
    /** 可以直接交给 Prompt.apply 的数值定义（键换成运行时唯一的 varKey）。 */
    val statDef: StatDef get() = machine.stat.copy(key = varKey)
}

/** 状态机在某一刻的快照：数值落在哪个阶段。 */
data class MachineView(
    val slot: MachineSlot,
    val value: Int,
    val stageIndex: Int
) {
    val ownerId: String get() = slot.ownerId
    val ownerName: String get() = slot.ownerName
    val machine: StateMachine get() = slot.machine
    val varKey: String get() = slot.varKey

    val stage: StateStage
        get() = machine.stages[stageIndex.coerceIn(0, (machine.stages.size - 1).coerceAtLeast(0))]

    val next: StateStage? get() = machine.stages.getOrNull(stageIndex + 1)

    /** 可以直接交给 Prompt.apply 的数值定义（键换成运行时唯一的 varKey）。 */
    val statDef: StatDef get() = machine.stat.copy(key = varKey)
}

/**
 * 状态机的纯逻辑：槽位编号、阶段计算、防跳级与顶栏摘要。
 *
 * 状态永远由 [CharState.vars] 里的数值现算，不另存进度：
 * 回溯、分叉、旧存档恢复的快照都带着当时的 vars，阶段自然跟着回到那一刻。
 */
object StateMachineFlow {

    /**
     * 给一组角色生成槽位，按传入顺序编号。
     *
     * 传进来的应该是**完整名单**而不是当前在场的子集：渐进玩法按完整名单编号，
     * 后续阶段解锁新角色时才不会把前面角色的键挤变。
     */
    fun slots(entries: List<Triple<String, String, StateMachine>>): List<MachineSlot> {
        val valid = entries.mapNotNull { (id, name, machine) ->
            val c = machine.clean()
            if (c.problem() != null) null else Triple(id, name, c)
        }
        if (valid.isEmpty()) return emptyList()
        return valid.mapIndexed { i, (id, name, m) ->
            val base = StateMachine.normalizeKey(m.stat.key)
            val key = if (valid.size > 1) "${base}_${i + 1}" else base
            MachineSlot(id, name, m, key)
        }
    }

    fun views(slots: List<MachineSlot>, vars: Map<String, Int>): List<MachineView> =
        slots.map { slot ->
            val v = slot.machine.valueOf(vars, slot.varKey)
            MachineView(slot, v, slot.machine.stageIndex(v))
        }

    fun statDefs(slots: List<MachineSlot>): List<StatDef> = slots.map { it.statDef }

    /**
     * 单轮最多跨一个状态：模型给了一大步或旧数据差距过大时，把数值夹回相邻阶段内。
     *
     * 向前最多落到下一阶段的门槛；向后最多退回上一阶段的上沿。这样「状态机」
     * 不会从第一幕直接跳到第四幕，每一幕都有机会被演出来。
     */
    fun settledValue(slot: MachineSlot, before: Int, after: Int): Int {
        val m = slot.machine
        val stages = m.stages
        if (stages.isEmpty()) return after
        val from = m.stageIndex(before)
        val to = m.stageIndex(after)
        return when {
            to > from + 1 -> stages.getOrNull(from + 1)?.min ?: after
            to < from - 1 -> (stages[from].min - 1).coerceAtLeast(m.stat.min)
            else -> after
        }
    }

    /** 顶栏一句话：单条显示状态机名与当前阶段，多条只列前两位。 */
    fun summary(views: List<MachineView>, maxShow: Int = 2): String {
        if (views.isEmpty()) return ""
        if (views.size == 1 || views.first().ownerName.isBlank()) {
            val v = views.first()
            return "状态机「${v.machine.name}」：${v.stage.name} ${v.value}/${v.machine.stat.max}"
        }
        return views.take(maxShow).joinToString(" · ") { v ->
            "《${v.ownerName}》${v.stage.name} ${v.value}/${v.machine.stat.max}"
        }
    }
}
