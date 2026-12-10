package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.StoryClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 剧情时钟：第 N 天 + 当天的第几分钟。
 *
 * 这套东西和现实时间无关，只在对话里走。测试重点不是「时钟会不会走」，
 * 而是：该进位的进位、该冻结的冻结、看不出来的时候不要乱走。
 */
class StoryClockTest {

    private val morning = 7 * 60 + 20

    @Test
    fun unknownMinuteFallsBackToDefault() {
        // 老存档没有钟点，一律按 07:20 算，不能因此少一段提示词
        assertEquals(morning, StoryClock.minute(StoryClock.UNKNOWN))
        assertEquals(morning, StoryClock.minute(-99))
        assertEquals(morning, StoryClock.minute(2000))
        assertEquals(0, StoryClock.minute(0))
    }

    @Test
    fun plusKeepsInsideTheSameDay() {
        val (d, m) = StoryClock.plus(3, 9 * 60, 15)
        assertEquals(3, d)
        assertEquals(9 * 60 + 15, m)
    }

    @Test
    fun plusCarriesIntoNextDay() {
        val (d, m) = StoryClock.plus(3, 23 * 60 + 50, 20)
        assertEquals(4, d)
        assertEquals(10, m)
    }

    @Test
    fun plusWholeDayAdvancesExactlyOneDay() {
        val (d, m) = StoryClock.plus(1, morning, StoryClock.DAY_MINUTES)
        assertEquals(2, d)
        assertEquals(morning, m)
    }

    @Test
    fun labelIsSharedByUiAndPrompt() {
        assertEquals("第 3 天 · 21:40 · 夜", StoryClock.label(3, 21 * 60 + 40))
        assertEquals("第 1 天 · 07:20 · 清晨", StoryClock.label(1, StoryClock.UNKNOWN))
        // 顶栏用短格式：320dp 上标题列只剩九十来 dp，带时段会把数值挤没
        assertEquals("第 3 天 21:40", StoryClock.short(3, 21 * 60 + 40))
    }

    @Test
    fun phaseBoundaries() {
        assertEquals("凌晨", StoryClock.phase(0))
        assertEquals("凌晨", StoryClock.phase(4 * 60 + 59))
        assertEquals("清晨", StoryClock.phase(5 * 60))
        assertEquals("上午", StoryClock.phase(8 * 60))
        assertEquals("中午", StoryClock.phase(12 * 60))
        assertEquals("下午", StoryClock.phase(13 * 60))
        assertEquals("黄昏", StoryClock.phase(18 * 60))
        assertEquals("夜", StoryClock.phase(19 * 60))
        assertEquals("深夜", StoryClock.phase(23 * 60))
    }

    @Test
    fun recognizesElapsedTime() {
        assertEquals(15, StoryClock.parseDuration("15 分钟过去了"))
        assertEquals(15, StoryClock.parseDuration("又过了15分钟"))
        assertEquals(30, StoryClock.parseDuration("又过了半个小时，她才开口"))
        assertEquals(60, StoryClock.parseDuration("一小时后，雨停了"))
        assertEquals(45, StoryClock.parseDuration("过了三刻钟"))
        assertEquals(3 * StoryClock.DAY_MINUTES, StoryClock.parseDuration("三天后"))
        assertEquals(120, StoryClock.parseDuration("整整两个小时"))
    }

    @Test
    fun ignoresRemainingLateAndDistance() {
        // 这三种「15 分钟」都不是时间在往前走，误加一次就再也对不上了
        assertNull(StoryClock.parseDuration("还有 15 分钟就到了"))
        assertNull(StoryClock.parseDuration("他迟到了 15 分钟"))
        assertNull(StoryClock.parseDuration("这是 15 分钟的路程"))
        assertNull(StoryClock.parseDuration("她沉默了一会儿"))
        assertNull(StoryClock.parseDuration("再过十分钟吧"))
    }

    @Test
    fun recognizesStatedClock() {
        assertEquals(15 * 60, StoryClock.parseClockMinute("现在是下午三点"))
        assertEquals(20 * 60 + 30, StoryClock.parseClockMinute("已经晚上八点半了"))
        assertEquals(2 * 60, StoryClock.parseClockMinute("凌晨两点"))
        assertEquals(7 * 60 + 15, StoryClock.parseClockMinute("现在是早上七点一刻"))
        assertEquals(20 * 60, StoryClock.parseClockMinute("20:00"))
    }

    @Test
    fun ignoresClockWithoutContext() {
        // 「他三点就走了」说的是过去，不是现在三点
        assertNull(StoryClock.parseClockMinute("他三点就走了"))
        assertNull(StoryClock.parseClockMinute("我昨天十点才睡"))
    }

    @Test
    fun promptCarriesTheClock() {
        val text = Prompt.build(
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
            clockDay = 2,
            clockMinute = 9 * 60 + 5
        )
        assertTrue("提示词必须带第几天与钟点", text.contains("【时间】第 2 天 · 09:05 · 上午"))
        assertTrue("要明确禁止她当成第一天", text.contains("不要把她当成第一天"))
    }

    @Test
    fun promptDefaultsToDayOneMorning() {
        val text = Prompt.build(
            name = "林晚桐",
            desc = "",
            persona = "",
            scenario = "",
            greeting = "",
            example = "",
            state = CharState(),
            worlds = emptyList(),
            memories = emptyList(),
            isGroup = false
        )
        assertTrue(text.contains("【时间】第 1 天 · 07:20 · 清晨"))
    }
}
