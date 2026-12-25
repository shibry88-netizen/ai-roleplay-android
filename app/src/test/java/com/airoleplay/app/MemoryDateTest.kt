package com.airoleplay.app

import com.airoleplay.app.domain.MemoryDate
import com.airoleplay.app.domain.StoryCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 从玩家输入里认出「指的是哪一天」。
 *
 * 只认明确指向过去某一天的说法，宁可漏也不误召回：
 * 相对日、N 天前、第 N 天、具体公历日期（需启用日历）。
 */
class MemoryDateTest {

    private val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21)) // 第 1 天 = 2024-12-21

    @Test
    fun relativeWordsMapToPastDays() {
        assertEquals(setOf(10), MemoryDate.referencedDays("昨天那家店叫什么", today = 11, anchorEpochDay = null))
        assertEquals(setOf(10), MemoryDate.referencedDays("昨日聊到的事", today = 11, anchorEpochDay = null))
        assertEquals(setOf(10), MemoryDate.referencedDays("昨儿真好看", today = 11, anchorEpochDay = null))
        assertEquals(setOf(9), MemoryDate.referencedDays("前天你说过什么", today = 11, anchorEpochDay = null))
        assertEquals(setOf(8), MemoryDate.referencedDays("大前天去的那家", today = 11, anchorEpochDay = null))
        // 不早于第 1 天的被丢掉
        assertTrue(MemoryDate.referencedDays("昨天的事", today = 1, anchorEpochDay = null).isEmpty())
        assertTrue(MemoryDate.referencedDays("前天的事", today = 2, anchorEpochDay = null).isEmpty())
    }

    @Test
    fun daysAgoAndDayIndexAcceptChineseNumbers() {
        assertEquals(setOf(8), MemoryDate.referencedDays("三天前你买的书", today = 11, anchorEpochDay = null))
        assertEquals(setOf(8), MemoryDate.referencedDays("3 天前你买的书", today = 11, anchorEpochDay = null))
        assertEquals(setOf(6), MemoryDate.referencedDays("五天前的那个下午", today = 11, anchorEpochDay = null))
        assertEquals(setOf(9, 8), MemoryDate.referencedDays("两天前和三天前各发生了什么", today = 11, anchorEpochDay = null))
        // 超过 30 天的「N 天前」不认，避免乱数
        assertTrue(MemoryDate.referencedDays("四十天前的事", today = 100, anchorEpochDay = null).isEmpty())
        assertEquals(setOf(3), MemoryDate.referencedDays("还记得第 3 天吗", today = 11, anchorEpochDay = null))
        assertEquals(setOf(3), MemoryDate.referencedDays("还记得第三天吗", today = 11, anchorEpochDay = null))
        assertEquals(setOf(12), MemoryDate.referencedDays("第十二天你说的话", today = 20, anchorEpochDay = null))
    }

    @Test
    fun concreteDatesMapThroughCalendarAnchor() {
        // 第 1 天 = 2024-12-21，所以 12-23 = 第 3 天，12-25 = 第 5 天
        assertEquals(setOf(3), MemoryDate.referencedDays("12月23日那天下了雨", today = 10, anchorEpochDay = anchor))
        assertEquals(setOf(3), MemoryDate.referencedDays("12月23号那天下了雨", today = 10, anchorEpochDay = anchor))
        assertEquals(setOf(5), MemoryDate.referencedDays("2024年12月25日你送我的东西", today = 10, anchorEpochDay = anchor))
        assertEquals(setOf(5), MemoryDate.referencedDays("2024/12/25 那晚", today = 10, anchorEpochDay = anchor))
        assertEquals(setOf(3), MemoryDate.referencedDays("12-23 那天", today = 10, anchorEpochDay = anchor))
        assertEquals(setOf(5), MemoryDate.referencedDays("十二月二十五日", today = 10, anchorEpochDay = anchor))
        // 没启用日历：具体日期无法换算成游戏日
        assertTrue(MemoryDate.referencedDays("12月23日那天下了雨", today = 10, anchorEpochDay = null).isEmpty())
    }

    @Test
    fun concreteDatePicksMostRecentOccurrenceAcrossYears() {
        // 第 1 天 = 2024-12-21，第 12 天 = 2025-01-01
        // 今天是 2025-01-03（第 14 天），说「1月1日」应回到第 12 天
        assertEquals(setOf(12), MemoryDate.referencedDays("1月1日那天我们跨年", today = 14, anchorEpochDay = anchor))
        // 说「12月25日」应回到 2024 年的那次（第 5 天），而不是 2025 年还没到的那次
        assertEquals(setOf(5), MemoryDate.referencedDays("12月25日圣诞节", today = 14, anchorEpochDay = anchor))
        // 明确写年份时只认那一年
        assertEquals(setOf(5), MemoryDate.referencedDays("2024年12月25日", today = 400, anchorEpochDay = anchor))
        assertTrue(MemoryDate.referencedDays("2023年12月25日", today = 400, anchorEpochDay = anchor).isEmpty())
    }

    @Test
    fun futureAndHypotheticalExpressionsDoNotRecall() {
        assertEquals(emptySet<Int>(), MemoryDate.referencedDays("明天我们去哪", today = 10, anchorEpochDay = anchor))
        assertEquals(emptySet<Int>(), MemoryDate.referencedDays("后天见", today = 10, anchorEpochDay = anchor))
        assertEquals(emptySet<Int>(), MemoryDate.referencedDays("三天后再说", today = 10, anchorEpochDay = anchor))
        assertEquals(emptySet<Int>(), MemoryDate.referencedDays("还有三天就到了", today = 10, anchorEpochDay = anchor))
        assertEquals(emptySet<Int>(), MemoryDate.referencedDays("如果昨天没下雨呢", today = 10, anchorEpochDay = anchor))
        // 具体日期晚于今天 → 没有记忆
        assertTrue(MemoryDate.referencedDays("12月25日见", today = 3, anchorEpochDay = anchor).isEmpty())
        assertTrue(MemoryDate.referencedDays("2月30日那天", today = 100, anchorEpochDay = anchor).isEmpty())
    }

    @Test
    fun multipleClausesAndMixedReferences() {
        val days = MemoryDate.referencedDays(
            "昨天你说想去海边，12月23日那天还买了票，前天又改了主意，明天再决定吧",
            today = 10, anchorEpochDay = anchor
        )
        // 昨天=9，12-23=3，前天=8；明天不算
        assertEquals(setOf(9, 3, 8), days)
    }

    @Test
    fun blankAndDegenerateInputsAreSafe() {
        assertTrue(MemoryDate.referencedDays("", today = 10, anchorEpochDay = anchor).isEmpty())
        assertTrue(MemoryDate.referencedDays("随便聊聊", today = 10, anchorEpochDay = anchor).isEmpty())
        assertTrue(MemoryDate.referencedDays("昨天", today = 0, anchorEpochDay = anchor).isEmpty())
        assertTrue(MemoryDate.referencedDays("昨天", today = -5, anchorEpochDay = null).isEmpty())
    }
}
