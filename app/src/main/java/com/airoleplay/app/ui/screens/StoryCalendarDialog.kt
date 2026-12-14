package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airoleplay.app.data.Plan
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.PrimaryButton
import com.airoleplay.app.ui.components.pressScale
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import java.time.LocalDate

/**
 * 剧情日历。
 *
 * 两个用法共用一套月历：
 *  - **设定起点**（`setup = true`）：选「第 1 天」是哪年哪月哪日，确认后写回存档的
 *    `calendarStart`。老存档没设过日历、或从校正时间弹窗点「设置日历起点」时走这里。
 *  - **查看/跳转**：以当前剧情的日期所在月为起点，当前天高亮、有约定的日子打点；
 *    点某一天可以看它是「第几天」，再一键跳过去（走 [AppViewModel.setClock] 那条
 *    玩家显式改时间的路径，不走模型的自动推进）。
 *
 * 日期全部按公历由 `java.time.LocalDate` 计算，星期自动换算；界面不读系统时间——
 * 只有「还没设过起点时，月历默认翻到现实今天」这一点是 UI 的便利，不会写进存档。
 */
@Composable
internal fun StoryCalendarDialog(
    anchorEpochDay: Int?,
    day: Int,
    minuteOfDay: Int,
    plans: List<Plan>,
    startInSetup: Boolean = false,
    onDismiss: () -> Unit,
    onSetStart: (Int) -> Unit,
    onJumpDay: (Int) -> Unit
) {
    val anchor = StoryCalendar.validAnchor(anchorEpochDay)
    val anchorDate = anchor?.let { StoryCalendar.dateOfEpochDay(it) }
    val currentDate = StoryCalendar.dateOf(day, anchor)

    // 没设过日历直接进入「选起点」；否则默认看当前月份
    var setup by remember(anchorEpochDay, startInSetup) {
        mutableStateOf(startInSetup || anchor == null)
    }
    val initialDate = if (setup) (anchorDate ?: currentDate ?: LocalDate.now())
    else (currentDate ?: anchorDate ?: LocalDate.now())
    var cursorYear by remember(anchorEpochDay, startInSetup) { mutableIntStateOf(initialDate.year) }
    var cursorMonth by remember(anchorEpochDay, startInSetup) { mutableIntStateOf(initialDate.monthValue) }
    var selected by remember(anchorEpochDay, startInSetup) { mutableStateOf(initialDate) }

    val planMap = remember(plans, anchor) { StoryCalendar.planDates(plans, anchor) }
    val page = remember(cursorYear, cursorMonth) { StoryCalendar.monthPage(cursorYear, cursorMonth) }

    fun moveMonth(delta: Int) {
        val (y, m) = StoryCalendar.shiftMonth(cursorYear, cursorMonth, delta)
        cursorYear = y
        cursorMonth = m
    }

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
                    .verticalScroll(rememberScrollState())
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

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (setup) "设置日历起点" else "剧情日历",
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            fontFamily = Display,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink.Text
                        )
                    )
                    Text(
                        "关闭",
                        modifier = Modifier
                            .testTag("calendarClose")
                            .clickable { onDismiss() }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 11.sp,
                            color = Ink.TextDim
                        )
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (setup) {
                        "选定「第 1 天」是几月几号。之后剧情每过一天，公历日期就往后跳一天；月份大小、闰年和星期都由日期自动算。"
                    } else {
                        val today = currentDate?.let { "${StoryCalendar.fullDateWithWeek(it)} · 第 $day 天" }
                            ?: "第 $day 天"
                        "今天是 $today。有约定的日子带金点，点日期可查看并跳转。"
                    },
                    style = TextStyle(
                        fontFamily = Body,
                        fontSize = 11.sp,
                        color = Ink.TextDim,
                        lineHeight = 17.sp
                    )
                )
                Spacer(Modifier.height(14.dp))

                // 年月切换：« 翻年、‹ 翻月
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NavArrow("«", "calendarPrevYear") { moveMonth(-12) }
                        NavArrow("‹", "calendarPrevMonth") { moveMonth(-1) }
                    }
                    Text(
                        StoryCalendar.monthLabel(page.year, page.month),
                        style = TextStyle(
                            fontFamily = Display,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink.Text
                        ),
                        modifier = Modifier.testTag("calendarMonthLabel")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NavArrow("›", "calendarNextMonth") { moveMonth(1) }
                        NavArrow("»", "calendarNextYear") { moveMonth(12) }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // 星期表头
                Row(Modifier.fillMaxWidth()) {
                    StoryCalendar.WEEK_HEADER.forEach { w ->
                        Text(
                            w,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 10.sp,
                                color = Ink.TextFaint
                            )
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))

                // 6 × 7 日期格
                page.rows.forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { cell ->
                            val isSelected = cell.date == selected
                            val isCurrent = !setup && currentDate != null && cell.date == currentDate
                            val hasPlan = !setup && planMap.containsKey(cell.date)
                            CalendarCell(
                                dayOfMonth = cell.date.dayOfMonth,
                                inMonth = cell.inMonth,
                                selected = isSelected && !isCurrent,
                                current = isCurrent,
                                hasPlan = hasPlan,
                                enabled = true,
                                tag = "calendarDay_${StoryCalendar.epochDay(cell.date)}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    selected = cell.date
                                    if (cell.date.year != page.year || cell.date.monthValue != page.month) {
                                        cursorYear = cell.date.year
                                        cursorMonth = cell.date.monthValue
                                    }
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (setup) {
                    val preview = "第 1 天：${StoryCalendar.fullDateWithWeek(selected)}"
                    Text(
                        preview,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink.Gold
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (anchor != null) {
                            GhostButton("取消", Modifier.weight(1f)) {
                                // 已有起点时取消只是回到查看模式，不关窗
                                setup = false
                                selected = currentDate ?: anchorDate ?: selected
                            }
                        } else {
                            GhostButton("取消", Modifier.weight(1f)) { onDismiss() }
                        }
                        PrimaryButton("设为第 1 天", Modifier.weight(1f)) {
                            onSetStart(StoryCalendar.epochDay(selected))
                        }
                    }
                } else {
                    val selDay = anchor?.let { StoryCalendar.dayOf(selected, it) }
                    val num = selDay?.takeIf { it in 1..9999 }
                    val detail = if (num != null) {
                        "${StoryCalendar.fullDateWithWeek(selected)} · 第 $num 天"
                    } else {
                        "${StoryCalendar.fullDateWithWeek(selected)} · 早于第 1 天"
                    }
                    Text(
                        detail,
                        style = TextStyle(
                            fontFamily = Body,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink.Gold
                        )
                    )
                    val dayPlans = planMap[selected].orEmpty()
                    if (dayPlans.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "约定：" + dayPlans.joinToString("、") { it.text },
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 11.sp,
                                color = Ink.TextDim,
                                lineHeight = 16.sp
                            )
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostButton("改第 1 天", Modifier.weight(1f)) {
                            setup = true
                            selected = anchorDate ?: selected
                        }
                        PrimaryButton(
                            if (num != null && num != day) "跳到这一天" else "就是这一天",
                            Modifier.weight(1f),
                            enabled = num != null && num != day
                        ) {
                            if (num != null) onJumpDay(num)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun NavArrow(text: String, tag: String, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .testTag(tag)
            .size(32.dp)
            .pressScale(press, pressedScale = 0.9f)
            .clip(CircleShape)
            .background(Ink.Surface)
            .clickable(interactionSource = press, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(fontFamily = Body, fontSize = 16.sp, color = Ink.Text)
        )
    }
}

@Composable
private fun CalendarCell(
    dayOfMonth: Int,
    inMonth: Boolean,
    selected: Boolean,
    current: Boolean,
    hasPlan: Boolean,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    Box(
        modifier
            .testTag(tag)
            .aspectRatio(1.05f)
            .padding(2.dp)
            .clip(CircleShape)
            .then(
                when {
                    current -> Modifier.background(Ink.Gold)
                    selected -> Modifier.background(Ink.Gold.copy(alpha = 0.16f))
                        .border(1.dp, Ink.Gold, CircleShape)
                    else -> Modifier
                }
            )
            .clickable(enabled = enabled, interactionSource = press, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                dayOfMonth.toString(),
                style = TextStyle(
                    fontFamily = Body,
                    fontSize = 12.5.sp,
                    fontWeight = if (current || selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        current -> Ink.OnGold
                        !inMonth -> Ink.TextFaint.copy(alpha = 0.45f)
                        selected -> Ink.Text
                        else -> Ink.TextDim
                    }
                )
            )
            // 约定标记：一个小金点，不挤占数字位置
            Box(
                Modifier
                    .padding(top = 1.dp)
                    .size(3.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            !hasPlan -> Color.Transparent
                            current -> Ink.OnGold
                            else -> Ink.Gold
                        }
                    )
            )
        }
    }
}
