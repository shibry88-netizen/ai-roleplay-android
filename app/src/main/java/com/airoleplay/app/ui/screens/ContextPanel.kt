package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.domain.ContextReport
import com.airoleplay.app.domain.ContextSection
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 顶栏那个小数字：这一轮估算占了多少上下文。
 *
 * 它同时是入口——数字本身就是最该被看见的信息，藏在二级页面里等于没有。
 * 没发过请求时显示「预算」，不显示假的 0%。
 */
@Composable
fun ContextChip(report: ContextReport?, dense: Boolean = false, onClick: () -> Unit) {
    val pct = report?.percent
    val color = when {
        pct == null -> Ink.TextFaint
        pct >= 85 -> Ink.Rose
        pct >= 60 -> Ink.Gold
        else -> Ink.TextDim
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .border(1.dp, if (pct != null && pct >= 85) Ink.Rose.copy(alpha = 0.6f) else Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = if (dense) 7.dp else 9.dp, vertical = 6.dp)
    ) {
        Text(
            report?.percentText() ?: "预算",
            style = TextStyle(fontFamily = Body, fontSize = if (dense) 10.sp else 10.5.sp, color = color)
        )
    }
}

/** 各段配色。同一段每轮颜色稳定，用户能靠颜色记住「哪块最占地」。 */
private fun partColor(i: Int): Color {
    val base = listOf(Ink.Gold, Ink.Rose, Ink.Blue, Ink.Sage, Ink.GoldDeep, Ink.GoldBright)
    val c = base[i % base.size]
    return if (i >= base.size) c.copy(alpha = 0.62f) else c
}

/**
 * 「这一轮发了什么」。
 *
 * 只回答一个问题：刚才那次请求里，谁占了多少。所以每一项都是真实发出的字符数，
 * 不是设置项的静态说明——用户改完角色卡、删完记忆，下一轮数字会跟着变。
 */
@Composable
fun ContextDialog(report: ContextReport?, onClose: () -> Unit) {
    JingDialog(onDismiss = onClose) { close ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Ink.SurfaceHi)
                .border(1.dp, Ink.Line, RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("这一轮发了什么", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
                Spacer(Modifier.weight(1f))
                Text(
                    "关闭",
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { close() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(4.dp))

            if (report == null) {
                Text(
                    "这次打开后还没发过消息，没有可量的请求。发一条之后，这里会显示那次请求由哪些部分组成、各占多少字。",
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim, lineHeight = 19.sp)
                )
                Spacer(Modifier.height(14.dp))
                RuleNotes()
                return@JingDialog
            }

            Text(
                "${report.model.ifBlank { "未选模型" }} · 上下文上限 ${fmtTokens(report.contextTokens)}",
                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    report.percentText(),
                    style = TextStyle(
                        fontFamily = Display, fontSize = 30.sp,
                        color = when {
                            report.percent >= 85 -> Ink.Rose
                            report.percent >= 60 -> Ink.Gold
                            else -> Ink.Text
                        }
                    )
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "估算 ${fmtTokens(report.estTokens)} / ${fmtTokens(report.contextTokens)} token",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim),
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }
            Spacer(Modifier.height(10.dp))

            // 堆叠条：一眼看出谁最占地。没有这一条，下面那列数字要读三遍才有感觉。
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Ink.LineSoft)
            ) {
                val shown = report.parts.filter { it.chars > 0 }
                shown.forEach { p ->
                    Box(
                        Modifier
                            .weight(p.chars.toFloat())
                            .fillMaxHeight()
                            .background(partColor(report.parts.indexOf(p)))
                    )
                }
            }

            // 黄条：只给「该做决定了」的状态出现。平时不占位置，出现就一定看得见。
            if (report.nearLimit) {
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Ink.Gold.copy(alpha = 0.12f))
                        .border(1.dp, Ink.Gold.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        "接近上限 · 已用 ${report.percentText()}",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "再聊几轮就会开始挤掉最早的内容。清掉不再需要的记忆、收起作者注释，或换一个上下文更大的模型。",
                        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextDim, lineHeight = 15.sp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            Column(
                Modifier
                    .heightIn(max = 330.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                report.parts.filter { it.chars > 0 }.forEach { p ->
                    PartRow(p, report)
                }

                if (report.coreCapped) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "核心记忆已顶到本轮预算（${fmt(report.coreBudget)} 字），超出的部分没有发出去。" +
                            "可以在设置里调大「自动裁剪」，或者把核心记忆压短。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold, lineHeight = 18.sp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            RuleNotes()
        }
    }
}

@Composable
private fun PartRow(p: ContextSection, report: ContextReport) {
    val pct = if (report.totalChars <= 0) 0 else p.chars * 100 / report.totalChars
    val idx = report.parts.indexOf(p)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(13.dp)
                .clip(CircleShape)
                .background(partColor(idx))
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                p.name,
                style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text)
            )
            if (p.note.isNotBlank()) {
                Text(
                    p.note,
                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                )
            }
        }
        Text(
            "${fmt(p.chars)} 字 · $pct%",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim)
        )
    }
}

@Composable
private fun RuleNotes() {
    Text(
        "历史只带最近 24 条，更早的不发；对话记忆最多 12 条，钉住的另算（最多 20 条）。" +
            "还要给回复留出 token，真正能发出去的上限比窗口小一截。" +
            "token 按 1 token ≈ 1.5 字估算，含每条消息的角色标记开销，和上游计费会有几个点的出入。",
        style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint, lineHeight = 16.sp)
    )
}

private fun fmt(n: Int): String = "%,d".format(n)

private fun fmtTokens(n: Int): String =
    if (n >= 1000) "%,d".format(n) else n.toString()
