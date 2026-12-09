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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.StatDef
import com.airoleplay.app.ui.components.JingDialog
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 自定义数值的查看与手动微调。
 *
 * 平时是模型在状态块里改，这个弹窗只解决两件事：一是让用户看得见「她现在的
 * 好感是多少、这个数字意味着什么」，二是模型这轮读错时能手动掰一格，
 * 不必为了一个数字再聊一整轮。
 *
 * 加减同样受 pace 与 min/max 约束——手动操作不该成为绕过规则的后门。
 */
@Composable
fun StatsDialog(
    stats: List<StatDef>,
    state: CharState,
    onAdjust: (key: String, step: Int) -> Unit,
    onClose: () -> Unit
) {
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
                Text("自定义数值", style = TextStyle(fontFamily = Display, fontSize = 18.sp, color = Ink.Text))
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
            Text(
                "平时由 AI 按剧情增减。点 − / ＋ 可以手动掰一格，幅度与范围跟自动变化一致。",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 15.sp)
            )
            Spacer(Modifier.height(10.dp))

            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                stats.forEach { def ->
                    val v = def.valueOf(state.vars)
                    val band = def.bandOf(v)
                    val frac = if (def.max > def.min) {
                        (v - def.min).toFloat() / (def.max - def.min)
                    } else 0f
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(def.name, style = TextStyle(fontFamily = Body, fontSize = 13.5.sp, color = Ink.Text))
                                    if (band.isNotBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            band,
                                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Gold),
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    "$v / ${def.max} · 单轮最多 ±${def.pace}",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            // 左减右加：和大多数数值控件一致，不用读说明
                            StepBtn("−") { onAdjust(def.key, -1) }
                            Spacer(Modifier.width(8.dp))
                            StepBtn("＋") { onAdjust(def.key, 1) }
                        }
                        Spacer(Modifier.height(7.dp))
                        // 细条只需要看「现在大概在哪一段」，不做刻度
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Ink.Line)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(frac.coerceIn(0f, 1f))
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Ink.Gold)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepBtn(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(999.dp))
            .border(1.dp, Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = TextStyle(fontFamily = Display, fontSize = 17.sp, color = Ink.Text))
    }
}
