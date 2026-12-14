package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airoleplay.app.domain.StoryClock
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import androidx.compose.foundation.interaction.MutableInteractionSource

/**
 * 剧情时钟校正。
 *
 * 存在的理由：解析器再严也有漏网的说法（「还陪我看了整整一天的电影」就被算成
 * 又过了一天），自动推进又是一条单行道，一旦推错就没有出口。这里给玩家一个
 * 明确的自救入口 —— 长按顶栏那行时间就能打开。
 *
 * 只改天数与钟点，不动消息、状态值和存档里的其他东西。往回拨是允许的，
 * 因为这是玩家的指令，不是模型在猜。
 */
/**
 * 钟点步进，跨零点自动进/退一天。
 *
 * 抽成纯函数是为了能被单测覆盖：Robolectric 下 Dialog 是独立窗口，点击事件
 * 送不进去（节点查得到、performClick 不生效），交互只能这样验。
 */
internal fun stepClock(day: Int, minuteOfDay: Int, stepMinutes: Int): Pair<Int, Int> {
    var d = day.coerceIn(1, 9999)
    var m = minuteOfDay.coerceIn(0, 1439) + stepMinutes
    while (m < 0) {
        if (d > 1) { d -= 1; m += 1440 } else { m = 0; break }
    }
    while (m >= 1440) {
        if (d < 9999) { d += 1; m -= 1440 } else { m = 1439; break }
    }
    return d to m
}

@Composable
internal fun ClockFixDialog(
    day: Int,
    minuteOfDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
    calendarStart: Int? = null,
    onEditCalendar: (() -> Unit)? = null
) {
    var draftDay by remember { mutableIntStateOf(day.coerceAtLeast(1)) }
    var draftMinute by remember { mutableIntStateOf(minuteOfDay.coerceIn(0, 1439)) }
    val dirty = draftDay != day || draftMinute != minuteOfDay
    val anchorDate = StoryCalendar.validAnchor(calendarStart)?.let { StoryCalendar.dateOfEpochDay(it) }
    val draftDate = StoryCalendar.dateOf(draftDay, calendarStart)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { }   // 吞掉点击，避免点卡片内部也关闭
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(Ink.Bar)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(34.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Ink.Line)
                )
                Spacer(Modifier.height(16.dp))

                Text(
                    "校正时间",
                    style = TextStyle(
                        fontFamily = Display,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink.Text
                    )
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "剧情时钟只往前走。这里是唯一的例外——解析错了、模型自己跑快了，都在这儿改回来。",
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = 11.sp,
                        color = Ink.TextDim,
                        lineHeight = 17.sp
                    )
                )
                Spacer(Modifier.height(18.dp))

                // 天数
                StepperRow(
                    label = "第几天",
                    value = "第 $draftDay 天",
                    onMinus = { if (draftDay > 1) draftDay -= 1 },
                    onPlus = { if (draftDay < 9999) draftDay += 1 },
                    minusEnabled = draftDay > 1,
                    plusEnabled = draftDay < 9999,
                    tag = "clockDay"
                )
                Spacer(Modifier.height(10.dp))

                // 钟点：一次走 15 分钟，跨零点自动进/退一天
                StepperRow(
                    label = "钟点",
                    value = StoryClock.hhmm(draftMinute),
                    onMinus = {
                        val (d, m) = stepClock(draftDay, draftMinute, -15)
                        draftDay = d
                        draftMinute = m
                    },
                    onPlus = {
                        val (d, m) = stepClock(draftDay, draftMinute, 15)
                        draftDay = d
                        draftMinute = m
                    },
                    minusEnabled = true,
                    plusEnabled = true,
                    hint = "每次 15 分钟",
                    tag = "clockMinute"
                )

                Spacer(Modifier.height(12.dp))

                // 剧情日历：只存第 1 天是哪天，当前日期随天数自动往后跳
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "剧情日历",
                            style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
                        )
                        Text(
                            when {
                                draftDate != null -> "第 1 天 = ${StoryCalendar.fullDate(anchorDate ?: draftDate)}"
                                else -> "未设置 · 设定后日期随剧情一天天往后跳"
                            },
                            style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                        )
                    }
                    Text(
                        draftDate?.let { "${StoryCalendar.fullDate(it)} ${StoryCalendar.weekdayShort(it)}" }
                            ?: "未设置",
                        style = TextStyle(
                            fontFamily = Display,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (draftDate != null) Ink.Text else Ink.TextDim
                        )
                    )
                    if (onEditCalendar != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "日历 ›",
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Ink.Gold
                            ),
                            modifier = Modifier
                                .testTag("openCalendar")
                                .clickable { onEditCalendar() }
                                .padding(vertical = 6.dp, horizontal = 2.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    "改完只影响接下来写进提示词的时间，已经聊过的内容不会变。",
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = 10.sp,
                        color = Ink.TextFaint,
                        lineHeight = 15.sp
                    )
                )
                Spacer(Modifier.height(18.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消", Modifier.weight(1f)) { onDismiss() }
                    PrimaryButton(
                        if (dirty) "保存" else "没改动",
                        Modifier.weight(1f),
                        enabled = dirty
                    ) {
                        if (dirty) onConfirm(draftDay, draftMinute)
                        else onDismiss()
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusEnabled: Boolean = true,
    plusEnabled: Boolean = true,
    hint: String? = null,
    tag: String = ""
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextDim)
            )
            if (hint != null) {
                Text(
                    hint,
                    style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint)
                )
            }
        }
        StepButton("−", minusEnabled, onMinus, Modifier.testTag("${tag}Minus"))
        Box(Modifier.width(96.dp), contentAlignment = Alignment.Center) {
            Text(
                value,
                style = TextStyle(
                    fontFamily = Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink.Text
                )
            )
        }
        StepButton("＋", plusEnabled, onPlus, Modifier.testTag("${tag}Plus"))
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = remember { MutableInteractionSource() }
    val shape = CircleShape
    Box(
        modifier
            .size(38.dp)
            .pressScale(press, pressedScale = 0.9f)
            .clip(shape)
            .background(if (enabled) Ink.SurfaceMax else Ink.Surface.copy(alpha = 0.4f))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 17.sp,
                color = if (enabled) Ink.Text else Ink.TextFaint
            )
        )
    }
}
