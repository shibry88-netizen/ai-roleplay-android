package com.airoleplay.app.domain

import java.time.LocalDate

/**
 * 农历与二十四节气换算。
 *
 * 只做三件事：公历 → 农历、农历 → 公历、公历 → 节气。
 * 数据来自 [CalTables]（1900–2100），范围外一律返回 null，调用方按「没有农历信息」降级，
 * 绝不自己编闰月或节气日期。
 */
object ChineseCalendar {

    const val MIN_YEAR = CalTables.MIN_YEAR
    const val MAX_YEAR = CalTables.MAX_YEAR

    /** 二十四节气，按公历年内顺序（小寒起、冬至止）。 */
    val TERM_NAMES: List<String> = listOf(
        "小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨",
        "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑",
        "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"
    )

    private val LUNAR_MONTHS = listOf(
        "正月", "二月", "三月", "四月", "五月", "六月",
        "七月", "八月", "九月", "十月", "冬月", "腊月"
    )
    private val CN_DIGITS = listOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    private val STEMS = listOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val BRANCHES = listOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")

    data class LunarDate(
        val year: Int,
        val month: Int,
        val day: Int,
        val leap: Boolean,
        /** 当月总天数（29 或 30），用于「三十遇小月按廿九」的兜底。 */
        val monthDays: Int
    )

    private data class MonthSlot(val month: Int, val leap: Boolean, val days: Int)

    private fun monthsOf(lunarYear: Int): List<MonthSlot> {
        val info = CalTables.lunarInfo(lunarYear)
        val leapMonth = info and 0xF
        val leapDays = if ((info shr 4) and 1 == 1) 30 else 29
        val out = ArrayList<MonthSlot>(13)
        for (m in 1..12) {
            val normalDays = if ((info shr (4 + m)) and 1 == 1) 30 else 29
            out += MonthSlot(m, false, normalDays)
            if (m == leapMonth) out += MonthSlot(m, true, leapDays)
        }
        return out
    }

    private fun yearDays(lunarYear: Int): Int = monthsOf(lunarYear).sumOf { it.days }

    /** 公历日期 → 农历。超出 1900–2100 数据范围返回 null。 */
    fun lunarOf(date: LocalDate): LunarDate? {
        val epoch = date.toEpochDay().toInt()
        val minEpoch = CalTables.newYearEpoch(MIN_YEAR)
        val maxYearStart = CalTables.newYearEpoch(MAX_YEAR)
        if (epoch < minEpoch) return null
        if (epoch >= maxYearStart + yearDays(MAX_YEAR)) return null
        // 二分找不大于 epoch 的最近一个农历年起点
        var lo = MIN_YEAR
        var hi = MAX_YEAR
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (CalTables.newYearEpoch(mid) <= epoch) lo = mid else hi = mid - 1
        }
        var offset = epoch - CalTables.newYearEpoch(lo)
        for (slot in monthsOf(lo)) {
            if (offset < slot.days) {
                return LunarDate(lo, slot.month, offset + 1, slot.leap, slot.days)
            }
            offset -= slot.days
        }
        return null
    }

    /** 农历某年某月（可闰）的天数；不存在返回 null。 */
    fun lunarMonthDays(lunarYear: Int, month: Int, leap: Boolean = false): Int? {
        if (lunarYear !in MIN_YEAR..MAX_YEAR || month !in 1..12) return null
        return monthsOf(lunarYear).firstOrNull { it.month == month && it.leap == leap }?.days
    }

    /**
     * 农历 → 公历。日期不存在（比如小月三十、不存在的闰月）返回 null。
     * 注意：农历 2100 年腊月会落到公历 2101 年 1 月，这是正常跨年，不按公历年份拒绝。
     */
    fun solarOfLunar(lunarYear: Int, month: Int, day: Int, leap: Boolean = false): LocalDate? {
        if (lunarYear !in MIN_YEAR..MAX_YEAR || month !in 1..12 || day !in 1..30) return null
        val months = monthsOf(lunarYear)
        var offset = 0
        for (slot in months) {
            if (slot.month == month && slot.leap == leap) {
                if (day > slot.days) return null
                return runCatching {
                    LocalDate.ofEpochDay((CalTables.newYearEpoch(lunarYear) + offset + day - 1).toLong())
                }.getOrNull()
            }
            offset += slot.days
        }
        return null
    }

    /** 某公历年的节气：当天正好是节气则返回名字，否则 null。 */
    fun solarTermOf(date: LocalDate): String? {
        val y = date.year
        if (y !in MIN_YEAR..MAX_YEAR) return null
        val month = date.monthValue
        val first = (month - 1) * 2
        for (i in first..first + 1) {
            if (CalTables.termDay(y, i) == date.dayOfMonth) return TERM_NAMES[i]
        }
        return null
    }

    /** 某年某节气（0=小寒 … 23=冬至）落在几月几号。 */
    fun solarTermDate(year: Int, index: Int): LocalDate? {
        if (year !in MIN_YEAR..MAX_YEAR || index !in 0..23) return null
        val month = index / 2 + 1
        val day = CalTables.termDay(year, index)
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    fun lunarMonthName(month: Int): String = LUNAR_MONTHS[month.coerceIn(1, 12) - 1]

    /** 月日文字，如「腊月初八」。 */
    fun monthDayLabel(ld: LunarDate): String =
        (if (ld.leap) "闰" else "") + LUNAR_MONTHS[ld.month - 1] + dayLabel(ld.day)

    /** 农历日名：初一…初十、十一…十九、二十、廿一…廿九、三十。 */
    fun dayLabel(day: Int): String = when {
        day in 1..9 -> "初" + CN_DIGITS[day]
        day == 10 -> "初十"
        day in 11..19 -> "十" + CN_DIGITS[day - 10]
        day == 20 -> "二十"
        day in 21..29 -> "廿" + CN_DIGITS[day - 20]
        else -> "三十"
    }

    fun ganzhiYear(lunarYear: Int): String {
        val s = ((lunarYear - 4) % 10 + 10) % 10
        val b = ((lunarYear - 4) % 12 + 12) % 12
        return STEMS[s] + BRANCHES[b]
    }

    /** 完整农历标签：「农历甲辰年腊月初八」。 */
    fun formatLunar(ld: LunarDate): String =
        "农历${ganzhiYear(ld.year)}年${monthDayLabel(ld)}"

    /** 某公历日期对应的完整农历标签；范围外返回 null。 */
    fun lunarLabelOf(date: LocalDate): String? = lunarOf(date)?.let { formatLunar(it) }
}
