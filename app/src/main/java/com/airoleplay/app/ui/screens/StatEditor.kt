package com.airoleplay.app.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 角色卡上的「自定义数值」编辑区。
 *
 * 内置的 m/d/de/shame 是四个人人都有的量，但「警戒」「体力」「声望」这种只有某张卡
 * 才成立的东西，写进补充设定只会变成一段模型记不住的散文。这里把它做成结构化定义：
 * 名字、范围、起始值、单轮幅度、四段描述，全部进提示词，模型按剧情增减。
 *
 * 上限 6 个不是技术限制，是注意力限制：一张卡塞十二个数值，模型每轮都会漏掉一半。
 */
@Composable
fun StatSection(stats: List<StatDef>, onChange: (List<StatDef>) -> Unit) {
    var editing by remember { mutableStateOf<StatDef?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("自定义数值")
            Spacer(Modifier.width(8.dp))
            Text(
                "最多 6 个 · AI 每轮判定增减",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "内置的心情、依赖度、开发度、羞耻度不用重复定义。这里放这张卡才有的量，例如警戒、体力、声望。",
            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 16.sp)
        )
        Spacer(Modifier.height(10.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                if (stats.isEmpty()) {
                    Text(
                        "还没有定义。加一个之后，她会按剧情自己加减，顶栏也能看到当前值。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 16.sp),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
                stats.forEachIndexed { i, def ->
                    if (i > 0) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { editing = def }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                def.name,
                                style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // 只留三个最关键的数：范围、起点、幅度。起点落在哪一段
                            // 交给弹窗里说——这一行在 320dp 上再加四个字就会被裁掉。
                            Text(
                                "${def.min}–${def.max} · 起始 ${def.start} · 单轮 ±${def.pace}",
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("编辑", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
                    }
                }
                if (stats.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (stats.size >= 6) editing = null else adding = true }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (stats.size >= 6) "已到 6 个上限" else "＋ 添加数值",
                        style = TextStyle(
                            fontFamily = Body, fontSize = 12.sp,
                            color = if (stats.size >= 6) Ink.TextFaint else Ink.Gold
                        )
                    )
                }
            }
        }
    }

    if (adding || editing != null) {
        StatDialog(
            initial = editing,
            usedKeys = stats.map { it.key }.toSet(),
            onDismiss = { adding = false; editing = null },
            onSave = { def ->
                val next = if (editing == null) stats + def
                else stats.map { if (it.key == def.key) def else it }
                onChange(next.take(6))
                adding = false
                editing = null
            },
            onDelete = { def ->
                onChange(stats.filterNot { it.key == def.key })
                editing = null
            }
        )
    }
}

/**
 * 单个数值的编辑弹窗。
 *
 * 标识（key）默认从名称生成不了——中文没法拼音化，硬编码一张表只会让新词全部落到
 * 同一个 key 上。所以默认给 `stat_1` 这种稳定编号，需要时再手填英文标识。
 * 模型只要照提示词里列出的 key 回写就行，语义靠名称那栏。
 */
@Composable
private fun StatDialog(
    initial: StatDef?,
    usedKeys: Set<String>,
    onDismiss: () -> Unit,
    onSave: (StatDef) -> Unit,
    onDelete: (StatDef) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var key by remember { mutableStateOf(initial?.key.orEmpty()) }
    var hint by remember { mutableStateOf(initial?.hint.orEmpty()) }
    var minText by remember { mutableStateOf((initial?.min ?: 0).toString()) }
    var maxText by remember { mutableStateOf((initial?.max ?: 100).toString()) }
    var startText by remember { mutableStateOf((initial?.start ?: 20).toString()) }
    var pace by remember { mutableStateOf(initial?.pace ?: 4) }
    var bands by remember {
        mutableStateOf(List(4) { i -> initial?.bands?.getOrNull(i).orEmpty() })
    }
    var err by remember { mutableStateOf("") }

    fun number(t: String, fallback: Int, lo: Int, hi: Int) =
        (t.toIntOrNull() ?: fallback).coerceIn(lo, hi)

    JingDialog(onDismiss = onDismiss) { close ->
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            Text(
                if (initial == null) "添加数值" else "编辑数值",
                style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text)
            )
            Spacer(Modifier.height(12.dp))

            JingField("名称", name, { name = it }, placeholder = "好感 / 警戒 / 体力", singleLine = true)
            Spacer(Modifier.height(12.dp))
            JingField(
                "说明", hint, { hint = it },
                placeholder = "这个值衡量什么，越高她会怎样。例：越高越愿意让你靠近。",
                minHeight = 54,
                hint = "会拼进提示词"
            )
            Spacer(Modifier.height(12.dp))
            Row {
                JingField(
                    "最小", minText, { minText = it },
                    modifier = Modifier.weight(1f), singleLine = true, keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.width(10.dp))
                JingField(
                    "最大", maxText, { maxText = it },
                    modifier = Modifier.weight(1f), singleLine = true, keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.width(10.dp))
                JingField(
                    "起始", startText, { startText = it },
                    modifier = Modifier.weight(1f), singleLine = true, keyboardType = KeyboardType.Number
                )
            }
            Spacer(Modifier.height(12.dp))

            Label("每轮变化幅度")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2 to "慢", 4 to "中", 7 to "快").forEach { (p, label) ->
                    val on = pace == p
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (on) Ink.Gold.copy(alpha = 0.16f) else Ink.Surface)
                            .border(1.dp, if (on) Ink.GoldDeep else Ink.Line, RoundedCornerShape(999.dp))
                            .clickable { pace = p }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "$label ±$p",
                            style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = if (on) Ink.Gold else Ink.TextDim)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "一次对话里她最多走这么远。设太大，两轮就会从陌生跳到死心塌地。",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp)
            )
            Spacer(Modifier.height(14.dp))

            Label("四段描述")
            Spacer(Modifier.height(4.dp))
            Text(
                "按范围等分。写清楚每个阶段她是什么样子，模型才知道 30 分该不该拦住你。可以留空。",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 14.sp)
            )
            Spacer(Modifier.height(8.dp))
            val minV = number(minText, 0, -9999, 9999)
            val maxV = number(maxText, 100, minV + 1, 9999)
            val step = (maxV - minV) / 4
            val marks = listOf(
                "$minV–${minV + step} · 最低",
                "${minV + step}–${minV + step * 2} · 偏低",
                "${minV + step * 2}–${minV + step * 3} · 偏高",
                "${minV + step * 3}–$maxV · 最高"
            )
            bands.forEachIndexed { i, b ->
                JingField(
                    marks[i], b, { t -> bands = bands.toMutableList().also { it[i] = t } },
                    placeholder = if (i == 3) "例：她主动挽住你的手，不再试探" else "例：她只答必要的话",
                    singleLine = true
                )
                if (i < 3) Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(14.dp))

            JingField(
                "标识", key, { key = it },
                placeholder = "留空自动生成 stat_N",
                singleLine = true,
                hint = "英文，模型回写用"
            )
            Spacer(Modifier.height(6.dp))

            if (err.isNotBlank()) {
                Text(err, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
                Spacer(Modifier.height(6.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (initial != null) {
                    Text(
                        "删除",
                        style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Rose),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onDelete(initial) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "取消",
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { close() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Ink.Gold)
                        .clickable {
                            val n = name.trim()
                            if (n.isEmpty()) {
                                err = "先给它一个名字"
                                return@clickable
                            }
                            if (maxV <= minV) {
                                err = "最大值要大于最小值"
                                return@clickable
                            }
                            val start = number(startText, minV, minV, maxV)
                            // 标识只留小写字母、数字、下划线：JSON 的键要能原样写回去
                            var k = key.trim().lowercase()
                                .filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
                            if (k.isBlank()) {
                                var i = 1
                                // 编辑已有项时，它自己的 key 算「没被占用」，可以原地不动
                                while (usedKeys.contains("stat_$i") && "stat_$i" != initial?.key) i++
                                k = "stat_$i"
                            }
                            if (k != initial?.key && usedKeys.contains(k)) {
                                err = "标识「$k」已经被用了"
                                return@clickable
                            }
                            onSave(
                                StatDef(
                                    key = k,
                                    name = n,
                                    min = minV,
                                    max = maxV,
                                    start = start,
                                    pace = pace,
                                    bands = bands.map { it.trim() },
                                    hint = hint.trim()
                                )
                            )
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        "保存",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.OnGold, fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}
