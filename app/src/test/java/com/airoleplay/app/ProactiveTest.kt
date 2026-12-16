package com.airoleplay.app

import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ProactiveConfig
import com.airoleplay.app.domain.ProactivePlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ProactiveTest {

    private fun atHour(hour: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun quietHoursWrapMidnight() {
        assertTrue(ProactivePlanner.inQuietHours(23, 22, 8))
        assertTrue(ProactivePlanner.inQuietHours(3, 22, 8))
        assertTrue(ProactivePlanner.inQuietHours(7, 22, 8))
        assertFalse(ProactivePlanner.inQuietHours(8, 22, 8))
        assertFalse(ProactivePlanner.inQuietHours(12, 22, 8))
        assertFalse(ProactivePlanner.inQuietHours(21, 22, 8))
        // 白天时段普通区间
        assertTrue(ProactivePlanner.inQuietHours(13, 12, 14))
        assertFalse(ProactivePlanner.inQuietHours(15, 12, 14))
        // 起止相同 = 没有免打扰
        assertFalse(ProactivePlanner.inQuietHours(13, 12, 12))
    }

    @Test
    fun shouldSendChecksEnabledGapQuietAndCap() {
        val cfg = ProactiveConfig(enabled = true, everyHours = 4, quietStart = 22, quietEnd = 8, dailyCap = 2)
        val noon = atHour(12)
        // 间隔不足
        assertFalse(ProactivePlanner.shouldSend(noon, noon - 3 * 3600_000L, cfg, 0))
        // 超过 4 小时且白天、没超上限
        assertTrue(ProactivePlanner.shouldSend(noon, noon - 5 * 3600_000L, cfg, 0))
        // 每日上限
        assertFalse(ProactivePlanner.shouldSend(noon, noon - 9 * 3600_000L, cfg, 2))
        // 关闭
        assertFalse(ProactivePlanner.shouldSend(noon, noon - 9 * 3600_000L, cfg.copy(enabled = false), 0))
        // 免打扰时段
        val night = atHour(23)
        assertFalse(ProactivePlanner.shouldSend(night, night - 9 * 3600_000L, cfg, 0))
    }

    @Test
    fun labelsAndFallback() {
        assertEquals("45 分钟", ProactivePlanner.durationLabel(45))
        assertEquals("3 小时", ProactivePlanner.durationLabel(180))
        assertEquals("2 天 1 小时", ProactivePlanner.durationLabel(2940))
        assertTrue(ProactivePlanner.fallbackLine(8).isNotBlank())
        assertTrue(ProactivePlanner.fallbackLine(23).isNotBlank())
        assertTrue(ProactivePlanner.dayKey(1234567890000L).matches(Regex("\\d{8}")))
        assertTrue(ProactivePlanner.timeLabel(1234567890000L).matches(Regex("\\d{2}:\\d{2}")))
    }

    @Test
    fun buildSystemContainsCharacterTimeAndGap() {
        val c = Character(id = "c", name = "莉薇娅", desc = "引航员", persona = "冷静")
        val now = atHour(15)
        val text = ProactivePlanner.buildSystem(c, now, now - 5 * 3600_000L)
        assertTrue(text.contains("莉薇娅"))
        assertTrue(text.contains("引航员"))
        assertTrue(text.contains("15:00"))
        assertTrue(text.contains("5 小时"))
        assertTrue(text.contains("<state>"))
    }
}
