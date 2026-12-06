package com.airoleplay.app

import com.airoleplay.app.data.Plan
import com.airoleplay.app.domain.PlanBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 前瞻记忆：把「后天去露营」变成一张带到期日的卡。
 *
 * 抽取是兜底路径（模型给了 plan 就用模型的），所以测试重点在「别把闲聊当日程」：
 * 疑问句、陈述句、假设句、否定句都不该建卡。
 */
class PlanBookTest {

    @Test
    fun extractsTomorrow() {
        val f = PlanBook.extract("明天我们去露营吧")!!
        assertEquals("去露营", f.what)
        assertEquals(1, f.offset)
    }

    @Test
    fun extractsDayAfterTomorrow() {
        val f = PlanBook.extract("后天下午去看电影")!!
        assertEquals("下午去看电影", f.what)
        assertEquals(2, f.offset)
    }

    @Test
    fun extractsNDaysLater() {
        val f = PlanBook.extract("3天后出发去露营")!!
        assertEquals("出发去露营", f.what)
        assertEquals(3, f.offset)
    }

    @Test
    fun extractsNextWeek() {
        // 没有星期概念，「下周六」只能按一周后近似
        val f = PlanBook.extract("下周六来我家吃饭")!!
        assertEquals(7, f.offset)
    }

    @Test
    fun ignoresQuestions() {
        assertNull(PlanBook.extract("明天去哪"))
        assertNull(PlanBook.extract("后天干什么好呢"))
    }

    @Test
    fun ignoresStatements() {
        // 「明天会更好」不是约定
        assertNull(PlanBook.extract("明天会更好"))
        assertNull(PlanBook.extract("明天要下雨"))
    }

    @Test
    fun ignoresHypothetical() {
        assertNull(PlanBook.extract("如果后天去露营的话"))
        assertNull(PlanBook.extract("要是明天他有空"))
    }

    @Test
    fun ignoresCancellation() {
        assertNull(PlanBook.extract("明天不去露营了"))
        assertNull(PlanBook.extract("后天取消吧"))
    }

    @Test
    fun noTimeWordMeansNoPlan() {
        assertNull(PlanBook.extract("我们去露营吧"))
        assertNull(PlanBook.extract("今天好累"))
    }

    @Test
    fun offsetTable() {
        assertEquals(1, PlanBook.offsetOf("明天"))
        assertEquals(2, PlanBook.offsetOf("后天"))
        assertEquals(3, PlanBook.offsetOf("大后天"))
        assertEquals(5, PlanBook.offsetOf("5天后"))
        assertEquals(5, PlanBook.offsetOf("5 天之后"))
        assertNull(PlanBook.offsetOf(" someday "))
    }

    @Test
    fun samePlanIsNotAddedTwice() {
        val p = Plan(id = "p1", text = "去露营", dueDay = 3)
        val again = Plan(id = "p2", text = "去露营", dueDay = 3)
        val near = Plan(id = "p3", text = "去露营", dueDay = 4)

        assertEquals(1, PlanBook.add(listOf(p), again).size)
        // 差一天也算同一件事：模型换个说法不该多一张卡
        assertEquals(1, PlanBook.add(listOf(p), near).size)
    }

    @Test
    fun dueDayStillCountsAsToday() {
        val p = Plan(id = "p", text = "去露营", dueDay = 3)

        val (sameDay, missedSameDay) = PlanBook.tick(listOf(p), 3)
        assertTrue(missedSameDay.isEmpty())
        assertEquals("active", sameDay[0].status)
        assertEquals(1, PlanBook.today(sameDay, 3).size)
    }

    @Test
    fun nextDayDropsMissedPlan() {
        val p = Plan(id = "p", text = "去露营", dueDay = 3)

        val (after, missed) = PlanBook.tick(listOf(p), 4)
        assertEquals(1, missed.size)
        // 过期卡必须摘掉：存档整份 JSON 反复写盘，留着死卡片会越积越长
        assertTrue(after.isEmpty())
        assertTrue(PlanBook.today(after, 4).isEmpty())
    }

    @Test
    fun strongOnlyOncePerDay() {
        val p = Plan(id = "p", text = "去露营", dueDay = 3)

        assertEquals(1, PlanBook.strongToday(listOf(p), 3).size)
        // 当天已经强提过，第二轮降为背景
        assertEquals(0, PlanBook.strongToday(listOf(p.copy(noticedDay = 3)), 3).size)
        assertEquals(1, PlanBook.today(listOf(p.copy(noticedDay = 3)), 3).size)
    }

    @Test
    fun tomorrowListOnlyNextDay() {
        val today = Plan(id = "a", text = "去露营", dueDay = 2)
        val tomorrow = Plan(id = "b", text = "看电影", dueDay = 3)

        val list = PlanBook.tomorrow(listOf(today, tomorrow), 2)
        assertEquals(1, list.size)
        assertEquals("看电影", list[0].text)
    }

    @Test
    fun missedMemoryStaysNeutral() {
        val p = Plan(id = "p", text = "去露营", dueDay = 3)
        val line = PlanBook.missedMemory(p)
        assertNotNull(line)
        assertTrue(line.contains("去露营"))
        // 代码不知道剧情里到底去没去，不能硬写「没去成」
        assertTrue(line.contains("没有再被提起"))
    }
}
