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

    /** 时间不许回拨：模型在 21:40 的剧情里写「现在是下午三点」，不能真拨回去。 */
    @Test
    fun clockNeverGoesBackward() {
        // 同一天往回
        assertEquals(3 to (21 * 60 + 40), StoryClock.forwardOnly(3, 21 * 60 + 40, 3, 15 * 60))
        // 跨天往回（说第 2 天 08:00，但现在是第 3 天）
        assertEquals(3 to (21 * 60 + 40), StoryClock.forwardOnly(3, 21 * 60 + 40, 2, 8 * 60))
        // 往前走照常
        assertEquals(3 to (22 * 60), StoryClock.forwardOnly(3, 21 * 60 + 40, 3, 22 * 60))
        assertEquals(4 to (8 * 60), StoryClock.forwardOnly(3, 21 * 60 + 40, 4, 8 * 60))
        // 原地不动也算合法
        assertEquals(3 to (21 * 60 + 40), StoryClock.forwardOnly(3, 21 * 60 + 40, 3, 21 * 60 + 40))
    }

    /**
     * 钟点说死了就不再叠加流逝量。
     *
     * 3.32.0 的真实现象：玩家说「晚上六点」= 18:00，模型台词里一句
     * 「十八个小时过去了」，时间被推到第二天 12:00。玩家说钟点的意思是
     * 「现在就是六点」，不是「六点之后再过多久」。
     */
    @Test
    fun statedClockBeatsAdvance() {
        // 玩家说「晚上六点」，台词里又有「十八个小时过去了」→ 就是 18:00
        assertEquals(1 to (18 * 60), StoryClock.resolveStated(1, 7 * 60 + 20, 18 * 60, 18 * 60))
        // 玩家说「晚上六点」，模型给了 t=60 → 还是 18:00
        assertEquals(1 to (18 * 60), StoryClock.resolveStated(1, 7 * 60 + 20, 18 * 60, 60))
        // 没说钟点，只有流逝量 → 正常累加
        assertEquals(1 to (8 * 60 + 20), StoryClock.resolveStated(1, 7 * 60 + 20, null, 60))
        // 两者都没有 → 时间不动
        assertEquals(1 to (7 * 60 + 20), StoryClock.resolveStated(1, 7 * 60 + 20, null, null))
        assertEquals(1 to (7 * 60 + 20), StoryClock.resolveStated(1, 7 * 60 + 20, null, 0))
        // 流逝量跨零点照常进位
        assertEquals(2 to (1 * 60 + 20), StoryClock.resolveStated(1, 23 * 60 + 20, null, 120))
    }

    /** 玩家说的钟点要能解析出来：句首带时段词的不该因为缺定调词被丢掉。 */
    @Test
    fun playerClockPhrasesParse() {
        assertEquals(18 * 60, StoryClock.parseClockMinute("晚上六点"))
        assertEquals(18 * 60 + 30, StoryClock.parseClockMinute("晚上六点半"))
        assertEquals(15 * 60, StoryClock.parseClockMinute("现在是下午三点"))
        assertEquals(20 * 60, StoryClock.parseClockMinute("20:00"))
    }

    /**
     * 3.37.0 的真 bug：「整整一天」被当成流逝量。
     *
     * 第 146 条消息里 AI 说「还陪我看了整整一天的电影」——这是回顾今天做了什么，
     * 不是「又过了一天」。旧正则把「整整」当成独立前缀匹配，时间当场 +1440 分钟，
     * 玩家看完一场电影就从第 2 天跳到第 3 天。
     */
    @Test
    fun quantityWordsAreNotElapsed() {
        assertNull("「整整一天」不是流逝", StoryClock.parseDuration("还陪我看了整整一天的电影。"))
        assertNull(StoryClock.parseDuration("整整一天"))
        assertNull(StoryClock.parseDuration("足足三天"))
        // 但「过了整整一天」确实是流逝
        assertEquals(1440, StoryClock.parseDuration("过了整整一天。"))
        assertEquals(120, StoryClock.parseDuration("又过了整整两小时。"))
    }

    /**
     * 模型台词里不认「天」：一句「三天后」能把存档甩出去三天，而玩家没这个意图。
     * 日期推进权归玩家 —— 玩家自己说「三天后」走完整解析，不受这条限制。
     */
    @Test
    fun modelLinesCannotAdvanceDays() {
        // 模型台词：不认天
        assertNull(StoryClock.parseDuration("三天后，他终于回来了。", allowDays = false))
        assertNull(StoryClock.parseDuration("两天后就是她的生日。", allowDays = false))
        // 模型台词：分钟/小时照常，但封顶 12 小时
        assertEquals(180, StoryClock.parseDuration("三小时后。", allowDays = false, capMinutes = 720))
        assertEquals(720, StoryClock.parseDuration("二十小时后。", allowDays = false, capMinutes = 720))
        // 玩家的话：天照认
        assertEquals(4320, StoryClock.parseDuration("三天后"))
        assertEquals(4320, StoryClock.parseDuration("过了三天"))
    }

    /** 模型给的 t 单轮封顶 12 小时：一句「一周后」不该把存档甩到第 8 天。 */
    @Test
    fun modelStepIsCapped() {
        assertEquals(12 * 60, StoryClock.MAX_MODEL_STEP_MINUTES)
        assertTrue("总封顶要远大于单轮封顶", StoryClock.MAX_ADVANCE_MINUTES > StoryClock.MAX_MODEL_STEP_MINUTES)
    }

    /** 提示词必须写清「不许回拨」「别写大数」，否则模型还是会乱给。 */
    @Test
    fun promptForbidsTimeJumps() {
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
            clockDay = 3,
            clockMinute = 21 * 60 + 40
        )
        assertTrue("要写明时间只能往前走", text.contains("时间只能往前走"))
        assertTrue("要写明台词里的钟点不改变现在", text.contains("台词里提到别的钟点不会改变现在几点"))
        assertTrue("要写明 t 的单轮上限", text.contains("单轮最多认 12 小时"))
        assertTrue("要写明 at 不能写过去", text.contains("at 只能写比现在更晚的钟点"))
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
