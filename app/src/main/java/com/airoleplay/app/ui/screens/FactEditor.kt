package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.Fact
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.components.Label
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 角色卡上的「事实卡」编辑区。
 *
 * 记忆是散文，会被「最近 6 条」淘汰、会被摘要压掉细节、也允许模型重述；这里是一行一个键值，
 * 每轮必带、不得改写。存在的理由很具体——「叫我阿澈」说一次之后她不该再叫错。
 *
 * 上限 8 条是注意力限制：塞十几条，模型每轮都会漏掉几条。
 */
@Composable
fun FactSection(facts: List<Fact>, onChange: (List<Fact>) -> Unit) {
    var editing by remember { mutableStateOf<Fact?>(null) }
    var adding by remember { mutableStateOf(false) }

    // 展示用清洗后的列表：即使传进来的是旧存档里的脏数据（空键、重复键、超上限），
    // 界面上看到的也已经是能用的那几条，和真正进提示词的一致。
    val shown = remember(facts) { Fact.cleanAll(facts) }
    val full = shown.size >= Fact.MAX

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("事实卡")
            Spacer(Modifier.width(8.dp))
            Text(
                "最多 ${Fact.MAX} 条 · 每轮必带",
                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "称呼、喜好、禁忌这类已经确立的事。写在这里的内容每轮都发给她，不会被记忆挤掉，也不会被改写。",
            style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 16.sp)
        )
        Spacer(Modifier.height(10.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                if (shown.isEmpty()) {
                    Text(
                        "还没有事实。加一条之后，她每轮都能看到，不会再叫错你的名字。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint, lineHeight = 16.sp),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
                shown.forEachIndexed { i, f ->
                    if (i > 0) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { editing = f }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                f.key,
                                style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = Ink.Text),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // 值最多 60 字，这一行放不下就截断——完整内容在弹窗里看。
                            Text(
                                f.value,
                                style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("编辑", style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold))
                    }
                }
                if (shown.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.LineSoft))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (full) editing = null else adding = true }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (full) "已到 ${Fact.MAX} 条上限" else "＋ 添加事实",
                        style = TextStyle(
                            fontFamily = Body, fontSize = 12.sp,
                            color = if (full) Ink.TextFaint else Ink.Gold
                        )
                    )
                }
            }
        }
    }

    if (adding || editing != null) {
        val target = editing
        FactDialog(
            initial = target,
            // 编辑已有项时，它自己的键不算「被占用」，否则一进弹窗就报重复。
            usedKeys = shown.map { it.key }.toSet() - (target?.key ?: ""),
            onDismiss = { adding = false; editing = null },
            onSave = { f ->
                // 按原键定位替换：允许改键名，改了名也不会多出一条来。
                val next = if (target == null) shown + f
                else shown.map { if (it.key == target.key) f else it }
                onChange(Fact.cleanAll(next))
                adding = false
                editing = null
            },
            onDelete = { f ->
                onChange(Fact.cleanAll(shown.filterNot { it.key == f.key }))
                editing = null
            }
        )
    }
}

/**
 * 单条事实的编辑弹窗。
 *
 * 键和值都在输入时就截到上限，不等保存才报错——用户不必先打满 60 字才知道写不下。
 */
@Composable
private fun FactDialog(
    initial: Fact?,
    usedKeys: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Fact) -> Unit,
    onDelete: (Fact) -> Unit
) {
    var k by remember { mutableStateOf(initial?.key.orEmpty()) }
    var v by remember { mutableStateOf(initial?.value.orEmpty()) }
    var err by remember { mutableStateOf("") }

    JingDialog(onDismiss = onDismiss) { _ ->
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
                if (initial == null) "添加事实" else "编辑事实",
                style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text)
            )
            Spacer(Modifier.height(12.dp))

            JingField(
                "键", k, { k = it.take(Fact.KEY_MAX) },
                placeholder = "称呼 / 喜好 / 禁忌",
                singleLine = true,
                hint = "最长 ${Fact.KEY_MAX} 字"
            )
            Spacer(Modifier.height(12.dp))
            JingField(
                "值", v, { v = it.take(Fact.VALUE_MAX) },
                placeholder = "例：阿澈；或者「雨天、黑咖啡，讨厌香菜」",
                minHeight = 54,
                hint = "最长 ${Fact.VALUE_MAX} 字"
            )

            if (err.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(err, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose))
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "事实卡只存在这台手机上，不会随角色模板分享给别人。",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
            )

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initial != null) {
                    Box(
                        Modifier
                            .clickable { onDelete(initial) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            "删除",
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Rose)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clickable { onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text("取消", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim))
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink.Gold)
                        .clickable {
                            val f = Fact(k, v).clean()
                            when {
                                f.key.isEmpty() -> err = "键不能为空"
                                f.value.isEmpty() -> err = "值不能为空"
                                f.key in usedKeys -> err = "键「${f.key}」已经有一条了"
                                else -> onSave(f)
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        "保存",
                        style = TextStyle(
                            fontFamily = Body, fontSize = 12.5.sp,
                            color = Ink.OnGold, fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }
    }
}
