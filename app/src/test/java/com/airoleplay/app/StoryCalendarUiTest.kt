package com.airoleplay.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airoleplay.app.data.Plan
import com.airoleplay.app.domain.StoryCalendar
import com.airoleplay.app.ui.screens.StoryCalendarDialog
import com.airoleplay.app.ui.theme.JingTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * 剧情日历的界面与存档接线。
 *
 * Robolectric 下 Dialog 是独立窗口，点击事件送不进去（3.39.0 ClockFixTest 已踩过），
 * 所以这里只做「渲染冒烟」：日期、星期、第几天、约定、按钮文案都在；
 * 真正的行为（日期推进、落盘、越界保护）由纯函数单测与 ViewModel 用例覆盖。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w393dp-h852dp-xxhdpi")
class StoryCalendarUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val anchorDate = LocalDate.of(2024, 12, 21)
    private val anchor = StoryCalendar.epochDay(anchorDate)

    @Test
    fun dialogShowsCurrentDateWeekdayAndPlans() {
        rule.setContent {
            JingTheme {
                StoryCalendarDialog(
                    anchorEpochDay = anchor,
                    day = 3,                       // 2024-12-23 周一
                    minuteOfDay = 21 * 60 + 40,
                    plans = listOf(Plan(id = "p1", text = "去露营", dueDay = 3, createdDay = 1)),
                    onDismiss = {},
                    onSetStart = {},
                    onJumpDay = {}
                )
            }
        }
        rule.onNodeWithText("剧情日历").assertExists()
        rule.onNodeWithText("2024年12月").assertExists()
        rule.onNodeWithText("2024年12月23日 · 星期一 · 第 3 天").assertExists()
        rule.onNodeWithText("约定：去露营").assertExists()
        // 当前天所在格存在
        rule.onNodeWithTag("calendarDay_${StoryCalendar.epochDay(LocalDate.of(2024, 12, 23))}").assertExists()
        // 翻月 / 翻年入口
        rule.onNodeWithTag("calendarPrevMonth").assertExists()
        rule.onNodeWithTag("calendarNextYear").assertExists()
        // 选中的就是当前天 → 不可再跳
        rule.onNodeWithText("就是这一天").assertExists()
    }

    @Test
    fun setupModeAsksForDayOneDate() {
        rule.setContent {
            JingTheme {
                StoryCalendarDialog(
                    anchorEpochDay = null,
                    day = 1,
                    minuteOfDay = 7 * 60 + 20,
                    plans = emptyList(),
                    onDismiss = {},
                    onSetStart = {},
                    onJumpDay = {}
                )
            }
        }
        rule.onNodeWithText("设置日历起点").assertExists()
        rule.onNodeWithText("设为第 1 天").assertExists()
        rule.onNodeWithTag("calendarMonthLabel", useUnmergedTree = true).assertExists()
    }

    @Test
    fun viewModelPersistsCalendarStartAndDateFollowsDays() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AppViewModel(app, quiet = true)
        val chatId = model.startChat("c_livia", "莉薇娅")
        val chat = model.store.chat(chatId)!!
        val saveId = chat.saveId!!

        assertNull("新存档默认不启用日历", model.store.save(saveId)!!.calendarStart)

        model.setCalendarStart(chatId, anchor)
        assertEquals(anchor, model.store.save(saveId)!!.calendarStart)

        // 日期不是单独存的：把天数拨到第 13 天，日期自动跳到 2025-01-02
        model.setClock(chatId, 13, 9 * 60 + 30)
        val save = model.store.save(saveId)!!
        assertEquals(LocalDate.of(2025, 1, 2), StoryCalendar.dateOf(save.day, save.calendarStart))
        assertEquals(9 * 60 + 30, save.minuteOfDay)

        // 脏输入（越界 epoch）忽略，不清掉已有起点
        model.setCalendarStart(chatId, Int.MAX_VALUE)
        assertEquals(anchor, model.store.save(saveId)!!.calendarStart)

        // null 明确关闭日历
        model.setCalendarStart(chatId, null)
        assertNull(model.store.save(saveId)!!.calendarStart)
    }
}
