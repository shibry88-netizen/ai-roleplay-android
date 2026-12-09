package com.airoleplay.app

import com.airoleplay.app.ui.BACK_STALL_MS
import com.airoleplay.app.ui.BackSwipeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「滑到一半卡住」的三条来路。
 *
 * 截图里的状态是进度停在约 0.96、底下那层纸还在——不是动画慢，是没人把进度收回去。
 * 这里钉住收尾规则：系统把事件流丢在半路时要看门狗兜住，手势被取消时要能弹回，
 * 进度回 0 之后下一次手势还得能重新跟手。
 *
 * 纯逻辑，不起 Compose：手势事件在 Robolectric 里喂不进去，但收尾规则是普通类。
 */
class BackStallTest {

    @Test
    fun stallIsDetectedWhenSystemDropsTheGesture() {
        val s = BackSwipeState()
        s.begin()
        s.onProgress(0.96f, live = true, now = 1_000)

        // 手指还在动：刚来过事件，不算卡住
        assertFalse(s.stalled(1_100))
        assertFalse(s.stalled(1_000 + BACK_STALL_MS - 1))

        // 既不完成也不取消，事件流就这么挂着——这就是截图里的状态
        assertTrue(s.stalled(1_000 + BACK_STALL_MS))
    }

    @Test
    fun stallIsNotReportedWhenNothingIsInFlight() {
        val s = BackSwipeState()
        // 进度停着，但没有手势在收事件：那是兜底回弹该管的事，不是看门狗
        s.progress.floatValue = 0.5f
        assertFalse(s.stalled(999_999))
    }

    @Test
    fun stallIsNotReportedBeforeFirstEvent() {
        val s = BackSwipeState()
        s.begin()
        // 手势刚开始、还没收到任何事件：lastEventAt 还是 0，不能当成「很久没动」
        assertFalse(s.stalled(999_999))
    }

    @Test
    fun progressAtRestIsNotStalled() {
        val s = BackSwipeState()
        s.begin()
        s.onProgress(0f, live = true, now = 1_000)
        // 进度本身在 0，画面没有停在半途，不必收
        assertFalse(s.stalled(1_000 + BACK_STALL_MS))
    }

    @Test
    fun nextGestureResetsTheStallClock() {
        val s = BackSwipeState()
        s.begin()
        s.onProgress(0.9f, live = true, now = 1_000)
        s.end()

        // 上一次卡住之后又来了一次新手势：时钟要重新算，不能一上来就判卡住
        s.begin()
        s.onProgress(0.2f, live = true, now = 2_000)
        assertFalse(s.stalled(2_100))
        assertTrue(s.stalled(2_000 + BACK_STALL_MS))
    }

    @Test
    fun cancelledGestureLeavesNothingToRecover() {
        val s = BackSwipeState()
        s.begin()
        s.onProgress(0.7f, live = true, now = 1_000)
        // 手势被取消：active 置 false，兜底回弹接手；看门狗不该再插一脚
        s.end()
        assertFalse(s.active)
        assertFalse(s.stalled(1_000 + BACK_STALL_MS))
    }

    @Test
    fun progressIsClampedAndLegacyGetsAStartingPoint() {
        val live = BackSwipeState()
        live.begin()
        live.onProgress(1.4f, live = true, now = 1)
        assertEquals(1f, live.progress.floatValue, 0.0001f)
        live.onProgress(-0.3f, live = true, now = 2)
        assertEquals(0f, live.progress.floatValue, 0.0001f)

        // Android 13 拿不到连续进度：给一个起手位，滑出才有出发点
        val legacy = BackSwipeState()
        legacy.begin()
        legacy.onProgress(1f, live = false, now = 1)
        assertEquals(0.14f, legacy.progress.floatValue, 0.0001f)
        // 之后不再被事件改写，保持起手位直到松手
        legacy.onProgress(1f, live = false, now = 2)
        assertEquals(0.14f, legacy.progress.floatValue, 0.0001f)
    }
}
