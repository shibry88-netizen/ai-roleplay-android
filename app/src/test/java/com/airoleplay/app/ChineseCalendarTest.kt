package com.airoleplay.app

import com.airoleplay.app.domain.ChineseCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 农历与二十四节气换算。
 *
 * 数据表按 1900–2100 生成，这里钉住：
 *  - 已知日期（春节、中秋、闰月、除夕）换算正确；
 *  - 双向换算在 201 年里可逆，不越界不崩；
 *  - 节气日期与真实公历一致；
 *  - 超出范围 / 不存在的日期返回 null，不瞎编。
 */
class ChineseCalendarTest {

    @Test
    fun knownLunarDatesMatch() {
        val cny = ChineseCalendar.lunarOf(LocalDate.of(2024, 2, 10))!!
        assertEquals(2024, cny.year)
        assertEquals(1, cny.month)
        assertEquals(1, cny.day)
        assertFalse(cny.leap)
        assertEquals("农历甲辰年正月初一", ChineseCalendar.formatLunar(cny))

        val cny2025 = ChineseCalendar.lunarOf(LocalDate.of(2025, 1, 29))!!
        assertEquals(2025, cny2025.year)
        assertEquals(1, cny2025.month)
        assertEquals(1, cny2025.day)

        val midAutumn = ChineseCalendar.lunarOf(LocalDate.of(2024, 9, 17))!!
        assertEquals(8, midAutumn.month)
        assertEquals(15, midAutumn.day)
        assertEquals("农历甲辰年八月十五", ChineseCalendar.formatLunar(midAutumn))

        val laba = ChineseCalendar.lunarOf(LocalDate.of(2025, 1, 7))!!
        assertEquals(2024, laba.year)
        assertEquals(12, laba.month)
        assertEquals(8, laba.day)
        assertEquals("农历甲辰年腊月初八", ChineseCalendar.formatLunar(laba))
    }

    @Test
    fun leapMonthIsHandled() {
        val leapStart = ChineseCalendar.lunarOf(LocalDate.of(2023, 3, 22))!!
        assertEquals(2023, leapStart.year)
        assertEquals(2, leapStart.month)
        assertEquals(1, leapStart.day)
        assertTrue(leapStart.leap)
        assertEquals("闰二月初一", ChineseCalendar.monthDayLabel(leapStart))

        assertNull("2023 年闰二月不存在三十", ChineseCalendar.solarOfLunar(2023, 2, 30, leap = true))
        assertEquals(LocalDate.of(2023, 3, 22), ChineseCalendar.solarOfLunar(2023, 2, 1, leap = true))
        // 同年普通二月也还在
        assertEquals(LocalDate.of(2023, 2, 20), ChineseCalendar.solarOfLunar(2023, 2, 1, leap = false))

        // 2025 年闰六月
        val leap6 = ChineseCalendar.lunarOf(LocalDate.of(2025, 7, 25))!!
        assertEquals(6, leap6.month)
        assertEquals(1, leap6.day)
        assertTrue(leap6.leap)
        // 不存在的闰月返回 null
        assertNull(ChineseCalendar.solarOfLunar(2024, 6, 1, leap = true))
    }

    @Test
    fun lunarToSolarKnownDates() {
        assertEquals(LocalDate.of(2024, 2, 10), ChineseCalendar.solarOfLunar(2024, 1, 1))
        assertEquals(LocalDate.of(2024, 9, 17), ChineseCalendar.solarOfLunar(2024, 8, 15))
        assertEquals(LocalDate.of(2025, 1, 7), ChineseCalendar.solarOfLunar(2024, 12, 8))
        assertEquals(LocalDate.of(2025, 1, 28), ChineseCalendar.solarOfLunar(2024, 12, 29))
        assertNull("2024 腊月只有 29 天", ChineseCalendar.solarOfLunar(2024, 12, 30))
        assertEquals(29, ChineseCalendar.lunarMonthDays(2024, 12))
        assertEquals(29, ChineseCalendar.lunarMonthDays(2024, 1))
        assertNull(ChineseCalendar.lunarMonthDays(2024, 13))
    }

    @Test
    fun roundTripHoldsForEverySupportedYear() {
        for (y in ChineseCalendar.MIN_YEAR..ChineseCalendar.MAX_YEAR) {
            for (m in listOf(1, 6, 12)) {
                val len = ChineseCalendar.lunarMonthDays(y, m) ?: error("$y-$m 缺月份")
                assertTrue("$y-$m 天数异常: $len", len == 29 || len == 30)
                val day = if (m == 12) len else 1
                val solar = ChineseCalendar.solarOfLunar(y, m, day)
                assertNotNull("$y 农历 $m/$day 换算失败", solar)
                val back = ChineseCalendar.lunarOf(solar!!)
                assertNotNull("$y 农历 $m/$day 回算失败: $solar", back)
                assertEquals(y, back!!.year)
                assertEquals(m, back.month)
                assertEquals(day, back.day)
                assertFalse(back.leap)
            }
        }
    }

    @Test
    fun solarTermsAreAccurate() {
        assertEquals("立春", ChineseCalendar.solarTermOf(LocalDate.of(2024, 2, 4)))
        assertEquals("清明", ChineseCalendar.solarTermOf(LocalDate.of(2024, 4, 4)))
        assertEquals("冬至", ChineseCalendar.solarTermOf(LocalDate.of(2024, 12, 21)))
        assertEquals("立春", ChineseCalendar.solarTermOf(LocalDate.of(2025, 2, 3)))
        assertEquals(LocalDate.of(2025, 4, 4), ChineseCalendar.solarTermDate(2025, 6))
        assertEquals(LocalDate.of(2024, 12, 21), ChineseCalendar.solarTermDate(2024, 23))
        assertNull(ChineseCalendar.solarTermOf(LocalDate.of(2024, 2, 5)))
        assertNull(ChineseCalendar.solarTermDate(2025, 24))
    }

    @Test
    fun everyYearHasAll24TermsAtTheExpectedMonth() {
        for (y in ChineseCalendar.MIN_YEAR..ChineseCalendar.MAX_YEAR) {
            for (i in 0..23) {
                val date = ChineseCalendar.solarTermDate(y, i)
                assertNotNull("$y 年第 $i 个节气缺失", date)
                assertEquals("$y 年第 $i 个节气月份不对", i / 2 + 1, date!!.monthValue)
                assertEquals(ChineseCalendar.TERM_NAMES[i], ChineseCalendar.solarTermOf(date))
            }
        }
    }

    @Test
    fun outOfRangeAndInvalidInputsReturnNullGracefully() {
        assertNull(ChineseCalendar.lunarOf(LocalDate.of(1899, 12, 31)))
        assertNull(ChineseCalendar.lunarOf(LocalDate.of(1900, 1, 1)))
        assertNull(ChineseCalendar.lunarOf(LocalDate.of(2101, 6, 1)))
        assertNull(ChineseCalendar.solarTermOf(LocalDate.of(1899, 2, 4)))
        assertNull(ChineseCalendar.solarTermOf(LocalDate.of(2101, 2, 4)))
        assertNull(ChineseCalendar.solarOfLunar(1899, 1, 1))
        assertNull(ChineseCalendar.solarOfLunar(2101, 1, 1))
        assertNull(ChineseCalendar.solarOfLunar(2024, 0, 1))
        assertNull(ChineseCalendar.solarOfLunar(2024, 13, 1))
        assertNull(ChineseCalendar.solarOfLunar(2024, 1, 0))
        assertNull(ChineseCalendar.solarOfLunar(2024, 1, 31))
        // 范围尾端仍能正常换算
        assertNotNull(ChineseCalendar.lunarOf(LocalDate.of(2100, 12, 31)))
    }

    @Test
    fun labelsAndGanzhi() {
        assertEquals("初一", ChineseCalendar.dayLabel(1))
        assertEquals("初十", ChineseCalendar.dayLabel(10))
        assertEquals("十五", ChineseCalendar.dayLabel(15))
        assertEquals("二十", ChineseCalendar.dayLabel(20))
        assertEquals("廿一", ChineseCalendar.dayLabel(21))
        assertEquals("廿九", ChineseCalendar.dayLabel(29))
        assertEquals("三十", ChineseCalendar.dayLabel(30))
        assertEquals("甲辰", ChineseCalendar.ganzhiYear(2024))
        assertEquals("乙巳", ChineseCalendar.ganzhiYear(2025))
        assertEquals("庚子", ChineseCalendar.ganzhiYear(1900))
    }
}
