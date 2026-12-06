package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.domain.DaySkip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跨日结算：剧情走到「第二天 / 次日」，羞耻度减半。
 *
 * 这套判定认字面词，所以测试重点不是「语义对不对」，而是：
 *  - 该认的认（含玩家消息与角色回复两处）；
 *  - 「明天」不能认（还没到）；
 *  - 假设句不能认（「如果第二天他没来」只是设想）。
 */
class DaySkipTest {

    @Test
    fun recognizesNextDayWords() {
        assertTrue(DaySkip.hit("第二天早上，我在厨房煎蛋"))
        assertTrue(DaySkip.hit("次日清晨，雨停了"))
        assertTrue(DaySkip.hit("翌日，她照常来店里"))
        assertTrue(DaySkip.hit("隔天他再来时，门没锁"))
        assertTrue(DaySkip.hit("转天就是周末"))
        assertTrue(DaySkip.hit("下一天她没出现"))
        assertTrue(DaySkip.hit("一夜过去，窗外的雪积了厚厚一层"))
        assertTrue(DaySkip.hit("一觉醒来，枕边空了"))
    }

    @Test
    fun ignoresTomorrow() {
        // 「明天」是还没发生，不构成时间推进
        assertFalse(DaySkip.hit("明天见"))
        assertFalse(DaySkip.hit("明天早上我去接你"))
    }

    @Test
    fun ignoresHypothetical() {
        assertFalse(DaySkip.hit("如果第二天他没来，你会怎么办"))
        assertFalse(DaySkip.hit("要是次日下雨，我们就改期"))
        assertFalse(DaySkip.hit("万一隔天被发现呢"))
    }

    @Test
    fun ignoresLookingBack() {
        // 回头看不是时间在往前走：这些都是「回忆」，不能触发减半
        assertFalse(DaySkip.hit("我想起第二天的事"))
        assertFalse(DaySkip.hit("她回忆起次日的雨"))
        assertFalse(DaySkip.hit("我记得第二天他穿了白衬衫"))
        assertFalse(DaySkip.hit("他梦见了第二天的清晨"))
        assertFalse(DaySkip.hit("后来她提起隔天那场雨"))
    }

    @Test
    fun commaSeparatedAdvanceStillHits() {
        // 回溯词在前一个分句，逗号之后是真的推进——这是用户明确要求保留的情形
        assertTrue(DaySkip.hit("我们在海边坐到很晚，然后到了第二天"))
        assertTrue(DaySkip.hit("她想起他，第二天还是去了车站"))
        // 「等到」不是假设：「等到第二天他终于来了」是叙述真的到了第二天
        assertTrue(DaySkip.hit("等到第二天，他终于来了"))
        assertTrue(DaySkip.hit("直到第二天早上，雨才停"))
    }

    @Test
    fun narrativeTwistIsNotRecall() {
        // 「没想到第二天」是转折，不是回忆
        assertTrue(DaySkip.hit("他也没想到第二天会下雪"))
    }

    @Test
    fun hedgeFarAwayDoesNotBlock() {
        // 假设词在窗口外，就不是同一个分句了，仍要结算
        val text = "如果当初没有那场雨，我们也不会认识吧，后来第二天她就走了"
        assertTrue(DaySkip.hit(text))
    }

    @Test
    fun blankInputIsNotAHit() {
        assertFalse(DaySkip.hit(""))
        assertFalse(DaySkip.hit("   "))
        assertFalse(DaySkip.hit("今晚一起吃饭吧"))
    }

    @Test
    fun anyTextHits() {
        // 玩家没提，但角色回复里写了「第二天」——时间照样推进了
        assertTrue(DaySkip.hit("我回来了", "第二天，她站在门口等"))
        assertFalse(DaySkip.hit("我回来了", "她站在门口等"))
    }

    @Test
    fun adjacentRoundDoesNotSettleTwice() {
        // 第 5 轮刚结算过，第 6 轮又复述「第二天早上」，不能再来一次
        assertFalse(DaySkip.shouldSettle(6, 5))
        assertFalse(DaySkip.shouldSettle(5, 5))
        // 隔了一轮之后再提，算新的推进
        assertTrue(DaySkip.shouldSettle(7, 5))
        // 从没结算过
        assertTrue(DaySkip.shouldSettle(1, null))
    }

    @Test
    fun clearedChatCanSettleAgain() {
        // 清空对话后轮次退回 0，差值变负，不能因此永久卡死
        assertTrue(DaySkip.shouldSettle(0, 20))
        assertTrue(DaySkip.shouldSettle(1, 20))
    }

    @Test
    fun halvesShameAndReportsChange() {
        val (state, change) = DaySkip.settle(CharState(shame = 40))

        assertEquals(20, state.shame)
        assertEquals(-20, change)
    }

    @Test
    fun oddValueRoundsDown() {
        val (state, change) = DaySkip.settle(CharState(shame = 41))

        assertEquals(20, state.shame)
        assertEquals(-21, change)
    }

    @Test
    fun lowValueDoesNotGoNegative() {
        val (one, changeOne) = DaySkip.settle(CharState(shame = 1))
        assertEquals(0, one.shame)
        assertEquals(-1, changeOne)

        val (zero, changeZero) = DaySkip.settle(CharState(shame = 0))
        assertEquals(0, zero.shame)
        assertEquals(0, changeZero)
    }

    @Test
    fun otherFieldsUntouched() {
        val before = CharState(m = 72, d = 33, de = 18, shame = 66, scene = "旧书店", thought = "别看他")
        val (after, _) = DaySkip.settle(before)

        assertEquals(72, after.m)
        assertEquals(33, after.d)
        assertEquals(18, after.de)
        assertEquals("旧书店", after.scene)
        assertEquals("别看他", after.thought)
        assertEquals(33, after.shame)
    }
}
