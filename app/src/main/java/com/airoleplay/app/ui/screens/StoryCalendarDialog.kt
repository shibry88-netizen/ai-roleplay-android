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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airoleplay.app.data.AgendaItem
import com.airoleplay.app.data.DateEntry
import com.airoleplay.app.data.Plan
import com.airoleplay.app.domain.AgendaBook
import com.airoleplay.app.domain.ChineseCalendar
import com.airoleplay.app.domain.DateBook
import com.airoleplay.app.domain.Intimacy
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.ui.components.GhostButton
import com.airoleplay.app.ui.components.JingField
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
    /** 角色自己的日程：月历上用第二种颜色的点标出，选中日期可查看、添加、删除。 */
    agenda: List<AgendaItem> = emptyList(),
    /** 当前亲密度（0..100）；null 不显示。 */
    intimacy: Int? = null,
    /** 用户添加的生日 / 纪念日 / 节日条目；内置节日与节气由 [DateBook] 计算。 */
    dateEntries: List<DateEntry> = emptyList(),
    /** 是否显示内置公历节日、农历节日与二十四节气。 */
    dateBookEnabled: Boolean = true,
    startInSetup: Boolean = false,
    onDismiss: () -> Unit,
    onSetStart: (Int) -> Unit,
    onJumpDay: (Int) -> Unit,
    onAddAgenda: ((Int, String, String) -> Unit)? = null,
    onDeleteAgenda: ((String) -> Unit)? = null,
    onAddDateEntry: ((String, String, String, Int, Int, Int?, Int) -> Unit)? = null,
    onDeleteDateEntry: ((String) -> Unit)? = null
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
    val agendaByDate = remember(agenda, anchor) {
        agenda.filter { it.day >= 1 }.mapNotNull { item ->
            StoryCalendar.dateOf(item.day, anchor)?.let { it to item }
        }.groupBy({ it.first }, { it.second })
    }
    val page = remember(cursorYear, cursorMonth) { StoryCalendar.monthPage(cursorYear, cursorMonth) }
    val dateMap = remember(dateEntries, anchor, dateBookEnabled, cursorYear, cursorMonth, setup) {
        if (setup) emptyMap()
        else DateBook.marksInMonth(dateEntries, cursorYear, cursorMonth, anchor, dateBookEnabled)
    }
    var addingDay by remember { mutableStateOf<Int?>(null) }
    var addText by remember { mutableStateOf("") }
    var addPeriod by remember { mutableStateOf(AgendaBook.PERIOD_ALL) }

    // 「日子」添加表单：以选中日期为默认值，减少用户手填年月日与农历换算。
    var addingDate by remember { mutableStateOf(false) }
    var dateText by remember { mutableStateOf("") }
    var dateKind by remember { mutableStateOf(DateBook.KIND_BIRTHDAY) }
    var dateRepeat by remember { mutableStateOf(DateBook.REPEAT_YEARLY_SOLAR) }
    var dateMonth by remember { mutableStateOf("1") }
    var dateDay by remember { mutableStateOf("1") }
    var lunarMonth by remember { mutableStateOf("1") }
    var lunarDay by remember { mutableStateOf("1") }
    var dateGameDay by remember { mutableStateOf("1") }
    var dateError by remember { mutableStateOf("") }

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
                        val extra = intimacy?.let { "\n亲密度：${Intimacy.label(it)}" }.orEmpty()
                        "今天是 $today。金点是约定，青点是她自己的事，粉点是节日与纪念日；点日期可查看并跳转。$extra"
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
                            val hasAgenda = !setup && agendaByDate.containsKey(cell.date)
                            val hasDateEntry = !setup && dateMap.containsKey(cell.date)
                            CalendarCell(
                                dayOfMonth = cell.date.dayOfMonth,
                                inMonth = cell.inMonth,
                                selected = isSelected && !isCurrent,
                                current = isCurrent,
                                hasPlan = hasPlan,
                                hasAgenda = hasAgenda,
                                hasDateEntry = hasDateEntry,
                                enabled = true,
                                tag = "calendarDay_${StoryCalendar.epochDay(cell.date)}",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    selected = cell.date
                                    addingDate = false
                                    dateError = ""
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
                    DateBook.lunarLabel(selected)?.let { lunar ->
                        Spacer(Modifier.height(3.dp))
                        Text(
                            lunar,
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 10.5.sp,
                                color = Ink.TextFaint
                            )
                        )
                    }

                    // 日子与纪念日：生日、纪念日、内置节日与节气；点日期后可直接在此查看/增删。
                    val dayDates = DateBook.occOn(
                        dateEntries, selected, selDay?.takeIf { it >= 1 }, dateBookEnabled
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "日子与纪念日",
                            style = TextStyle(
                                fontFamily = Body,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Ink.TextDim
                            )
                        )
                        Spacer(Modifier.weight(1f))
                        if (onAddDateEntry != null) {
                            Text(
                                "＋ 添加",
                                modifier = Modifier
                                    .testTag("dateAdd")
                                    .clickable {
                                        addingDate = true
                                        dateText = ""
                                        dateError = ""
                                        dateKind = DateBook.KIND_BIRTHDAY
                                        dateRepeat = DateBook.REPEAT_YEARLY_SOLAR
                                        val ld = ChineseCalendar.lunarOf(selected)
                                        dateMonth = selected.monthValue.toString()
                                        dateDay = selected.dayOfMonth.toString()
                                        lunarMonth = (ld?.month ?: 1).toString()
                                        lunarDay = (ld?.day ?: 1).toString()
                                        dateGameDay = (num ?: 1).toString()
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold)
                            )
                        }
                    }
                    if (dayDates.isEmpty()) {
                        Text(
                            "这天没有特别的纪念日。",
                            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                        )
                    }
                    dayDates.forEach { occ ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            val meta = if (occ.builtin) "内置" else occ.entry?.let { DateBook.metaLabel(it) }.orEmpty()
                            Text(
                                "· ${DateBook.kindTag(occ.kind)} ${occ.text}${if (meta.isNotEmpty()) "（$meta）" else ""}",
                                modifier = Modifier.weight(1f),
                                style = TextStyle(
                                    fontFamily = Body,
                                    fontSize = 11.sp,
                                    color = Ink.Text,
                                    lineHeight = 16.sp
                                )
                            )
                            val entryId = occ.entry?.id
                            if (entryId != null && onDeleteDateEntry != null) {
                                Text(
                                    "删",
                                    modifier = Modifier
                                        .testTag("dateDel_$entryId")
                                        .clickable { onDeleteDateEntry(entryId) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose)
                                )
                            }
                        }
                    }
                    if (addingDate && onAddDateEntry != null) {
                        Spacer(Modifier.height(8.dp))
                        JingField(
                            label = "是什么日子",
                            value = dateText,
                            onChange = { dateText = it.take(30) },
                            placeholder = "例：她的生日 / 第一次见面",
                            singleLine = true,
                            minHeight = 46
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DateBook.KINDS.forEach { k ->
                                MiniChip(text = k, selected = dateKind == k, tag = "dateKind_$k") {
                                    dateKind = k
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DateBook.REPEATS.forEach { r ->
                                MiniChip(
                                    text = DateBook.repeatLabel(r),
                                    selected = dateRepeat == r,
                                    tag = "dateRepeat_$r"
                                ) { dateRepeat = r }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        when (dateRepeat) {
                            DateBook.REPEAT_YEARLY_SOLAR -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    JingField(
                                        label = "公历月",
                                        value = dateMonth,
                                        onChange = { dateMonth = it.filter { c -> c.isDigit() }.take(2) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        minHeight = 46,
                                        keyboardType = KeyboardType.Number,
                                        hint = "1–12"
                                    )
                                    JingField(
                                        label = "日",
                                        value = dateDay,
                                        onChange = { dateDay = it.filter { c -> c.isDigit() }.take(2) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        minHeight = 46,
                                        keyboardType = KeyboardType.Number,
                                        hint = "1–31"
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "2 月 29 日在平年按 2 月 28 日过。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            DateBook.REPEAT_YEARLY_LUNAR -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    JingField(
                                        label = "农历月",
                                        value = lunarMonth,
                                        onChange = { lunarMonth = it.filter { c -> c.isDigit() }.take(2) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        minHeight = 46,
                                        keyboardType = KeyboardType.Number,
                                        hint = "如八月填 8"
                                    )
                                    JingField(
                                        label = "农历日",
                                        value = lunarDay,
                                        onChange = { lunarDay = it.filter { c -> c.isDigit() }.take(2) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        minHeight = 46,
                                        keyboardType = KeyboardType.Number,
                                        hint = "如十五填 15"
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "按常规农历月计算，闰月不重复过；小月没有三十时按廿九算。",
                                    style = TextStyle(fontFamily = Body, fontSize = 10.sp, color = Ink.TextFaint)
                                )
                            }
                            DateBook.REPEAT_ONCE_SOLAR -> {
                                Text(
                                    "只记在 ${StoryCalendar.fullDateWithWeek(selected)} 这一天。",
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextDim)
                                )
                            }
                            DateBook.REPEAT_ONCE_DAY -> {
                                JingField(
                                    label = "剧情第几天",
                                    value = dateGameDay,
                                    onChange = { dateGameDay = it.filter { c -> c.isDigit() }.take(5) },
                                    singleLine = true,
                                    minHeight = 46,
                                    keyboardType = KeyboardType.Number,
                                    hint = "跟随剧情天数，不受日历起点影响"
                                )
                            }
                        }
                        if (dateError.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                dateError,
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "取消",
                                modifier = Modifier
                                    .clickable { addingDate = false; dateError = "" }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim)
                            )
                            Text(
                                "保存",
                                modifier = Modifier
                                    .testTag("dateSave")
                                    .clickable {
                                        val t = dateText.trim()
                                        var err = ""
                                        var m = 1
                                        var d = 1
                                        var e: Int? = null
                                        var g = 0
                                        if (t.isEmpty()) {
                                            err = "先写一下是什么日子"
                                        } else when (dateRepeat) {
                                            DateBook.REPEAT_YEARLY_SOLAR -> {
                                                val mm = dateMonth.toIntOrNull()
                                                val dd = dateDay.toIntOrNull()
                                                if (mm == null || mm !in 1..12) {
                                                    err = "公历月份需要是 1–12"
                                                } else if (dd == null || dd !in 1..DateBook.maxSolarDay(mm)) {
                                                    err = "公历日期不正确（2 月最多 29 日）"
                                                } else {
                                                    m = mm; d = dd
                                                }
                                            }
                                            DateBook.REPEAT_YEARLY_LUNAR -> {
                                                val mm = lunarMonth.toIntOrNull()
                                                val dd = lunarDay.toIntOrNull()
                                                if (mm == null || mm !in 1..12) {
                                                    err = "农历月份需要是 1–12"
                                                } else if (dd == null || dd !in 1..30) {
                                                    err = "农历日期需要是 1–30"
                                                } else {
                                                    m = mm; d = dd
                                                }
                                            }
                                            DateBook.REPEAT_ONCE_SOLAR -> {
                                                m = selected.monthValue
                                                d = selected.dayOfMonth
                                                e = StoryCalendar.epochDay(selected)
                                            }
                                            DateBook.REPEAT_ONCE_DAY -> {
                                                val gg = dateGameDay.toIntOrNull()
                                                if (gg == null || gg !in 1..99999) err = "第几天需要是 1–99999" else g = gg
                                            }
                                        }
                                        if (err.isNotEmpty()) {
                                            dateError = err
                                        } else {
                                            onAddDateEntry(t, dateKind, dateRepeat, m, d, e, g)
                                            addingDate = false
                                            dateError = ""
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold)
                            )
                        }
                    }
                    if (num != null) {
                        val dayAgenda = AgendaBook.today(agenda, num)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "她自己的事",
                                style = TextStyle(
                                    fontFamily = Body,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Ink.TextDim
                                )
                            )
                            Spacer(Modifier.weight(1f))
                            if (onAddAgenda != null) {
                                Text(
                                    "＋ 添加",
                                    modifier = Modifier
                                        .testTag("agendaAdd")
                                        .clickable {
                                            addingDay = num
                                            addText = ""
                                            addPeriod = AgendaBook.PERIOD_ALL
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Gold)
                                )
                            }
                        }
                        if (dayAgenda.isEmpty()) {
                            Text(
                                "这天她没有额外安排。",
                                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                            )
                        }
                        dayAgenda.forEach { item ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "· ${AgendaBook.line(item)}${if (item.manual) "（我加的）" else ""}",
                                    modifier = Modifier.weight(1f),
                                    style = TextStyle(
                                        fontFamily = Body,
                                        fontSize = 11.sp,
                                        color = Ink.Text,
                                        lineHeight = 16.sp
                                    )
                                )
                                if (onDeleteAgenda != null) {
                                    Text(
                                        "删",
                                        modifier = Modifier
                                            .testTag("agendaDel_${item.id}")
                                            .clickable { onDeleteAgenda(item.id) }
                                            .padding(horizontal = 6.dp, vertical = 3.dp),
                                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.Rose)
                                    )
                                }
                            }
                        }
                        if (addingDay == num && onAddAgenda != null) {
                            Spacer(Modifier.height(8.dp))
                            JingField(
                                label = "她的事",
                                value = addText,
                                onChange = { addText = it.take(40) },
                                placeholder = "例：去图书馆还书",
                                singleLine = true,
                                minHeight = 46
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AgendaBook.PERIODS.forEach { p ->
                                    val sel = addPeriod == p
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) Ink.Gold.copy(alpha = 0.18f) else Ink.Surface)
                                            .border(1.dp, if (sel) Ink.Gold else Ink.LineSoft, RoundedCornerShape(999.dp))
                                            .clickable { addPeriod = p }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            p,
                                            style = TextStyle(
                                                fontFamily = Body,
                                                fontSize = 10.5.sp,
                                                color = if (sel) Ink.Gold else Ink.TextDim
                                            )
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "取消",
                                    modifier = Modifier
                                        .clickable { addingDay = null }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim)
                                )
                                Text(
                                    "保存",
                                    modifier = Modifier
                                        .testTag("agendaSave")
                                        .clickable {
                                            if (addText.isNotBlank()) {
                                                onAddAgenda(num, addPeriod, addText)
                                                addingDay = null
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Gold)
                                )
                            }
                        }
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
    hasAgenda: Boolean = false,
    hasDateEntry: Boolean = false,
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
            // 约定标记：金点；她自己的事：青点。两个小点并排，不挤占数字位置
            Row(
                Modifier.padding(top = 1.dp),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                Box(
                    Modifier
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
                if (hasAgenda) {
                    Box(
                        Modifier
                            .size(3.dp)
                            .clip(CircleShape)
                            .background(if (current) Ink.OnGold else Color(0xFF6FB7C4))
                    )
                }
                if (hasDateEntry) {
                    Box(
                        Modifier
                            .size(3.dp)
                            .clip(CircleShape)
                            .background(if (current) Ink.OnGold else Ink.Rose)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniChip(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .testTag(tag)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold.copy(alpha = 0.18f) else Ink.Surface)
            .border(1.dp, if (selected) Ink.Gold else Ink.LineSoft, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body,
                fontSize = 10.5.sp,
                color = if (selected) Ink.Gold else Ink.TextDim
            )
        )
    }
}
