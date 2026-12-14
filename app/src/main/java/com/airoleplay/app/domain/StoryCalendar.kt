package com.airoleplay.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 剧情日历：把「第 N 天」换算成公历上的某一天。
 *
 * 定位是 [StoryClock] 的一层皮，不是第二个时钟：
 *  - 存档里仍然只存 [com.airoleplay.app.data.SaveSlot.day] 与 `minuteOfDay`；
 *  - 日历只在存档上多记一个**第 1 天是哪天**（anchor / calendarStart）；
 *  - 第 N 天的日期永远由 `anchor + (N - 1) 天` 现算，不单独落盘。
 *
 * 这样设计的原因是「一天一天往后跳」必须和剧情天数同源：如果另存一个「今天几号」，
 * 跨日、手动校正、分支回溯各走各的，迟早出现天数和日期对不上。现在只有一条时间线，
 * 日期不可能漂移。
 *
 * 周一作为一周的第一天（中文日历习惯）；星期由公历日期自动算出，不交给模型。
 * 公历规则（大小月、闰年、跨年）全部走 `java.time.LocalDate`（minSdk 26 原生可用），
 * 不自己写一套容易错的闰年判断。
 */
object StoryCalendar {

    const val MIN_YEAR = 1
    const val MAX_YEAR = 9999

    /** 星期表头，周一开头。 */
    val WEEK_HEADER: List<String> = listOf("一", "二", "三", "四", "五", "六", "日")

    private val WEEK_SHORT = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    private val WEEK_FULL = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

    /** 日历里的一格。 */
    data class Cell(
        val date: LocalDate,
        /** false = 为了补齐整周而带出来的上个月/下个月日期，界面显示得淡一些。 */
        val inMonth: Boolean
    )

    /** 一个月的网格。固定 6 行 × 7 列，翻月时高度不跳。 */
    data class MonthPage(
        val year: Int,
        val month: Int,
        val rows: List<List<Cell>>
    ) {
        val cells: List<Cell> get() = rows.flatten()
    }

    fun isValidDate(year: Int, month: Int, day: Int): Boolean =
        year in MIN_YEAR..MAX_YEAR && runCatching { LocalDate.of(year, month, day) }.isSuccess

    fun epochDay(date: LocalDate): Int = date.toEpochDay().toInt()

    fun dateOfEpochDay(epochDay: Int): LocalDate? =
        runCatching { LocalDate.ofEpochDay(epochDay.toLong()) }.getOrNull()
            ?.takeIf { it.year in MIN_YEAR..MAX_YEAR }

    /** 存档上的起点是否仍然落在可用的公历范围内。 */
    fun validAnchor(epochDay: Int?): Int? =
        epochDay?.takeIf { dateOfEpochDay(it) != null }

    /**
     * 第 [day] 天对应的公历日期。没设置历法（anchor 为 null）时返回 null。
     *
     * 超出 1..9999 年（比如第 9999 天又往后加了很多年）也返回 null，
     * 界面与提示词自动退回「第 N 天」的旧写法，不崩。
     */
    fun dateOf(day: Int, anchorEpochDay: Int?): LocalDate? {
        val anchor = validAnchor(anchorEpochDay) ?: return null
        val base = dateOfEpochDay(anchor) ?: return null
        return runCatching {
            base.plusDays((day.coerceAtLeast(1) - 1).toLong())
        }.getOrNull()?.takeIf { it.year in MIN_YEAR..MAX_YEAR }
    }

    /**
     * 反过来：某个日期是第几天。比第 1 天早的日期返回负数或 0，调用方自行决定是否允许。
     */
    fun dayOf(date: LocalDate, anchorEpochDay: Int): Int? {
        val anchor = dateOfEpochDay(validAnchor(anchorEpochDay) ?: return null) ?: return null
        return (ChronoUnit.DAYS.between(anchor, date).toInt() + 1)
    }

    /** 某个月从周一起算的 6×7 网格。 */
    fun monthPage(year: Int, month: Int): MonthPage {
        val y = year.coerceIn(MIN_YEAR, MAX_YEAR)
        val m = month.coerceIn(1, 12)
        val first = LocalDate.of(y, m, 1)
        // DayOfWeek.MONDAY.value == 1，所以减 1 就是离本周周一差几天
        val lead = first.dayOfWeek.value - 1
        val start = first.minusDays(lead.toLong())
        val rows = (0 until 42).chunked(7).map { week ->
            week.map { i ->
                val d = start.plusDays(i.toLong())
                Cell(date = d, inMonth = d.monthValue == m && d.year == y)
            }
        }
        return MonthPage(y, m, rows)
    }

    /** 翻月（delta = ±1）或翻年（delta = ±12），自动跨年，夹在 1..9999 年。 */
    fun shiftMonth(year: Int, month: Int, deltaMonths: Int): Pair<Int, Int> {
        val base = (year.coerceIn(MIN_YEAR, MAX_YEAR) - 1) * 12 + (month.coerceIn(1, 12) - 1) + deltaMonths
        val clamped = base.coerceIn(0, (MAX_YEAR * 12) - 1)
        return (clamped / 12 + 1) to (clamped % 12 + 1)
    }

    fun weekdayShort(date: LocalDate): String = WEEK_SHORT[date.dayOfWeek.value - 1]

    fun weekdayFull(date: LocalDate): String = WEEK_FULL[date.dayOfWeek.value - 1]

    fun fullDate(date: LocalDate): String =
        "${date.year}年${date.monthValue}月${date.dayOfMonth}日"

    fun fullDateWithWeek(date: LocalDate): String =
        "${fullDate(date)} · ${weekdayFull(date)}"

    fun monthLabel(year: Int, month: Int): String = "${year}年${month}月"

    /**
     * 顶栏短格式。
     *
     * 没设置历法时保持原来的「第 3 天 21:40」，老存档与测试口径不变；
     * 设置后显示「2024/12/23 周一 21:40」——年份不能省，故事可能跨年。
     */
    fun short(day: Int, minuteOfDay: Int, anchorEpochDay: Int?): String {
        val date = dateOf(day, anchorEpochDay) ?: return StoryClock.short(day, minuteOfDay)
        val clock = StoryClock.hhmm(minuteOfDay)
        return String.format(
            Locale.US, "%d/%02d/%02d %s %s",
            date.year, date.monthValue, date.dayOfMonth, weekdayShort(date), clock
        )
    }

    /**
     * 提示词里的完整格式：
     * 「2024年12月23日 · 星期一 · 第 3 天 · 21:40 · 夜」。
     * 日期在前，让模型先看到具体年月日与星期，再对照第几天和钟点。
     */
    fun label(day: Int, minuteOfDay: Int, anchorEpochDay: Int?): String {
        val date = dateOf(day, anchorEpochDay) ?: return StoryClock.label(day, minuteOfDay)
        return "${fullDateWithWeek(date)} · ${StoryClock.label(day, minuteOfDay)}"
    }

    /** 约定到期日（游戏内第几天）对应的日期，给日历打点用。 */
    fun planDates(plans: List<com.airoleplay.app.data.Plan>, anchorEpochDay: Int?): Map<LocalDate, List<com.airoleplay.app.data.Plan>> {
        if (anchorEpochDay == null) return emptyMap()
        val out = LinkedHashMap<LocalDate, MutableList<com.airoleplay.app.data.Plan>>()
        for (p in plans) {
            if (p.status != "active") continue
            val d = dateOf(p.dueDay, anchorEpochDay) ?: continue
            out.getOrPut(d) { mutableListOf() }.add(p)
        }
        return out
    }
}
