package com.airoleplay.app

import com.airoleplay.app.data.AgendaItem
import com.airoleplay.app.data.DateEntry
import com.airoleplay.app.domain.AgendaBook
import com.airoleplay.app.domain.DateBook
import com.airoleplay.app.domain.StoryCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 角色自己的日程。
 *
 * 生成必须是确定性的（同一存档同一角色同一天永远同一份安排，不调模型），
 * 且增删、窗口滚动、周末/工作日都要守住：
 *  - 工作日 1 件、周末 2 件；
 *  - 窗口外跳转重新铺 14 天时保留手动项、清掉旧自动项；
 *  - 用户删掉的自动项不会被补回来；
 *  - 提示词强提示只在当天第一轮出现。
 */
class AgendaBookTest {

    private val anchor = StoryCalendar.epochDay(LocalDate.of(2024, 12, 21)) // 周六

    @Test
    fun themeFollowsCharacterText() {
        assertEquals(AgendaBook.Theme.STUDENT, AgendaBook.themeOf("大学生，住宿舍，每天去教室上课，参加社团"))
        assertEquals(AgendaBook.Theme.OFFICE, AgendaBook.themeOf("公司里的秘书，总在加班，老板很严格"))
        assertEquals(AgendaBook.Theme.FANTASY, AgendaBook.themeOf("修仙宗门弟子，练剑，替师门跑腿"))
        assertEquals(AgendaBook.Theme.ARTIST, AgendaBook.themeOf("独立画师，接插画稿，偶尔写剧本"))
        assertEquals(AgendaBook.Theme.CAREGIVER, AgendaBook.themeOf("医院急诊科护士，经常值班查房"))
        assertEquals(AgendaBook.Theme.DAILY, AgendaBook.themeOf(""))
        assertEquals(AgendaBook.Theme.DAILY, AgendaBook.themeOf("一个普通的、没有特定职业的人"))
    }

    @Test
    fun weekdayUsesCalendarWhenPresentOtherwiseCyclesFromMonday() {
        assertEquals(1, AgendaBook.weekdayOf(1, null))
        assertEquals(7, AgendaBook.weekdayOf(7, null))
        assertEquals(1, AgendaBook.weekdayOf(8, null))
        // 2024-12-21 是周六
        assertEquals(6, AgendaBook.weekdayOf(1, anchor))
        assertEquals(7, AgendaBook.weekdayOf(2, anchor))
        assertEquals(1, AgendaBook.weekdayOf(3, anchor))
    }

    @Test
    fun generatedAgendaIsDeterministicAndCountsByWeekday() {
        val a = AgendaBook.generatedFor("save:c1", AgendaBook.Theme.STUDENT, day = 3, anchorEpochDay = anchor)
        val b = AgendaBook.generatedFor("save:c1", AgendaBook.Theme.STUDENT, day = 3, anchorEpochDay = anchor)
        assertEquals(a, b)
        // 周一 1 件
        assertEquals(1, a.size)
        assertEquals("ag_3_0", a[0].id)
        assertEquals(3, a[0].day)
        assertFalse(a[0].manual)
        assertTrue(a[0].period in setOf("上午", "下午", "晚上"))

        // 周六 2 件且内容不重复
        val weekend = AgendaBook.generatedFor("save:c1", AgendaBook.Theme.STUDENT, day = 1, anchorEpochDay = anchor)
        assertEquals(2, weekend.size)
        assertEquals(2, weekend.map { it.text }.distinct().size)
        assertEquals("ag_1_0", weekend[0].id)
        assertEquals("ag_1_1", weekend[1].id)
        weekend.forEach { assertFalse(it.manual) }
    }

    @Test
    fun ensureFillsFullWindowFromScratch() {
        val r = AgendaBook.ensure(
            items = emptyList(),
            from = 0,
            through = 0,
            seed = "s1",
            theme = AgendaBook.Theme.OFFICE,
            day = 1,
            anchorEpochDay = anchor
        )
        assertEquals(1, r.from)
        assertEquals(AgendaBook.WINDOW, r.through)
        for (d in 1..AgendaBook.WINDOW) {
            assertTrue("第 $d 天应有日程", AgendaBook.today(r.items, d).isNotEmpty())
        }
        // 窗口外没有残留
        assertTrue(r.items.all { it.day in 1..AgendaBook.WINDOW })
        assertTrue(r.items.none { it.manual })
    }

    @Test
    fun ensureExtendsTailWithoutRegeneratingExistingDays() {
        val first = AgendaBook.ensure(
            items = emptyList(), from = 0, through = 0, seed = "s1",
            theme = AgendaBook.Theme.STUDENT, day = 1, anchorEpochDay = anchor
        )
        // 往前走到第 5 天：窗口 1..14 还在，但尾部要到 5+13=18
        val second = AgendaBook.ensure(
            items = first.items, from = first.from, through = first.through, seed = "s1",
            theme = AgendaBook.Theme.STUDENT, day = 5, anchorEpochDay = anchor
        )
        assertEquals(4, second.from)
        assertEquals(18, second.through)
        // 原有窗口内的日期内容保持不变（只清掉早于昨天的旧日程）
        assertEquals(AgendaBook.today(first.items, 5), AgendaBook.today(second.items, 5))
        // 覆盖区间内每天都有安排（不存在「from 说覆盖实际缺天」）
        for (d in second.from..second.through) assertTrue(AgendaBook.today(second.items, d).isNotEmpty())
        // 新日期已补齐
        for (d in 15..18) assertTrue(AgendaBook.today(second.items, d).isNotEmpty())

        // 再往后走到第 15 天，然后跳回第 10 天：应当重新铺满 10..23
        val third = AgendaBook.ensure(
            items = second.items, from = second.from, through = second.through, seed = "s1",
            theme = AgendaBook.Theme.STUDENT, day = 15, anchorEpochDay = anchor
        )
        assertEquals(14, third.from)
        assertEquals(28, third.through)
        for (d in third.from..third.through) assertTrue(AgendaBook.today(third.items, d).isNotEmpty())
        val back = AgendaBook.ensure(
            items = third.items, from = third.from, through = third.through, seed = "s1",
            theme = AgendaBook.Theme.STUDENT, day = 10, anchorEpochDay = anchor
        )
        assertEquals(10, back.from)
        assertEquals(23, back.through)
        for (d in back.from..back.through) assertTrue(AgendaBook.today(back.items, d).isNotEmpty())
    }

    @Test
    fun ensureSkipsAheadAndKeepsManualItems() {
        val first = AgendaBook.ensure(
            items = emptyList(), from = 0, through = 0, seed = "s1",
            theme = AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = anchor
        )
        val manual = AgendaItem(id = "m1", text = "去看牙医", day = 25, period = "上午", manual = true, createdAt = 1L)
        val oldManual = AgendaItem(id = "m0", text = "老事项", day = 2, period = "全天", manual = true, createdAt = 1L)
        val withManual = AgendaBook.addManual(first.items, manual).let { AgendaBook.addManual(it, oldManual) }

        // 跳到第 20 天：超出原窗口 1..14
        val jumped = AgendaBook.ensure(
            items = withManual, from = first.from, through = first.through, seed = "s1",
            theme = AgendaBook.Theme.DAILY, day = 20, anchorEpochDay = anchor
        )
        assertEquals(20, jumped.from)
        assertEquals(20 + AgendaBook.WINDOW - 1, jumped.through)
        // 手动项保留（窗口前的旧手动项允许被清掉，窗口内的必须还在）
        assertTrue(jumped.items.any { it.id == "m1" })
        // 旧窗口的自动项被清掉
        assertTrue(jumped.items.none { !it.manual && it.day < 19 })
        // 新窗口每天都有安排
        for (d in 20..jumped.through) assertTrue(AgendaBook.today(jumped.items, d).isNotEmpty())
    }

    @Test
    fun deletedAutoItemStaysDeleted() {
        val first = AgendaBook.ensure(
            items = emptyList(), from = 0, through = 0, seed = "s1",
            theme = AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = anchor
        )
        val day3 = AgendaBook.today(first.items, 3)
        assertTrue(day3.isNotEmpty())
        val deleted = day3.fold(first.items) { acc, item -> AgendaBook.remove(acc, item.id) }
        assertTrue(AgendaBook.today(deleted, 3).isEmpty())

        // 再次 ensure（仍在窗口内）不应把删掉的自动项补回来
        val after = AgendaBook.ensure(
            items = deleted, from = first.from, through = first.through, seed = "s1",
            theme = AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = anchor
        )
        assertTrue(AgendaBook.today(after.items, 3).isEmpty())
    }

    @Test
    fun todayAndTomorrowAreSortedByPeriod() {
        val items = listOf(
            AgendaItem(id = "1", text = "看一会儿书", day = 1, period = "晚上"),
            AgendaItem(id = "2", text = "去上早课", day = 1, period = "上午"),
            AgendaItem(id = "3", text = "去图书馆还书", day = 1, period = "下午"),
            AgendaItem(id = "4", text = "去公园走走", day = 2, period = "下午")
        )
        assertEquals(listOf("2", "3", "1"), AgendaBook.today(items, 1).map { it.id })
        assertEquals(listOf("4"), AgendaBook.tomorrow(items, 1).map { it.id })
        assertEquals(listOf("2", "3", "1"), AgendaBook.sorted(items.filter { it.day == 1 }).map { it.id })
    }

    @Test
    fun lineFormatsPeriodAndAllDay() {
        assertEquals("下午 去图书馆还书", AgendaBook.line(AgendaItem("1", "去图书馆还书", 1, "下午")))
        assertEquals("去图书馆还书", AgendaBook.line(AgendaItem("1", "去图书馆还书", 1, AgendaBook.PERIOD_ALL)))
        assertEquals("去图书馆还书", AgendaBook.line(AgendaItem("1", "去图书馆还书", 1, "  ")))
        assertEquals("去图书馆还书", AgendaBook.line(AgendaItem("1", "  去图书馆还书  ", 1, "全天")))
    }

    @Test
    fun promptLinesStrongOnlyOnFirstTurnAndRespectsOwner() {
        val today = listOf(AgendaItem("1", "去图书馆还书", 1, "下午"))
        val tomorrow = listOf(AgendaItem("2", "和朋友出去逛一圈", 2, "上午"))
        assertTrue(AgendaBook.promptLines(emptyList(), emptyList(), true, "林晚桐").isEmpty())

        val strong = AgendaBook.promptLines(today, tomorrow, strong = true, owner = "林晚桐")
        assertTrue(strong.first().contains("【她自己的事】"))
        assertTrue(strong.first().contains("林晚桐 自己的生活安排"))
        assertTrue(strong.any { it.contains("今天：下午 去图书馆还书") })
        assertTrue(strong.any { it.contains("明天：上午 和朋友出去逛一圈") })
        assertTrue(strong.any { it.contains("主动") })

        val weak = AgendaBook.promptLines(today, tomorrow, strong = false, owner = "")
        assertTrue(weak.first().contains("她自己的生活安排"))
        assertTrue(weak.any { it.contains("不要每轮重复") })
        assertTrue(weak.none { it.contains("主动地提起") })
    }

    @Test
    fun specialDaysReplaceGenericAgendaAndTermsDoNot() {
        val birthday = DateEntry(
            id = "b1", text = "她的生日", kind = DateBook.KIND_BIRTHDAY,
            repeat = DateBook.REPEAT_YEARLY_SOLAR, month = 12, dayOfMonth = 21
        )
        // 2024-12-21 是周六（原本周末 2 件）：生日当天替换成 1 条全天安排
        val withBirthday = AgendaBook.generatedFor(
            "s1", AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = anchor,
            entries = listOf(birthday), builtins = true
        )
        assertEquals(1, withBirthday.size)
        assertEquals("ag_sp_1_0", withBirthday[0].id)
        assertEquals(AgendaBook.PERIOD_ALL, withBirthday[0].period)
        assertTrue(withBirthday[0].text.contains("她的生日"))
        assertFalse(withBirthday[0].manual)

        // 同一天只有「冬至」节气（非主要节日）：不替换普通周末日程
        val termOnly = AgendaBook.generatedFor(
            "s1", AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = anchor,
            entries = emptyList(), builtins = true
        )
        assertEquals(2, termOnly.size)
        assertTrue(termOnly.none { it.id.startsWith("ag_sp_") })

        // 平安夜（day 4，2024-12-24 周二）是主要节日：替换工作日那 1 条
        val xmasEve = AgendaBook.generatedFor(
            "s1", AgendaBook.Theme.DAILY, day = 4, anchorEpochDay = anchor,
            entries = emptyList(), builtins = true
        )
        assertEquals(1, xmasEve.size)
        assertTrue(xmasEve[0].text.contains("平安夜"))
        // 关闭内置节日后恢复普通日程
        val noBuiltins = AgendaBook.generatedFor(
            "s1", AgendaBook.Theme.DAILY, day = 4, anchorEpochDay = anchor,
            entries = emptyList(), builtins = false
        )
        assertTrue(noBuiltins.none { it.text.contains("平安夜") })

        // ensure 会把条目传进窗口里的每一天
        val ens = AgendaBook.ensure(
            emptyList(), 0, 0, "s1", AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = anchor,
            entries = listOf(birthday), builtins = true
        )
        val d1 = AgendaBook.today(ens.items, 1)
        assertEquals(1, d1.size)
        assertTrue(d1[0].text.contains("她的生日"))
        // 没有日历起点时不替换（无法判断日期）
        val noCal = AgendaBook.generatedFor(
            "s1", AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = null,
            entries = listOf(birthday), builtins = true
        )
        assertTrue(noCal.none { it.id.startsWith("ag_sp_") })
    }

    @Test
    fun manualAddAndRemove() {
        val base = AgendaBook.ensure(
            items = emptyList(), from = 0, through = 0, seed = "s1",
            theme = AgendaBook.Theme.DAILY, day = 1, anchorEpochDay = null
        ).items
        val item = AgendaItem(id = "m1", text = "去看牙医", day = 1, period = "上午", manual = true, createdAt = 2L)
        val added = AgendaBook.addManual(base, item)
        assertTrue(added.any { it.id == "m1" })
        // 排序后上午的手动项排在最前
        assertEquals("m1", AgendaBook.today(added, 1).first().id)
        val removed = AgendaBook.remove(added, "m1")
        assertFalse(removed.any { it.id == "m1" })
    }
}
