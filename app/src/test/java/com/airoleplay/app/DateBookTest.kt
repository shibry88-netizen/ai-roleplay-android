package com.airoleplay.app

import com.airoleplay.app.data.DateEntry
import com.airoleplay.app.data.LifeConfig
import com.airoleplay.app.data.SaveSlot
import com.airoleplay.app.domain.DateBook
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
 * 日期条目库：用户条目 + 内置节日/节气 + 提示词/月历输出。
 *
 * 重点钉住容易出错的规则：
 *  - 公历 2/29、农历小月三十、闰月不重复过；
 *  - 一次性公历日期与游戏内第 N 天互不串；
 *  - 未来 7 天窗口排序、条数上限与同日合并；
 *  - 超出 1900–2100 时不崩、不瞎显示农历。
 */
class DateBookTest {

    private fun anchorOf(y: Int, m: Int, d: Int): Int = StoryCalendar.epochDay(LocalDate.of(y, m, d))

    private fun yearlySolar(id: String, text: String, month: Int, day: Int, kind: String = DateBook.KIND_BIRTHDAY): DateEntry =
        DateEntry(id = id, text = text, kind = kind, repeat = DateBook.REPEAT_YEARLY_SOLAR, month = month, dayOfMonth = day)

    private fun yearlyLunar(id: String, text: String, month: Int, day: Int, kind: String = DateBook.KIND_BIRTHDAY): DateEntry =
        DateEntry(id = id, text = text, kind = kind, repeat = DateBook.REPEAT_YEARLY_LUNAR, month = month, dayOfMonth = day)

    @Test
    fun builtinFestivalsAndSolarTermsAppearWithoutDuplicates() {
        val anchor = anchorOf(2024, 2, 10)
        val cny = DateBook.occForDay(emptyList(), day = 1, anchorEpochDay = anchor, builtins = true)
        assertTrue(cny.any { it.text == "春节" && it.kind == DateBook.KIND_FESTIVAL && it.builtin && it.major })

        val anchorMid = anchorOf(2024, 9, 17)
        val mid = DateBook.occForDay(emptyList(), 1, anchorMid, true)
        assertTrue(mid.any { it.text == "中秋节" })

        val anchorEve = anchorOf(2025, 1, 28)
        val eve = DateBook.occForDay(emptyList(), 1, anchorEve, true)
        assertTrue("除夕需要按腊月最后一天算", eve.any { it.text == "除夕" })

        val anchorQing = anchorOf(2024, 4, 4)
        val qing = DateBook.occForDay(emptyList(), 1, anchorQing, true)
        assertTrue(qing.any { it.text == "清明" && it.kind == DateBook.KIND_TERM && !it.major })

        val anchorXmas = anchorOf(2024, 12, 25)
        val xmas = DateBook.occForDay(emptyList(), 1, anchorXmas, true)
        assertTrue(xmas.any { it.text == "圣诞节" })
        // 关闭内置后不应出现节日与节气
        assertTrue(DateBook.occForDay(emptyList(), 1, anchorXmas, false).isEmpty())
        // 没有日历起点时内置日期全部不显示
        assertTrue(DateBook.occForDay(emptyList(), 1, null, true).isEmpty())
    }

    @Test
    fun yearlySolarEntryMatchesEveryYearAndClampsFeb29() {
        val e = yearlySolar("b1", "她的生日", 12, 25)
        assertEquals(listOf("b1"), DateBook.occOn(listOf(e), LocalDate.of(2024, 12, 25), 1, false).map { it.key })
        assertEquals(listOf("b1"), DateBook.occOn(listOf(e), LocalDate.of(2025, 12, 25), 1, false).map { it.key })
        assertTrue(DateBook.occOn(listOf(e), LocalDate.of(2025, 12, 26), 1, false).isEmpty())

        val leap = yearlySolar("b2", "闰日生日", 2, 29)
        assertEquals(1, DateBook.occOn(listOf(leap), LocalDate.of(2024, 2, 29), 1, false).size)
        assertEquals("平年按 2 月 28 日", 1, DateBook.occOn(listOf(leap), LocalDate.of(2025, 2, 28), 1, false).size)
        assertTrue(DateBook.occOn(listOf(leap), LocalDate.of(2025, 3, 1), 1, false).isEmpty())
    }

    @Test
    fun yearlyLunarEntryMatchesAndClampsShortMonth() {
        val moon = yearlyLunar("l1", "中秋团圆", 8, 15, DateBook.KIND_ANNIVERSARY)
        assertEquals(listOf("l1"), DateBook.occOn(listOf(moon), LocalDate.of(2024, 9, 17), 1, false).map { it.key })
        assertEquals(listOf("l1"), DateBook.occOn(listOf(moon), LocalDate.of(2025, 10, 6), 1, false).map { it.key })
        assertTrue(DateBook.occOn(listOf(moon), LocalDate.of(2024, 9, 18), 1, false).isEmpty())

        // 2024 腊月只有 29 天：三十按廿九算（正好是除夕）
        val eveBirthday = yearlyLunar("l2", "腊月三十生日", 12, 30)
        assertEquals(listOf("l2"), DateBook.occOn(listOf(eveBirthday), LocalDate.of(2025, 1, 28), 1, false).map { it.key })
        assertTrue(DateBook.occOn(listOf(eveBirthday), LocalDate.of(2025, 1, 29), 1, false).isEmpty())

        // 闰月不重复过：2023 闰二月十五不算二月十五
        val feb15 = yearlyLunar("l3", "二月十五", 2, 15)
        assertTrue(DateBook.occOn(listOf(feb15), LocalDate.of(2023, 4, 5), 1, false).isEmpty())
        assertTrue("2023 普通二月十五应命中", DateBook.occOn(listOf(feb15), LocalDate.of(2023, 3, 6), 1, false).isNotEmpty())
    }

    @Test
    fun onceEntriesWorkWithAndWithoutCalendar() {
        val once = DateEntry(
            id = "o1", text = "第一次见面", kind = DateBook.KIND_ANNIVERSARY,
            repeat = DateBook.REPEAT_ONCE_SOLAR, month = 12, dayOfMonth = 25,
            epochDay = anchorOf(2024, 12, 25)
        )
        val anchor = anchorOf(2024, 12, 24)
        assertTrue(DateBook.occForDay(listOf(once), 1, anchor, false).isEmpty())
        assertTrue(DateBook.occForDay(listOf(once), 2, anchor, false).any { it.key == "o1" })
        // 换一年同一月日不再出现
        assertTrue(DateBook.occForDay(listOf(once), 2, anchorOf(2025, 12, 24), false).isEmpty())
        // 没日历不显示公历一次性条目
        assertTrue(DateBook.occForDay(listOf(once), 2, null, false).isEmpty())

        val dayEntry = DateEntry(
            id = "d1", text = "她的比赛", kind = DateBook.KIND_OTHER,
            repeat = DateBook.REPEAT_ONCE_DAY, gameDay = 5
        )
        assertTrue(DateBook.occForDay(listOf(dayEntry), 4, null, false).isEmpty())
        assertTrue(DateBook.occForDay(listOf(dayEntry), 5, null, false).any { it.key == "d1" })
        assertTrue(DateBook.occForDay(listOf(dayEntry), 5, anchorOf(2024, 1, 1), true).any { it.key == "d1" })
    }

    @Test
    fun priorityPutsCustomBirthdayBeforeFestivalBeforeTerm() {
        val entries = listOf(yearlySolar("b1", "她的生日", 12, 25), yearlySolar("c1", "朋友聚会", 12, 25, DateBook.KIND_OTHER))
        val occs = DateBook.occOn(entries, LocalDate.of(2024, 12, 25), 1, true)
        val kinds = occs.map { it.kind }
        assertEquals(listOf(DateBook.KIND_BIRTHDAY, DateBook.KIND_OTHER, DateBook.KIND_FESTIVAL), kinds.take(3))
        assertEquals("圣诞节", occs.last().text)
        // 春分/节气永远排在最后
        val termDay = DateBook.occOn(entries, LocalDate.of(2024, 12, 21), 1, true)
        assertEquals(DateBook.KIND_TERM, termDay.last().kind)
    }

    @Test
    fun upcomingSortsByDateCombinesSameDayAndRespectsLimit() {
        val anchor = anchorOf(2024, 12, 20) // 周五
        val entries = listOf(
            yearlySolar("b1", "她的生日", 12, 25),
            DateEntry(
                id = "o1", text = "领工资", kind = DateBook.KIND_OTHER,
                repeat = DateBook.REPEAT_ONCE_DAY, gameDay = 3
            ),
            yearlySolar("far", "远处的事", 1, 3, DateBook.KIND_OTHER)
        )
        val lines = DateBook.upcomingLines(entries, day = 1, anchorEpochDay = anchor, builtins = true, window = 7, limit = 5)
        assertTrue(lines.first().contains("【日子】"))
        assertTrue(lines.first().contains("今天及未来 7 天"))
        // 今天没有任何命中 → 第一行是 1 天后冬至
        assertTrue(lines.joinToString("|"), lines[1].contains("明天（12月21日 周六"))
        assertTrue(lines[1].contains("[节气] 冬至"))
        assertTrue(lines[2].contains("2天后（12月22日 周日"))
        assertTrue(lines[2].contains("[其他] 领工资"))
        assertTrue(lines[3].contains("4天后（12月24日 周二"))
        assertTrue(lines[3].contains("平安夜"))
        // 同一天合并：生日排前，圣诞节在后
        assertTrue(lines[4].contains("5天后（12月25日 周三"))
        val idxBirth = lines[4].indexOf("她的生日")
        val idxXmas = lines[4].indexOf("圣诞节")
        assertTrue(idxBirth in 1 until idxXmas)
        assertFalse(lines.joinToString("\n").contains("远处的事"))
        assertNull(DateBook.upcoming(entries, 1, anchor, true, window = 7, limit = 5)
            .firstOrNull { it.occ.text == "远处的事" })

        // limit 生效：6 条只能留 5 条
        val many = entries + DateEntry(
            id = "o2", text = "周三会议", kind = DateBook.KIND_OTHER,
            repeat = DateBook.REPEAT_ONCE_DAY, gameDay = 4
        )
        val limited = DateBook.upcoming(many, 1, anchor, true, window = 7, limit = 5)
        assertEquals(5, limited.size)
        // 同一天里生日排在圣诞节前，超出上限时先裁掉次要的圣诞节
        assertTrue(limited.any { it.occ.text == "她的生日" })
        assertFalse(limited.any { it.occ.text == "圣诞节" })
    }

    @Test
    fun upcomingWorksWithoutCalendarForDayEntriesOnly() {
        val entries = listOf(
            yearlySolar("b1", "她的生日", 12, 25),
            DateEntry(id = "d1", text = "她的比赛", kind = DateBook.KIND_ANNIVERSARY, repeat = DateBook.REPEAT_ONCE_DAY, gameDay = 4)
        )
        val lines = DateBook.upcomingLines(entries, day = 2, anchorEpochDay = null, builtins = true)
        assertEquals(3, lines.size) // 标题 + 一行命中 + 使用说明
        assertTrue(lines[1].contains("2天后（第 4 天）"))
        assertTrue(lines[1].contains("[纪念日] 她的比赛"))
        assertFalse(lines.joinToString().contains("她的生日"))
    }

    @Test
    fun marksInMonthCoversBuiltinsLunarCustomAndDayEntries() {
        val anchor = anchorOf(2024, 12, 1)
        val entries = listOf(
            yearlySolar("b1", "她的生日", 12, 25),
            DateEntry(id = "d1", text = "发薪日", kind = DateBook.KIND_OTHER, repeat = DateBook.REPEAT_ONCE_DAY, gameDay = 10),
            yearlyLunar("l1", "腊八", 12, 8)
        )
        val marks = DateBook.marksInMonth(entries, 2024, 12, anchor, builtins = true)
        assertTrue(marks.containsKey(LocalDate.of(2024, 12, 10)))
        assertTrue(marks.containsKey(LocalDate.of(2024, 12, 21)))
        assertTrue(marks.containsKey(LocalDate.of(2024, 12, 24)))
        assertTrue(marks.containsKey(LocalDate.of(2024, 12, 25)))
        assertTrue(marks.keys.all { it.monthValue == 12 && it.year == 2024 })
        val xmas = marks.getValue(LocalDate.of(2024, 12, 25))
        assertTrue(xmas.any { it.text == "她的生日" && !it.builtin })
        assertTrue(xmas.any { it.text == "圣诞节" && it.builtin })
        // 2025 年 1 月应出现 2024 农历腊月初八（2025-01-07）与元旦
        val jan = DateBook.marksInMonth(entries, 2025, 1, anchor, builtins = true)
        assertTrue(jan.getValue(LocalDate.of(2025, 1, 7)).any { it.text == "腊八" })
        assertTrue(jan.getValue(LocalDate.of(2025, 1, 1)).any { it.text == "元旦" })
        // 关闭内置只剩用户条目
        val noBuiltin = DateBook.marksInMonth(entries, 2024, 12, anchor, builtins = false)
        assertFalse(noBuiltin.containsKey(LocalDate.of(2024, 12, 21)))
        assertTrue(noBuiltin.containsKey(LocalDate.of(2024, 12, 25)))
        // 没日历无法投影公历
        assertTrue(DateBook.marksInMonth(entries, 2024, 12, null, true).isEmpty())
    }

    @Test
    fun specialAgendaSkipsTermsAndMinorDays() {
        val entries = listOf(yearlySolar("b1", "她的生日", 12, 25, DateBook.KIND_BIRTHDAY))
        val xmas = DateBook.specialAgenda(entries, 1, anchorOf(2024, 12, 25), true)
        assertTrue(xmas.any { it.text == "她的生日" })
        assertTrue(xmas.any { it.text == "圣诞节" })
        // 冬至只是节气，不替换日程
        assertTrue(DateBook.specialAgenda(entries, 1, anchorOf(2024, 12, 21), true).isEmpty())
        // 植树节属于非主要节日
        assertTrue(DateBook.specialAgenda(entries, 1, anchorOf(2024, 3, 12), true).isEmpty())
        // 情人节是主要节日
        assertTrue(DateBook.specialAgenda(emptyList(), 1, anchorOf(2024, 2, 14), true).any { it.text == "情人节" })
        // 用户自己的「其他」条目也算重要的日子
        val custom = listOf(yearlySolar("c1", "搬新家", 6, 1, DateBook.KIND_OTHER))
        assertTrue(DateBook.specialAgenda(custom, 1, anchorOf(2024, 6, 1), true).any { it.text == "搬新家" })
    }

    @Test
    fun sanitizeRejectsInvalidInputsAndNormalizes() {
        assertNull(DateBook.sanitize("", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_YEARLY_SOLAR, 1, 1, null, 0))
        assertNull(DateBook.sanitize("i", "   ", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_YEARLY_SOLAR, 1, 1, null, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_YEARLY_SOLAR, 13, 1, null, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_YEARLY_SOLAR, 2, 30, null, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_YEARLY_LUNAR, 12, 31, null, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_ONCE_SOLAR, 1, 1, null, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_ONCE_SOLAR, 1, 1, Int.MAX_VALUE, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, DateBook.REPEAT_ONCE_DAY, 1, 1, null, 0))
        assertNull(DateBook.sanitize("i", "生日", DateBook.KIND_BIRTHDAY, "unknown", 1, 1, null, 0))

        val ok = DateBook.sanitize(
            "i", "  " + "她的生日".padEnd(4) + "  ", "奇怪类型", DateBook.REPEAT_YEARLY_SOLAR, 2, 29, null, 0, 123L
        )
        assertNotNull(ok)
        assertEquals("她的生日", ok!!.text)
        assertEquals(DateBook.KIND_OTHER, ok.kind)
        assertEquals(123L, ok.createdAt)
        assertEquals("每年 2月29日", DateBook.metaLabel(ok))

        val long = DateBook.sanitize("i2", "字".repeat(60), DateBook.KIND_OTHER, DateBook.REPEAT_YEARLY_LUNAR, 8, 15, null, 0)
        assertEquals(30, long!!.text.length)
        assertEquals("每年农历 八月十五", DateBook.metaLabel(long))

        val once = DateBook.sanitize(
            "i3", "见面", DateBook.KIND_ANNIVERSARY, DateBook.REPEAT_ONCE_SOLAR, 0, 0,
            anchorOf(2024, 12, 25), 0
        )!!
        assertEquals(12, once.month)
        assertEquals(25, once.dayOfMonth)
        assertEquals("仅此一次", DateBook.metaLabel(once))

        val day = DateBook.sanitize("i4", "比赛", DateBook.KIND_OTHER, DateBook.REPEAT_ONCE_DAY, 1, 1, null, 8)!!
        assertEquals("第 8 天", DateBook.metaLabel(day))
        assertEquals("每年公历", DateBook.repeatLabel(DateBook.REPEAT_YEARLY_SOLAR))
    }

    @Test
    fun entryModelSerializesAndOldSaveDecodesWithDefaults() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val entry = DateEntry(
            id = "e1", text = "她的生日", kind = DateBook.KIND_BIRTHDAY,
            repeat = DateBook.REPEAT_YEARLY_LUNAR, month = 8, dayOfMonth = 15, createdAt = 5L
        )
        val round = json.decodeFromString(DateEntry.serializer(), json.encodeToString(DateEntry.serializer(), entry))
        assertEquals(entry, round)

        // 3.50.0 之前的存档没有 dateEntries 字段，应默认空列表
        val oldSave = json.decodeFromString(SaveSlot.serializer(), """{"id":"s1","ownerId":"c1"}""")
        assertTrue(oldSave.dateEntries.isEmpty())
        // 3.51 之前的生活配置没有 dateBookEnabled，默认开启
        val oldCfg = json.decodeFromString(LifeConfig.serializer(), """{"incidentsEnabled":false,"agendaEnabled":true}""")
        assertTrue(oldCfg.dateBookEnabled)
    }
}
