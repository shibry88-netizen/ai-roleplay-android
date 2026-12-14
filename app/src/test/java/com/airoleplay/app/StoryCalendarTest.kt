package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Plan
import com.airoleplay.app.data.SaveSlot
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.StoryCalendar
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 剧情日历：把「第 N 天」投影到公历上。
 *
 * 重点不是界面，而是日期算得对：大小月、闰年、跨年、星期必须是 `LocalDate` 算出来的，
 * 不能靠模型，也不该自己写闰年公式。另有两点边界要钉住：
 *  - 没设日历（anchor = null）时完全退回旧口径；
 *  - 超出公历范围时优雅退回「第 N 天」，不能崩。
 */
class StoryCalendarTest {

    /** 题目里的例子：游戏设定在 2024-12-21，那第 1 天就是这天。 */
    private val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21))

    private fun build(
        clockDay: Int,
        clockMinute: Int,
        calendarStart: Int?,
        plans: List<Plan> = emptyList()
    ): String = Prompt.build(
        name = "林晚桐",
        desc = "",
        persona = "",
        scenario = "",
        greeting = "",
        example = "",
        state = CharState(),
        worlds = emptyList(),
        memories = emptyList(),
        isGroup = false,
        clockDay = clockDay,
        clockMinute = clockMinute,
        calendarStart = calendarStart,
        plans = plans
    )

    @Test
    fun dayOneIsTheAnchorAndAdvancesOneDayAtATime() {
        assertEquals(LocalDate.of(2024, 12, 21), StoryCalendar.dateOf(1, anchor))
        assertEquals(LocalDate.of(2024, 12, 22), StoryCalendar.dateOf(2, anchor))
        assertEquals(LocalDate.of(2024, 12, 31), StoryCalendar.dateOf(11, anchor))
        assertEquals(LocalDate.of(2025, 1, 1), StoryCalendar.dateOf(12, anchor))
        assertEquals(LocalDate.of(2025, 12, 21), StoryCalendar.dateOf(366, anchor))
        // 第 0 天 / 负数按第 1 天兜底
        assertEquals(LocalDate.of(2024, 12, 21), StoryCalendar.dateOf(0, anchor))
    }

    @Test
    fun leapYearAndMonthLengthsComeFromLocalDate() {
        val leap = StoryCalendar.epochDay(LocalDate.of(2024, 2, 28))
        assertEquals(LocalDate.of(2024, 2, 29), StoryCalendar.dateOf(2, leap))
        assertEquals(LocalDate.of(2024, 3, 1), StoryCalendar.dateOf(3, leap))
        val common = StoryCalendar.epochDay(LocalDate.of(2023, 2, 28))
        assertEquals(LocalDate.of(2023, 3, 1), StoryCalendar.dateOf(2, common))
        // 跨世纪非闰年（2100 能被 4 整除，但世纪年要能被 400 整除）
        val c = StoryCalendar.epochDay(LocalDate.of(2100, 2, 28))
        assertEquals(LocalDate.of(2100, 3, 1), StoryCalendar.dateOf(2, c))
        val c400 = StoryCalendar.epochDay(LocalDate.of(2000, 2, 28))
        assertEquals(LocalDate.of(2000, 2, 29), StoryCalendar.dateOf(2, c400))
    }

    @Test
    fun weekdaysAreDerivedCorrectly() {
        assertEquals("周六", StoryCalendar.weekdayShort(LocalDate.of(2024, 12, 21)))
        assertEquals("周日", StoryCalendar.weekdayShort(LocalDate.of(2024, 12, 22)))
        assertEquals("星期一", StoryCalendar.weekdayFull(LocalDate.of(2024, 12, 23)))
        assertEquals("周日", StoryCalendar.weekdayShort(LocalDate.of(2024, 12, 29)))
        assertEquals("周三", StoryCalendar.weekdayShort(LocalDate.of(2025, 1, 1)))
    }

    @Test
    fun headerAndPromptSwitchOnlyWhenCalendarEnabled() {
        // 没设日历：和 3.39 完全一样
        assertEquals("第 3 天 21:40", StoryCalendar.short(3, 21 * 60 + 40, null))
        assertEquals("第 3 天 · 21:40 · 夜", StoryCalendar.label(3, 21 * 60 + 40, null))

        assertEquals("2024/12/23 周一 21:40", StoryCalendar.short(3, 21 * 60 + 40, anchor))
        assertEquals(
            "2024年12月23日 · 星期一 · 第 3 天 · 21:40 · 夜",
            StoryCalendar.label(3, 21 * 60 + 40, anchor)
        )
    }

    @Test
    fun promptInjectsCalendarDateAndForbidsInventingWeekday() {
        val withCalendar = build(3, 21 * 60 + 40, anchor)
        assertTrue(withCalendar.contains("【时间】2024年12月23日 · 星期一 · 第 3 天 · 21:40 · 夜"))
        assertTrue(withCalendar.contains("星期由日期自动算出"))
        assertTrue(withCalendar.contains("日期会随剧情天数一天天往后走"))

        val without = build(3, 21 * 60 + 40, null)
        assertTrue(without.contains("【时间】第 3 天 · 21:40 · 夜"))
        assertFalse(without.contains("星期由日期自动算出"))
    }

    @Test
    fun outOfRangeFallsBackToDayCounter() {
        // 9999-12-31 往后加一天会越过 LocalDate 上限，不能抛异常
        val maxAnchor = StoryCalendar.epochDay(LocalDate.of(9999, 12, 31))
        assertNull(StoryCalendar.dateOf(2, maxAnchor))
        assertEquals("第 2 天 08:00", StoryCalendar.short(2, 8 * 60, maxAnchor))
        assertEquals("第 2 天 · 08:00 · 上午", StoryCalendar.label(2, 8 * 60, maxAnchor))
    }

    @Test
    fun monthGridStartsWithMondayAndCoversWholeMonth() {
        // 2024-12-01 是周日，周一起算前面要补 6 天（11-25 ~ 11-30）
        val page = StoryCalendar.monthPage(2024, 12)
        assertEquals(6, page.rows.size)
        assertEquals(7, page.rows[0].size)
        assertEquals(LocalDate.of(2024, 11, 25), page.rows[0][0].date)
        assertFalse(page.rows[0][0].inMonth)
        assertEquals(LocalDate.of(2024, 12, 1), page.rows[0][6].date)
        assertTrue(page.rows[0][6].inMonth)
        assertEquals(31, page.cells.count { it.inMonth })
        assertEquals(LocalDate.of(2024, 12, 31), page.cells.first { it.inMonth && it.date.dayOfMonth == 31 }.date)

        // 闰年二月 29 天
        assertEquals(29, StoryCalendar.monthPage(2024, 2).cells.count { it.inMonth })
        assertEquals(28, StoryCalendar.monthPage(2025, 2).cells.count { it.inMonth })
        // 每个月都恰好 42 格
        for (m in 1..12) assertEquals(42, StoryCalendar.monthPage(2024, m).cells.size)
    }

    @Test
    fun monthShiftRollsOverYearAndClamps() {
        assertEquals(2024 to 12, StoryCalendar.shiftMonth(2024, 12, 0))
        assertEquals(2025 to 1, StoryCalendar.shiftMonth(2024, 12, 1))
        assertEquals(2024 to 12, StoryCalendar.shiftMonth(2025, 1, -1))
        assertEquals(2023 to 12, StoryCalendar.shiftMonth(2024, 1, -1))
        assertEquals(2025 to 12, StoryCalendar.shiftMonth(2024, 12, 12))
        assertEquals(2023 to 12, StoryCalendar.shiftMonth(2024, 12, -12))
        // 年份夹在 1..9999
        assertEquals(1 to 1, StoryCalendar.shiftMonth(1, 1, -1))
        assertEquals(9999 to 12, StoryCalendar.shiftMonth(9999, 12, 1))
    }

    @Test
    fun dayOfIsTheInverseOfDateOf() {
        assertEquals(1, StoryCalendar.dayOf(LocalDate.of(2024, 12, 21), anchor))
        assertEquals(12, StoryCalendar.dayOf(LocalDate.of(2025, 1, 1), anchor))
        assertEquals(0, StoryCalendar.dayOf(LocalDate.of(2024, 12, 20), anchor))
        assertEquals(-1, StoryCalendar.dayOf(LocalDate.of(2024, 12, 19), anchor))
    }

    @Test
    fun planDatesMapsDueDayToCalendarDate() {
        val plans = listOf(
            Plan(id = "p1", text = "去露营", dueDay = 3, createdDay = 1, status = "active"),
            Plan(id = "p2", text = "看海", dueDay = 3, createdDay = 1, status = "active"),
            Plan(id = "p3", text = "已取消", dueDay = 4, createdDay = 1, status = "missed"),
            Plan(id = "p4", text = "跨年", dueDay = 12, createdDay = 1, status = "active")
        )
        val map = StoryCalendar.planDates(plans, anchor)
        assertEquals(2, map[LocalDate.of(2024, 12, 23)]?.size)
        assertFalse(map.containsKey(LocalDate.of(2024, 12, 24)))
        assertNotNull(map[LocalDate.of(2025, 1, 1)])
        assertTrue(StoryCalendar.planDates(plans, null).isEmpty())
    }

    @Test
    fun oldSaveWithoutCalendarFieldStillDecodes() {
        // 老 JSON 没有 calendarStart 键，必须靠默认值读成 null，不能抛异常
        val old = """{"id":"sv_1","ownerId":"c_livia","title":"旧存档"}"""
        val save = Json { ignoreUnknownKeys = true; encodeDefaults = true }.decodeFromString(SaveSlot.serializer(), old)
        assertNull(save.calendarStart)
        assertEquals(1, save.day)

        // 新字段能往返
        val now = save.copy(calendarStart = anchor)
        val text = Json { encodeDefaults = true }.encodeToString(SaveSlot.serializer(), now)
        val back = Json { ignoreUnknownKeys = true }.decodeFromString(SaveSlot.serializer(), text)
        assertEquals(anchor, back.calendarStart)
    }

    @Test
    fun relativeDatesAndPlanCountdownAreComputedInCode() {
        val plans = listOf(
            Plan(id = "p0", text = "今天的事", dueDay = 3, createdDay = 1, status = "active"),
            Plan(id = "p1", text = "去露营", dueDay = 5, createdDay = 1, status = "active"),
            Plan(id = "p2", text = "跨年", dueDay = 12, createdDay = 1, status = "active"),
            Plan(id = "p3", text = "已错过", dueDay = 6, createdDay = 1, status = "missed"),
            Plan(id = "p4", text = "明天的", dueDay = 4, createdDay = 1, status = "active")
        )
        val lines = StoryCalendar.contextLines(3, anchor, plans)
        // 第 3 天 = 2024-12-23，昨天 12-22 周日，明天 12-24 周二
        assertEquals(
            "【日历】昨天 2024年12月22日 星期日（第 2 天）｜明天 2024年12月24日 星期二（第 4 天）",
            lines[0]
        )
        // 今天/明天的约定已有单独段落，这里只列后天以后；错过的不列
        assertEquals(
            "【接下来】12月25日 周三（2天后）去露营；1月1日 周三（9天后）跨年",
            lines[1]
        )
        // 第 1 天没有昨天
        val first = StoryCalendar.contextLines(1, anchor, emptyList())
        assertEquals(
            "【日历】今天是故事的第 1 天，没有昨天｜明天 2024年12月22日 星期日（第 2 天）",
            first[0]
        )
        // 没启用日历就完全退回旧提示词
        assertTrue(StoryCalendar.contextLines(3, null, plans).isEmpty())
    }

    @Test
    fun promptInjectsCalendarBlockAndNextPlans() {
        val plans = listOf(Plan(id = "p1", text = "去露营", dueDay = 5, createdDay = 1, status = "active"))
        val text = build(3, 21 * 60 + 40, anchor, plans)
        assertTrue(text.contains("【日历】昨天 2024年12月22日 星期日（第 2 天）｜明天 2024年12月24日 星期二（第 4 天）"))
        assertTrue(text.contains("【接下来】12月25日 周三（2天后）去露营"))
        assertTrue(text.contains("相隔天数都已经算好"))
    }

    @Test
    fun stampFormatsForHistoryAndEvents() {
        assertEquals("", StoryCalendar.stamp(0, anchor))
        assertEquals("2024-12-23 周一 · 第 3 天", StoryCalendar.stamp(3, anchor))
        assertEquals("第 3 天", StoryCalendar.stamp(3, null))
    }
}
