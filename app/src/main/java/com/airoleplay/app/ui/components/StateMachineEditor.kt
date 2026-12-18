package com.airoleplay.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.StateMachine
import com.airoleplay.app.data.StateStage
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/** 新加状态机时的默认骨架：一条「好感」数值 + 三个空行为阶段，作者填行为即可。 */
fun defaultStateMachine(): StateMachine = StateMachine(
    name = "好感阶段",
    stat = StatDef(
        key = StateMachine.DEFAULT_KEY,
        name = "好感",
        min = 0,
        max = 100,
        start = 20,
        pace = 4
    ),
    stages = listOf(
        StateStage(name = "戒备", min = 0),
        StateStage(name = "熟悉", min = 30),
        StateStage(name = "信任", min = 60)
    )
)

/**
 * 角色状态机编辑区（仅单人模板与玩法模板使用）。
 *
 * 参考成熟角色引擎的分段提示做法：一条数值 + 若干有序状态；每个状态只写
 * 「这个阶段她怎么表现」，模型只看得到当前阶段的行为方式，后续阶段的门槛会
 * 提示出来，但行为本身不会提前泄露。状态由数值区间自动判定，单轮最多跨一级。
 */
@Composable
fun StateMachineEditor(
    machine: StateMachine?,
    onChange: (StateMachine?) -> Unit,
    /** 多角色玩法里每个角色各有一条状态机，这里补一句上下文。 */
    note: String = ""
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("状态机")
            Spacer(Modifier.weight(1f))
            if (machine == null) {
                MachinePill("＋ 添加状态机") { onChange(defaultStateMachine()) }
            } else {
                MachinePill("移除") { onChange(null) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (note.isNotBlank()) note else
                "用一条数值驱动多个行为阶段：只把当前所在阶段的行为方式交给 AI，没到门槛的阶段不会提前演出；数值回落也会退回上一阶段。仅单人模板与玩法模板支持，双人与群聊不生效。",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
        )
        if (machine == null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "不添加就是原来的角色卡，每轮照常按人设演出。",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
            )
            return@Column
        }

        val c = machine.clean()
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Ink.Surface)
                .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            JingField(
                "状态机名称",
                machine.name,
                { onChange(machine.copy(name = it)) },
                singleLine = true,
                placeholder = "例如：好感阶段 / 信任进度",
                hint = "只用于说明和顶栏显示"
            )
            Spacer(Modifier.height(10.dp))
            JingField(
                "驱动数值名称",
                machine.stat.name,
                { onChange(machine.copy(stat = machine.stat.copy(name = it))) },
                singleLine = true,
                placeholder = "例如：好感 / 信任 / 警戒",
                hint = "模型只增减这个数，阶段由它决定"
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                MachineNumberField(
                    label = "下限",
                    value = machine.stat.min,
                    modifier = Modifier.weight(1f)
                ) { v -> onChange(machine.copy(stat = machine.stat.copy(min = v))) }
                Spacer(Modifier.width(8.dp))
                MachineNumberField(
                    label = "上限",
                    value = machine.stat.max,
                    modifier = Modifier.weight(1f)
                ) { v -> onChange(machine.copy(stat = machine.stat.copy(max = v))) }
                Spacer(Modifier.width(8.dp))
                MachineNumberField(
                    label = "起始",
                    value = machine.stat.start,
                    modifier = Modifier.weight(1f)
                ) { v -> onChange(machine.copy(stat = machine.stat.copy(start = v))) }
            }
            Spacer(Modifier.height(10.dp))
            Text("每轮变化幅度", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf(2 to "慢", 4 to "中", 7 to "快").forEach { (p, label) ->
                    val on = machine.stat.pace == p
                    MachineChoicePill("$label ±$p", on) {
                        onChange(machine.copy(stat = machine.stat.copy(pace = p)))
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "模型单轮最多把驱动数值改动这么多；系统还会保证一轮最多只跨一个状态。",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp)
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "状态阶段（${machine.stages.size}/${StateMachine.MAX_STAGES}）",
                style = TextStyle(
                    fontFamily = Display, fontSize = 13.sp,
                    fontWeight = FontWeight.Medium, color = Ink.Text
                )
            )
            Spacer(Modifier.weight(1f))
            if (machine.stages.size < StateMachine.MAX_STAGES) {
                MachinePill("＋ 添加状态") {
                    val last = machine.stages.lastOrNull()
                    val min = if (last == null) machine.stat.min else {
                        val next = last.min + 10
                        if (last.min < machine.stat.max) next.coerceAtMost(machine.stat.max) else machine.stat.max
                    }
                    onChange(
                        machine.copy(
                            stages = machine.stages + StateStage(
                                min = if (last == null) machine.stat.min else maxOf(last.min + 1, min)
                                    .coerceAtMost(maxOf(machine.stat.max, last.min + 1))
                            )
                        )
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "第一个状态从数值下限开始；后续每个状态写「数值达到多少」与「这个阶段怎么说话、怎么做」。",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
        )

        machine.stages.forEachIndexed { idx, st ->
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.Surface)
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "状态 ${idx + 1}",
                        style = TextStyle(
                            fontFamily = Display, fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium, color = Ink.Text
                        )
                    )
                    Spacer(Modifier.weight(1f))
                    if (machine.stages.size > StateMachine.MIN_STAGES) {
                        MachinePill("移除") {
                            onChange(machine.copy(stages = machine.stages.filterIndexed { i, _ -> i != idx }))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                JingField(
                    "状态名",
                    st.name,
                    { t -> onChange(machine.copy(stages = replaceStage(machine.stages, idx) { it.copy(name = t) })) },
                    singleLine = true,
                    placeholder = "例如：戒备 / 松动 / 信任 / 依赖"
                )
                Spacer(Modifier.height(10.dp))
                if (idx == 0) {
                    Text(
                        "进入门槛：固定为数值下限 ${machine.stat.min}（起始状态）",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                    )
                } else {
                    val prev = machine.stages.getOrNull(idx - 1)?.min ?: machine.stat.min
                    MachineNumberField(
                        label = "进入门槛",
                        value = st.min,
                        hint = "要大于上一状态「${machine.stages.getOrNull(idx - 1)?.name.orEmpty().ifBlank { "上一状态" }}」的 $prev"
                    ) { v ->
                        onChange(machine.copy(stages = replaceStage(machine.stages, idx) { it.copy(min = v) }))
                    }
                }
                Spacer(Modifier.height(10.dp))
                JingField(
                    "行为方式（必填）",
                    st.behavior,
                    { t -> onChange(machine.copy(stages = replaceStage(machine.stages, idx) { it.copy(behavior = t) })) },
                    minHeight = 64,
                    placeholder = "这个阶段她的态度、说话方式与边界。例：只答必要的话，保持距离，不主动碰触，也不追问你的私事。",
                    hint = "只有进入这个阶段才会注入给模型"
                )
                Spacer(Modifier.height(10.dp))
                JingField(
                    "进入条件 / 剧情提示",
                    st.trigger,
                    { t -> onChange(machine.copy(stages = replaceStage(machine.stages, idx) { it.copy(trigger = t) })) },
                    minHeight = 46,
                    placeholder = "可选。例：玩家持续表现出尊重，并且一起经历过一件事",
                    hint = "只在下一次进阶段提示里出现，可留空"
                )
            }
        }

        val problem = c.problem()
        if (problem != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                "待完善：$problem",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose, lineHeight = 15.sp)
            )
        } else {
            Spacer(Modifier.height(8.dp))
            Text(
                "已配置 ${c.stages.size} 个状态 · ${c.stat.name} ${c.stat.start} 起，${c.stages.joinToString(" → ") { it.name }}",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Gold, lineHeight = 15.sp)
            )
        }
    }
}

private fun replaceStage(
    list: List<StateStage>,
    index: Int,
    transform: (StateStage) -> StateStage
): List<StateStage> = list.mapIndexed { i, s -> if (i == index) transform(s) else s }

/** 数字输入：允许暂时清空，输入到合法整数才回写，避免每敲一位就重置光标。 */
@Composable
private fun MachineNumberField(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    hint: String? = null,
    onChange: (Int) -> Unit
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    JingField(
        label,
        text,
        { raw ->
            val trimmed = raw.trim()
            text = raw
            val n = trimmed.toIntOrNull()
            if (n != null) onChange(n)
        },
        modifier = modifier,
        singleLine = true,
        keyboardType = KeyboardType.Number,
        hint = hint
    )
}

@Composable
private fun MachineChoicePill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold else Ink.SurfaceHi)
            .border(1.dp, if (selected) Ink.Gold else Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 11.sp,
                color = if (selected) Ink.OnGold else Ink.TextDim,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun MachinePill(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, Ink.Line, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(text, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim))
    }
}
