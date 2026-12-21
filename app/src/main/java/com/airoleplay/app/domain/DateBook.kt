package com.airoleplay.app.domain

import com.airoleplay.app.data.DateEntry
import java.time.LocalDate

/**
 * 日期条目库（DateBook）：生日、纪念日、节日与二十四节气。
 *
 * 分两类来源：
 *  - **内置**：公历固定节日、农历传统节日、二十四节气，按 [ChineseCalendar] 计算，不落盘；
 *  - **用户条目**：存在 `SaveSlot.dateEntries`，支持每年公历/农历重复、一次性公历日期、一次性第 N 天。
 *
 * 所有计算仍是纯函数、不读系统时间：剧情日期永远来自 [StoryCalendar.dateOf]，
 * 所以第 N 天跳到哪一年、哪一月，节气与农历就跟着变。
 *
 * 超出农历数据范围（1900–2100）时，农历与节气自动不显示，公历条目与一次性日期照常工作。
 */
object DateBook {

    const val KIND_BIRTHDAY = "生日"
    const val KIND_ANNIVERSARY = "纪念日"
    const val KIND_FESTIVAL = "节日"
    const val KIND_OTHER = "其他"
    const val KIND_TERM = "节气"

    /** 用户可选的类型；节气只用于内置条目展示。 */
    val KINDS: List<String> = listOf(KIND_BIRTHDAY, KIND_ANNIVERSARY, KIND_FESTIVAL, KIND_OTHER)

    const val REPEAT_YEARLY_SOLAR = "yearly_solar"
    const val REPEAT_YEARLY_LUNAR = "yearly_lunar"
    const val REPEAT_ONCE_SOLAR = "once_solar"
    const val REPEAT_ONCE_DAY = "once_day"
    val REPEATS: List<String> = listOf(
        REPEAT_YEARLY_SOLAR, REPEAT_YEARLY_LUNAR, REPEAT_ONCE_SOLAR, REPEAT_ONCE_DAY
    )

    /** 提示词默认回看未来 7 天，最多列 5 条，避免每轮塞一长串日历。 */
    const val UPCOMING_DAYS = 7
    const val UPCOMING_LIMIT = 5

    data class BuiltinFestival(
        val name: String,
        val month: Int,
        val day: Int,
        /** 除夕等「某月最后一天」的节日用 true，忽略 [day]。 */
        val lastDayOfMonth: Boolean = false,
        /** 是否属于值得在日程/提示里当成「日子」过的节日；普通科普日、节气为 false。 */
        val major: Boolean = true
    )

    val SOLAR_FESTIVALS: List<BuiltinFestival> = listOf(
        BuiltinFestival("元旦", 1, 1),
        BuiltinFestival("情人节", 2, 14),
        BuiltinFestival("妇女节", 3, 8, major = false),
        BuiltinFestival("植树节", 3, 12, major = false),
        BuiltinFestival("愚人节", 4, 1, major = false),
        BuiltinFestival("劳动节", 5, 1),
        BuiltinFestival("儿童节", 6, 1),
        BuiltinFestival("建军节", 8, 1, major = false),
        BuiltinFestival("教师节", 9, 10, major = false),
        BuiltinFestival("国庆节", 10, 1),
        BuiltinFestival("万圣夜", 10, 31, major = false),
        BuiltinFestival("平安夜", 12, 24),
        BuiltinFestival("圣诞节", 12, 25)
    )

    val LUNAR_FESTIVALS: List<BuiltinFestival> = listOf(
        BuiltinFestival("春节", 1, 1),
        BuiltinFestival("元宵节", 1, 15),
        BuiltinFestival("龙抬头", 2, 2, major = false),
        BuiltinFestival("端午节", 5, 5),
        BuiltinFestival("七夕", 7, 7),
        BuiltinFestival("中秋节", 8, 15),
        BuiltinFestival("重阳节", 9, 9),
        BuiltinFestival("腊八节", 12, 8),
        BuiltinFestival("小年", 12, 23, major = false),
        BuiltinFestival("除夕", 12, 0, lastDayOfMonth = true)
    )

    /**
     * 日历/提示词里的一条命中。
     *
     * [entry] 非空表示用户添加的条目；[builtin] 为 true 表示内置节日/节气；
     * [major] 决定它是否值得替换她当天的自动日程。
     */
    data class Occ(
        val key: String,
        val text: String,
        val kind: String,
        val entry: DateEntry? = null,
        val builtin: Boolean = false,
        val major: Boolean = true
    )

    data class Upcoming(
        val offset: Int,
        val day: Int,
        val date: LocalDate?,
        val occ: Occ
    )

    private fun priority(kind: String): Int = when (kind) {
        KIND_BIRTHDAY -> 0
        KIND_ANNIVERSARY -> 1
        KIND_OTHER -> 2
        KIND_FESTIVAL -> 3
        KIND_TERM -> 4
        else -> 5
    }

    fun kindTag(kind: String): String = "[$kind]"

    fun repeatLabel(repeat: String): String = when (repeat) {
        REPEAT_YEARLY_SOLAR -> "每年公历"
        REPEAT_YEARLY_LUNAR -> "每年农历"
        REPEAT_ONCE_SOLAR -> "仅此一次"
        REPEAT_ONCE_DAY -> "第 N 天"
        else -> repeat
    }

    fun maxSolarDay(month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> 29
        else -> 0
    }

    /** 用户条目的重复说明，如「每年 12月25日」「每年农历 腊月初八」。 */
    fun metaLabel(entry: DateEntry): String = when (entry.repeat) {
        REPEAT_YEARLY_SOLAR -> "每年 ${entry.month}月${entry.dayOfMonth}日"
        REPEAT_YEARLY_LUNAR -> "每年农历 ${ChineseCalendar.lunarMonthName(entry.month)}${ChineseCalendar.dayLabel(entry.dayOfMonth)}"
        REPEAT_ONCE_SOLAR -> "仅此一次"
        REPEAT_ONCE_DAY -> "第 ${entry.gameDay} 天"
        else -> repeatLabel(entry.repeat)
    }

    /**
     * 校验并规范化一条用户条目；不合法返回 null（调用方忽略本次输入）。
     * 2 月 29 日允许作为「每年」条目：平年落到 2 月 28 日，不会消失。
     */
    fun sanitize(
        id: String,
        text: String,
        kind: String,
        repeat: String,
        month: Int,
        dayOfMonth: Int,
        epochDay: Int?,
        gameDay: Int,
        createdAt: Long = 0L
    ): DateEntry? {
        val t = text.trim().take(30)
        if (t.isEmpty() || id.isBlank()) return null
        val k = kind.trim().takeIf { it in KINDS } ?: KIND_OTHER
        return when (repeat) {
            REPEAT_YEARLY_SOLAR -> {
                if (month !in 1..12 || dayOfMonth !in 1..maxSolarDay(month)) return null
                DateEntry(id, t, k, repeat, month, dayOfMonth, null, 0, createdAt)
            }
            REPEAT_YEARLY_LUNAR -> {
                if (month !in 1..12 || dayOfMonth !in 1..30) return null
                DateEntry(id, t, k, repeat, month, dayOfMonth, null, 0, createdAt)
            }
            REPEAT_ONCE_SOLAR -> {
                val e = epochDay?.takeIf { StoryCalendar.validAnchor(it) != null } ?: return null
                val date = StoryCalendar.dateOfEpochDay(e) ?: return null
                DateEntry(id, t, k, repeat, date.monthValue, date.dayOfMonth, e, 0, createdAt)
            }
            REPEAT_ONCE_DAY -> {
                if (gameDay !in 1..99999) return null
                DateEntry(id, t, k, repeat, 1, 1, null, gameDay, createdAt)
            }
            else -> null
        }
    }

    private fun solarYearlyMatches(month: Int, day: Int, date: LocalDate): Boolean {
        if (month !in 1..12 || day !in 1..maxSolarDay(month)) return false
        if (date.monthValue != month) return false
        // 2 月 29 日在平年落到 2 月 28 日
        if (month == 2 && day == 29) return date.dayOfMonth == date.lengthOfMonth().coerceAtMost(29)
        return date.dayOfMonth == day
    }

    private fun lunarYearlyMatches(month: Int, day: Int, date: LocalDate): Boolean {
        if (month !in 1..12 || day !in 1..30) return false
        val ld = ChineseCalendar.lunarOf(date) ?: return false
        // 闰月不重复过节/过生日，避免一年出现两次
        if (ld.leap) return false
        if (ld.month != month) return false
        // 小月只有 29 天时，三十按廿九算
        val want = minOf(day, ld.monthDays)
        return ld.day == want
    }

    private fun matches(e: DateEntry, date: LocalDate?, day: Int?): Boolean = when (e.repeat) {
        REPEAT_ONCE_DAY -> day != null && e.gameDay > 0 && e.gameDay == day
        REPEAT_ONCE_SOLAR -> date != null && e.epochDay != null && e.epochDay == date.toEpochDay().toInt()
        REPEAT_YEARLY_SOLAR -> date != null && solarYearlyMatches(e.month, e.dayOfMonth, date)
        REPEAT_YEARLY_LUNAR -> date != null && lunarYearlyMatches(e.month, e.dayOfMonth, date)
        else -> false
    }

    private fun builtinsOn(date: LocalDate): List<Occ> {
        val out = mutableListOf<Occ>()
        val m = date.monthValue
        val d = date.dayOfMonth
        for (f in SOLAR_FESTIVALS) {
            if (f.month == m && f.day == d) {
                out += Occ("b:solar:${f.month}-${f.day}", f.name, KIND_FESTIVAL, null, builtin = true, major = f.major)
            }
        }
        val ld = ChineseCalendar.lunarOf(date)
        if (ld != null && !ld.leap) {
            for (f in LUNAR_FESTIVALS) {
                val hit = if (f.lastDayOfMonth) {
                    ld.month == f.month && ld.day == ld.monthDays
                } else {
                    ld.month == f.month && ld.day == f.day
                }
                if (hit) {
                    out += Occ("b:lunar:${f.month}-${f.day}-${f.name}", f.name, KIND_FESTIVAL, null, builtin = true, major = f.major)
                }
            }
        }
        val term = ChineseCalendar.solarTermOf(date)
        if (term != null) {
            out += Occ("b:term:$term", term, KIND_TERM, null, builtin = true, major = false)
        }
        return out
    }

    /**
     * 某一天（可同时给公历日期与剧情第几天）命中的全部日子，按重要程度排序。
     * [date] 为空（未启用日历）时只匹配一次性「第 N 天」条目。
     */
    fun occOn(
        entries: List<DateEntry>,
        date: LocalDate?,
        day: Int?,
        builtins: Boolean
    ): List<Occ> {
        val out = mutableListOf<Occ>()
        for (e in entries) {
            if (matches(e, date, day)) {
                out += Occ(e.id, e.text, e.kind, e, builtin = false, major = true)
            }
        }
        if (builtins && date != null) out += builtinsOn(date)
        return out.sortedWith(
            compareBy<Occ>({ priority(it.kind) }, { if (it.builtin) 1 else 0 })
        )
    }

    /** 剧情第 [day] 天命中的日子。 */
    fun occForDay(
        entries: List<DateEntry>,
        day: Int,
        anchorEpochDay: Int?,
        builtins: Boolean
    ): List<Occ> {
        val date = StoryCalendar.dateOf(day, anchorEpochDay)
        return occOn(entries, date, day, builtins)
    }

    /** 月历打点用：某个月每一天命中的日子（未启用日历返回空表）。 */
    fun marksInMonth(
        entries: List<DateEntry>,
        year: Int,
        month: Int,
        anchorEpochDay: Int?,
        builtins: Boolean
    ): Map<LocalDate, List<Occ>> {
        val anchor = StoryCalendar.validAnchor(anchorEpochDay) ?: return emptyMap()
        if (year !in StoryCalendar.MIN_YEAR..StoryCalendar.MAX_YEAR) return emptyMap()
        val first = runCatching { LocalDate.of(year, month, 1) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<LocalDate, List<Occ>>()
        val len = first.lengthOfMonth()
        for (d in 1..len) {
            val date = first.withDayOfMonth(d)
            val day = StoryCalendar.dayOf(date, anchor)
            val occs = occOn(entries, date, day, builtins)
            if (occs.isNotEmpty()) out[date] = occs
        }
        return out
    }

    /** 今天起 [window] 天内命中的日子，按日期升序、同一天按重要程度排。 */
    fun upcoming(
        entries: List<DateEntry>,
        day: Int,
        anchorEpochDay: Int?,
        builtins: Boolean,
        window: Int = UPCOMING_DAYS,
        limit: Int = UPCOMING_LIMIT
    ): List<Upcoming> {
        val all = mutableListOf<Upcoming>()
        for (offset in 0..window.coerceAtLeast(0)) {
            val d = day + offset
            val date = StoryCalendar.dateOf(d, anchorEpochDay)
            for (occ in occOn(entries, date, d, builtins)) {
                all += Upcoming(offset, d, date, occ)
            }
        }
        return all.sortedWith(
            compareBy<Upcoming>({ it.offset }, { priority(it.occ.kind) }, { if (it.occ.builtin) 1 else 0 })
        ).take(limit.coerceAtLeast(0))
    }

    /**
     * 提示词里的【日子】段。空列表返回空列表（整段不出现）。
     * 同一天的多条合并成一行；日期、星期、农历都已算好，模型直接照用。
     */
    fun upcomingLines(
        entries: List<DateEntry>,
        day: Int,
        anchorEpochDay: Int?,
        builtins: Boolean,
        window: Int = UPCOMING_DAYS,
        limit: Int = UPCOMING_LIMIT
    ): List<String> {
        val ups = upcoming(entries, day, anchorEpochDay, builtins, window, limit)
        if (ups.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        out += "【日子】（今天及未来 $window 天内的节日、节气与纪念日；日期已算好）"
        val groups = ups.groupBy { it.offset }
        groups.keys.sorted().forEach { offset ->
            val list = groups.getValue(offset)
            val first = list.first()
            val datePart = first.date?.let { date ->
                val lunar = ChineseCalendar.lunarOf(date)?.let { "，农历${ChineseCalendar.monthDayLabel(it)}" }.orEmpty()
                "${date.monthValue}月${date.dayOfMonth}日 ${StoryCalendar.weekdayShort(date)}$lunar"
            } ?: "第 ${first.day} 天"
            val lead = when (offset) {
                0 -> "今天"
                1 -> "明天"
                else -> "${offset}天后"
            }
            val occText = list.joinToString("；") { "${kindTag(it.occ.kind)} ${it.occ.text}" }
            out += "$lead（$datePart）：$occText"
        }
        out += "这些日子按剧情日历算好，不要记错或改写日期；今天或明天若遇到生日、纪念日或节日，可以自然提及或准备，但不要机械报日期，也不要把普通节气写成重大事件。"
        return out
    }

    /**
     * 当天值得替换她自动日程的日子（生日、纪念日、自定义条目与主要节日；不含节气）。
     * 保持重要程度顺序，最多两条。
     */
    fun specialAgenda(
        entries: List<DateEntry>,
        day: Int,
        anchorEpochDay: Int?,
        builtins: Boolean
    ): List<Occ> {
        return occForDay(entries, day, anchorEpochDay, builtins)
            .filter { it.major && it.kind != KIND_TERM }
            .distinctBy { it.text }
            .take(2)
    }

    /** 界面显示用：某天的农历标签（如「农历甲辰年腊月初八」）；范围外返回 null。 */
    fun lunarLabel(date: LocalDate): String? = ChineseCalendar.lunarLabelOf(date)
}
